package rs.raf.dsrm.file.internal.blob

import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.wait.strategy.Wait
import rs.raf.dsrm.file.internal.blob.s3.S3BlobStore
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.S3Configuration
import software.amazon.awssdk.services.s3.model.ExpirationStatus
import software.amazon.awssdk.services.s3.model.NoSuchBucketException
import software.amazon.awssdk.services.s3.presigner.S3Presigner
import java.net.URI
import java.time.Duration

/**
 * Ugovorni test nad [S3BlobStore] — RustFS u Testcontainers-u (§10.1).
 *
 * Slika je prikovana DIGESTOM iz T05a (verzija `rustfs 1.0.6`), jer tag
 * `:latest` se vremenom menja — digest garantuje da ugovorni test ispituje
 * ISTU verziju skladišta koju je T05a ispitao.
 *
 * Kontejner diže Testcontainers na slobodnom portu; ne dira nikakav drugi
 * RustFS (npr. demo stack). Kontejner se briše sam posle testa
 * (Testcontainers/ryuk) — nije ručno brisanje podataka.
 *
 * Ovaj test koristi AWS SDK za fixture i „ulogu klijenta" — to je ispravno:
 * test ispituje adapter (isti obrazac kao T05a provera).
 */
class S3BlobStoreContractTest : BlobStoreContractTest() {

    companion object {
        /** T05a README: rustfs 1.0.6 (build 2026-11-15), digest potvrđen proverom. */
        private const val RUSTFS_IMAGE =
            "rustfs/rustfs@sha256:ee717072290bec9b11abfc0365f8310b00df1cd9b3639943edae47bdef05044a"

        /** Zaseban bucket ugovornog testa — ne dira nijedan drugi bucket. */
        private const val BUCKET = "t05-ugovor"

        private val rustfs: GenericContainer<*> = GenericContainer(RUSTFS_IMAGE)
            .withEnv("RUSTFS_ACCESS_KEY", "s3demo")
            .withEnv("RUSTFS_SECRET_KEY", "s3demo-secret-key")
            .withExposedPorts(9000)
            .waitingFor(Wait.forListeningPort())

        private lateinit var s3: S3Client
        private lateinit var presigner: S3Presigner
        private lateinit var s3Store: S3BlobStore

        private fun clientFor(endpoint: String): S3Client = S3Client.builder()
            .endpointOverride(URI.create(endpoint))
            .region(Region.US_EAST_1)
            .credentialsProvider(
                StaticCredentialsProvider.create(AwsBasicCredentials.create("s3demo", "s3demo-secret-key"))
            )
            .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
            .build()

        private fun presignerFor(endpoint: String): S3Presigner = S3Presigner.builder()
            .endpointOverride(URI.create(endpoint))
            .region(Region.US_EAST_1)
            .credentialsProvider(
                StaticCredentialsProvider.create(AwsBasicCredentials.create("s3demo", "s3demo-secret-key"))
            )
            .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
            .build()

        /** Idempotentno pravi testni bucket (isti obrazac kao T05a i demo). */
        private fun ensureBucket(client: S3Client) {
            repeat(15) { attempt ->
                try {
                    client.headBucket { it.bucket(BUCKET) }
                    return
                } catch (e: NoSuchBucketException) {
                    client.createBucket { it.bucket(BUCKET) }
                    return
                } catch (e: Exception) {
                    if (attempt == 14) throw e
                    Thread.sleep(1000)
                }
            }
        }

        @BeforeAll
        @JvmStatic
        fun start() {
            rustfs.start()
            val endpoint = "http://${rustfs.host}:${rustfs.getMappedPort(9000)}"
            s3 = clientFor(endpoint)
            presigner = presignerFor(endpoint)
            ensureBucket(s3)
            s3Store = S3BlobStore(s3, presigner, BUCKET)
        }

        @AfterAll
        @JvmStatic
        fun stop() {
            rustfs.stop()
        }
    }

    override fun store(): BlobStore = s3Store

    private val http = java.net.http.HttpClient.newHttpClient()

    /** Stvaran HTTP PUT na presigned URL — tačno ono što radi pregledač (§7.4 korak 5). */
    override fun putBytes(url: String, body: ByteArray, contentType: String): PutResult {
        val resp = http.send(
            java.net.http.HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", contentType)
                .PUT(java.net.http.HttpRequest.BodyPublishers.ofByteArray(body))
                .build(),
            java.net.http.HttpResponse.BodyHandlers.discarding(),
        )
        return PutResult(resp.statusCode())
    }

    /** Stvaran HTTP GET sa presigned URL-a; zaglavlja se normalizuju na mala slova. */
    override fun getBytes(url: String): GetResult {
        val resp = http.send(
            java.net.http.HttpRequest.newBuilder(URI.create(url)).GET().build(),
            java.net.http.HttpResponse.BodyHandlers.ofByteArray(),
        )
        val headers = resp.headers().map().entries.associate { (k, v) -> k.lowercase() to v }
        return GetResult(resp.statusCode(), headers, resp.body())
    }

    // ------------------------------------------------------------------
    // S3-specifične provere (nema smisla nad memorijom)
    // ------------------------------------------------------------------

    /**
     * C7b · U9 — down stanje i tipizirana greška (nalaz pregleda T05a br. 2:
     * „StorageFull/StorageUnavailable prepušteno T05").
     *
     * Dato:  zaseban RustFS kontejner (da pad ne bi poremetio ostale testove)
     *        i S3BlobStore nad njim.
     * Kad:   proverimo health dok je živ (up), zatim STOPIRAMO kontejner i
     *        opet pitamo health i stat.
     * Onda:  health vraća false (down), a stat baca tipiziranu
     *        StorageUnavailable — na nju §9.3 mapira 503; SDK tipovi ne smeju
     *        da procure van file.internal.blob.s3.
     *
     * Nema pandana nad InMemoryBlobStore: skladište u memoriji ne može da padne.
     */
    @Test
    fun c07bHealthVracaDownAUStatBacaStorageUnavailableKadSkladisteStane() {
        // zaseban kontejner, da pad ne bi poremetio ostale testove
        val down: GenericContainer<*> = GenericContainer(RUSTFS_IMAGE)
            .withEnv("RUSTFS_ACCESS_KEY", "s3demo")
            .withEnv("RUSTFS_SECRET_KEY", "s3demo-secret-key")
            .withExposedPorts(9000)
            .waitingFor(Wait.forListeningPort())
        down.start()
        try {
            val endpoint = "http://${down.host}:${down.getMappedPort(9000)}"
            val downStore = S3BlobStore(clientFor(endpoint), presignerFor(endpoint), BUCKET)
            assertTrue(downStore.health(), "pre gašenja skladište je up")

            down.stop()

            assertFalse(downStore.health(), "ugašeno skladište je down (U9)")
            assertThrows(StorageUnavailable::class.java) { downStore.stat("files/nema") }
        } finally {
            // zaseban kontejner se gasi/briše automatski (ryuk); ništa ručno ne brišemo
        }
    }

    /**
     * C8b · U6 + U8 — provision zaista postavlja pravila koja se čitaju nazad
     * (§10.1: U6–U8 se proveravaju „jednom, pri izboru implementacije"; dokaz
     * o stvarnom vremenu brisanja je T05a praćenje kanara, ovde se ne ponavlja).
     *
     * Dato:  S3BlobStore nad bucket-om i pozvan `provision` sa politikom
     *        (staging/ i verify/, rok 1 dan, origin http://localhost:8080).
     * Kad:   sirovi S3 klijent očita konfiguraciju bucket-a.
     * Onda:  TAČNO DVA lifecycle pravila (nalaz O1 — ponovni provision ne sme
     *        da duplira), po prefiksima staging/ i verify/, days = 1, ENABLED;
     *        CORS dozvoljava tačno domen aplikacije.
     */
    @Test
    fun c08bProvisionPostavljaLifecycleICorsPravilaKojaSeCitajuNazad() {
        s3Store.provision(
            ProvisionPolicy(listOf("staging/", "verify/"), Duration.ofDays(1), "http://localhost:8080")
        )

        val lc = s3.getBucketLifecycleConfiguration { it.bucket(BUCKET) }
        val prefixes = lc.rules().map { it.filter()?.prefix() ?: it.prefix() }
        // Nalaz revizije 1 (O1): samo toSet() bi preko duplikata sakrio bag
        // implementacije koja DODAJE pravila umesto da zameni konfiguraciju —
        // pa se broj pravila asertuje.
        assertEquals(2, prefixes.size, "tacno dva pravila — ponovni provision ne duplira (idempotentno)")
        assertEquals(setOf("staging/", "verify/"), prefixes.toSet(), "lifecycle pravila po prefiksu (U6)")
        assertTrue(lc.rules().all { it.expiration().days() == 1 }, "istek posle 1 dan (U6)")
        assertTrue(lc.rules().all { it.status() == ExpirationStatus.ENABLED })

        val cors = s3.getBucketCors { it.bucket(BUCKET) }
        assertEquals(
            listOf("http://localhost:8080"),
            cors.corsRules().flatMap { it.allowedOrigins() },
            "CORS dozvoljava domen aplikacije (U8)",
        )
    }
}
