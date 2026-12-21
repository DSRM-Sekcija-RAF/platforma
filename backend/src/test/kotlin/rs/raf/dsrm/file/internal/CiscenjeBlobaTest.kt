package rs.raf.dsrm.file.internal

import org.assertj.core.api.Assertions.assertThat
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DriverManagerDataSource
import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.wait.strategy.Wait
import rs.raf.dsrm.TestcontainersConfiguration
import rs.raf.dsrm.file.internal.blob.BlobStore
import rs.raf.dsrm.file.internal.blob.GetResponseHeaders
import rs.raf.dsrm.file.internal.blob.ProvisionPolicy
import rs.raf.dsrm.file.internal.blob.StorageUnavailable
import rs.raf.dsrm.file.internal.blob.s3.S3BlobStore
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.S3Configuration
import software.amazon.awssdk.services.s3.model.NoSuchBucketException
import java.net.URI
import java.sql.DriverManager
import java.sql.SQLException
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.assertFailsWith
import kotlin.test.fail

/**
 * T20a · Čišćenje samo bloba bez referenci, pod bravom reda `file.blob`
 * (roadmap T20a; §7.4, §10.1, odluke 49 i 57).
 *
 * Dokaz je nad STVARNIM PostgreSQL-om (Testcontainers, sve migracije V1–V10)
 * i STVARNIM adapterom iz T05 (S3BlobStore nad RustFS-om prikovanim na digest
 * iz T05a) — kako traži tiket. RustFS kontejner diže Testcontainers na
 * slobodnom portu i briše se sam; ne dira nijedan drugi RustFS.
 *
 * Operacija ima DVA javna ulaza nad jednom zajedničkom izvedbom, jer se
 * tokovi specifikacije razlikuju samo kada red bloba ne postoji:
 *  - `ocistiNakonBrisanjaResursa(hes)` — tok `resource.deleted` (odluka 49):
 *    nema reda → kraj (§7.4 „Slušalac čišćenja”);
 *  - `ocistiNakonOdbijeneFinalizacije(hes, velicina)` — tok posle odbijene
 *    finalizacije (odluka 57): nema reda → upsert pa čišćenje; događaj nosi
 *    `expected_sha256` i `expected_size` (§5.7).
 *
 * Referencu na blob pravi `resource_version` (FK `resource_version_blob_fk`,
 * V7), pa fixture ubacuje `resource` + `resource_version` — obe tabele nemaju
 * FK ka drugim šemama, pa im je dovoljan slučajan UUID (§6.7, §6.9).
 *
 * Objekat u RustFS-u postavlja test DIREKTNO AWS SDK klijentom — to je uloga
 * „klijenta/fixture-a”, isti obrazac kao u T05a i u ugovornom testu T05.
 * Provere postojanja objekta idu preko `S3BlobStore.stat` (adapter, U5).
 */
class CiscenjeBlobaTest {

    @Test
    fun s0IndeksNaResourceVersionBlobSha256Postoji() {
        /** Dato: primenjene sve migracije (V1–V11 posle GREEN).
         * Kad: pitamo katalog indeksa nad file.resource_version.
         * Onda: postoji indeks čija definicija sadrži kolonu blob_sha256
         *       (§6.11 „reference na blob”).
         * Hvata: da T20a nije zaboravio indeks iz §6.11 — bez njega svaki
         *       upit čišćenja „ko sve pokazuje na ovaj blob?” čita celu
         *       tabelu (§6.11; T20a dogovor, pitanje 3). */
        val definicije = jdbc.queryForList(
            "select indexdef from pg_indexes where schemaname = 'file' and tablename = 'resource_version'",
            String::class.java,
        )
        assertThat(definicije.any { it?.contains("blob_sha256") == true })
            .`as`("definicije indeksa nad file.resource_version: $definicije")
            .isTrue()
    }

    @Test
    fun s1DeljeniBlobSaReferencamaOstaje() {
        /** Dato: blob sa objektom files/<heš>; DVA resursa (verzije) pokazuju
         *       na isti heš (§6.7: „više verzija ili resursa može deliti blob”).
         * Kad: pokrenemo čišćenje tog heša ulazom odluke 49.
         * Onda: objekat i red bloba OSTAJU, ništa nije obrisano.
         * Hvata: brisanje deljenog sadržaja — najopasniji kvar čišćenja
         *       (odluka 49: „samo ako blob nema referenci”; §7.4 zaštita). */
        val hes = noviHes(1)
        val sadrzaj = "sadrzaj-t20a-S1".toByteArray()
        postaviObjekat(hes, sadrzaj)
        ubaciBlob(hes, sadrzaj.size.toLong())
        ubaciResurs(hes)
        ubaciResurs(hes)

        servis.ocistiNakonBrisanjaResursa(hes)

        assertThat(objekatPostoji(hes)).`as`("objekat files/<heš> ostaje").isTrue()
        assertThat(redPostoji(hes)).`as`("red file.blob ostaje").isTrue()
        assertThat(brojReferenci(hes)).`as`("reference na blob netaknute").isEqualTo(2)
    }

    @Test
    fun s2BezReferenciObjekatIRedSeBrisu() {
        /** Dato: blob bez ijedne reference; objekat files/<heš> postoji.
         * Kad: pokrenemo čišćenje tog heša ulazom odluke 49.
         * Onda: objekat je obrisan i red file.blob je obrisan — krajnje
         *       stanje nakon uspešnog čišćenja.
         * Hvata: čišćenje koje ništa ne radi ili briše samo jedan od dva
         *       artefakta. (Redosled koraka „prvo objekat pa red” NIJE
         *       vidljiv ni iz ovog krajnjeg stanja ni iz S3: u jednoj
         *       transakciji oba redosleda daju isti ishod pri uspehu i pri
         *       rollbacku — nalaz revizije P1. Redosled se proverava
         *       pregledom GREEN izvedbe, odluka 49: „red se briše tek posle
         *       objekta”.) */
        val hes = noviHes(2)
        val sadrzaj = "sadrzaj-t20a-S2".toByteArray()
        postaviObjekat(hes, sadrzaj)
        ubaciBlob(hes, sadrzaj.size.toLong())

        servis.ocistiNakonBrisanjaResursa(hes)

        assertThat(objekatPostoji(hes)).`as`("objekat obrisan").isFalse()
        assertThat(redPostoji(hes)).`as`("red obrisan").isFalse()
    }

    @Test
    fun s3KvarSkladistaPriBrisanjuOstavljaRedZaPonovniPokusaj() {
        /** Dato: blob bez referenci, objekat postoji; skladište pri brisanju
         *       KLJUČA files/<heš> javlja kvar (StorageUnavailable, U9).
         * Kad: pokrenemo čišćenje tog heša ulazom odluke 49.
         * Onda: operacija propagira kvar skladišta; ROLLBACK ostavlja red
         *       file.blob (i objekat) — red je zapis za ponovni pokušaj.
         * Hvata: operaciju koja NIJE jedna transakcija (raniji commit bi
         *       ostavio bazu promenjenu posle kvara) i koja proguta kvar
         *       skladišta umesto da ga prosledi registru (§7.4 „Oporavak kad
         *       baza uspe, a skladište ne”: red bez referenci ostaje zapis da
         *       objekat čeka brisanje, objava ostaje FAILED; odluka 49).
         *       S3 NE dokazuje redosled koraka — u jednoj transakciji oba
         *       redosleda daju isti ishod (nalaz revizije P1). */
        val hes = noviHes(3)
        val sadrzaj = "sadrzaj-t20a-S3".toByteArray()
        postaviObjekat(hes, sadrzaj)
        ubaciBlob(hes, sadrzaj.size.toLong())
        val kvarom = BlobCiscenjeServis(SkladisteSaKvarom(skladiste, kljuc(hes)), jdbc)

        val izuzetak = assertFailsWith<StorageUnavailable> { kvarom.ocistiNakonBrisanjaResursa(hes) }

        assertThat(izuzetak).hasMessageContaining(kljuc(hes))
        assertThat(redPostoji(hes)).`as`("red ostaje za ponovni pokušaj").isTrue()
        assertThat(objekatPostoji(hes)).`as`("objekat ostaje").isTrue()
    }

    @Test
    fun s4NedostajuciRedSaObjektomUpsertPaCiscenje() {
        /** Dato: REDA file.blob NEMA (kopija u files/ nastala pre odbijene
         *       finalizacije, odluka 57), objekat files/<heš> postoji,
         *       referenci nema (i ne mogu postojati: FK na blob).
         * Kad: pokrenemo čišćenje tog heša ulazom odluke 57 (sa veličinom
         *       iz trajnog događaja).
         * Onda: upsert pravi i zaključava red, provera referenci ne nalazi
         *       ništa, pa se objekat i upravo pravljeni red brišu — kraj:
         *       ni reda ni objekta.
         * Hvata: čišćenje koje bez reda bloba ne radi ništa (ostavlja zauvek
         *       besreference objekat u files/) ili koje ostavi napravljeni
         *       red (odluka 57, koraci 2–3). */
        val hes = noviHes(4)
        val sadrzaj = "sadrzaj-t20a-S4".toByteArray()
        postaviObjekat(hes, sadrzaj)

        servis.ocistiNakonOdbijeneFinalizacije(hes, sadrzaj.size.toLong())

        assertThat(objekatPostoji(hes)).`as`("objekat obrisan").isFalse()
        assertThat(redPostoji(hes)).`as`("upisan pa očišćen red ne ostaje").isFalse()

        // Ponovljen poziv (nastavak oporavka: ponovljena isporuka događaja,
        // §5.3): početno stanje je isto kao na početku scenarija — nema reda,
        // nema objekta. Idempotentnost 57-toka: završava čisto, bez greške,
        // i krajnje stanje je isto (§10.1 „Idempotentni slušaoci”; otvorena
        // stavka druge revizije br. 2).
        servis.ocistiNakonOdbijeneFinalizacije(hes, sadrzaj.size.toLong())

        assertThat(objekatPostoji(hes)).`as`("ponovljenim pozivom objekat i dalje ne postoji").isFalse()
        assertThat(redPostoji(hes)).`as`("ponovljenim pozivom red ne nastaje ni ostaje").isFalse()
    }

    @Test
    fun s5PostojeciRedPodReferencomUpsertNeMenjaMetapodatke() {
        /** Dato: blob sa referencom (drugi resurs koristi isti sadržaj) i
         *       objektom; podaci reda: size_bytes = veličina sadržaja,
         *       storage_key = files/<heš>.
         * Kad: pokrenemo čišćenje ulazom odluke 57 sa VELIČINOM IZ DOGAĐAJA
         *       koja se RAZLIKUJE od upisane (odluka 57: događaj nosi
         *       expected_size).
         * Onda: objekat i red ostaju, a metapodaci postojećeg reda su
         *       NETAKNUTI (upsert zaključava red, ne prepisuje ga).
         * Hvata: upsert oblika `DO UPDATE SET size_bytes = EXCLUDED.*` koji
         *       bi pogrešno prepisao metapodatke postojećeg bloba
         *       (odluka 57, korak 2: „zaključava postojeći bez promene
         *       njegovih metapodataka”; §7.4 finalizacija sasvim svesno
         *       koristi suprotan oblik). */
        val hes = noviHes(5)
        val sadrzaj = "sadrzaj-t20a-S5".toByteArray()
        postaviObjekat(hes, sadrzaj)
        ubaciBlob(hes, sadrzaj.size.toLong())
        ubaciResurs(hes)
        val velicinaIzDogadjaja = sadrzaj.size.toLong() + 99_999

        servis.ocistiNakonOdbijeneFinalizacije(hes, velicinaIzDogadjaja)

        assertThat(objekatPostoji(hes)).`as`("objekat ostaje").isTrue()
        assertThat(redPostoji(hes)).`as`("red ostaje").isTrue()
        val red = procitajBlobRed(hes)
        assertThat(red["size_bytes"]).`as`("size_bytes netaknut").isEqualTo(sadrzaj.size.toLong())
        assertThat(red["storage_key"]).`as`("storage_key netaknut").isEqualTo(kljuc(hes))
    }

    @Test
    fun s6NemaRedaUlazOdluke49KrajBezBrisanjaObjekta() {
        /** Dato: reda file.blob NEMA, ali objekat files/<heš> postoji;
         *       referenci nema.
         * Kad: pokrenemo čišćenje tog heša ulazom odluke 49 (tok
         *       resource.deleted; §7.4: „nema reda: kraj”).
         * Onda: operacija staje — objekat OSTAJE i red se NE pravi
         *       (ponovljen poziv posle potpunog uspeha je bezbedan: ništa
         *       ne radi i ne baca grešku).
         * Hvata: ulaz odluke 49 koji bi se ponašao kao odluka 57 (upsert +
         *       čišćenje siročeta-objekta umesto „kraj”) — događaj
         *       resource.deleted ne nosi veličinu (§5.7), pa 49-tok sme
         *       samo da stane; i operaciju koja na ponovljeni poziv baca
         *       grešku (§10.1 „Idempotentni slušaoci”; nalazi revizije
         *       O1 i O2a). */
        val hes = noviHes(6)
        val sadrzaj = "sadrzaj-t20a-S6".toByteArray()
        postaviObjekat(hes, sadrzaj)

        servis.ocistiNakonBrisanjaResursa(hes)

        assertThat(objekatPostoji(hes)).`as`("objekat ostaje — 49-tok bez reda staje").isTrue()
        assertThat(redPostoji(hes)).`as`("red ne nastaje iz čišćenja ulaza 49").isFalse()
    }

    @Test
    fun s7RedBezObjektaBrisanjeRedaBezGreske() {
        /** Dato: red file.blob postoji, bez referenci, a objekta files/<heš>
         *       NEMA (prekid posle brisanja objekta, pre commit-a — rollback
         *       je vratio red, a objekat je već nestao iz skladišta;
         *       §7.4 tabela oporavka).
         * Kad: pokrenemo čišćenje tog heša ulazom odluke 49.
         * Onda: red se briše, bez izuzetka — brisanje nepostojećeg ključa
         *       NIJE greška (U5; §7.4:1508 „ponovljeno čišćenje briše
         *       nepostojeći ključ (nije greška) i red”).
         * Hvata: čišćenje koje na nepostojeći objekat javlja grešku ili
         *       ostavlja red zauvek (oporavak bi se zaglavio; nalaz
         *       revizije O2b). */
        val hes = noviHes(7)
        ubaciBlob(hes, 1L)

        servis.ocistiNakonBrisanjaResursa(hes)

        assertThat(redPostoji(hes)).`as`("red obrisan bez greške").isFalse()
    }

    @Test
    fun s8CiscenjeDrziBravuRedaDokTrajeOperacija() {
        /** Dato: blob bez referenci i sa objektom; omotač skladišta koji
         *       ZADRŽAVA poziv delete dok test ne pusti bravu — čišćenje je
         *       u tom trenutku USRED transakcije, sa zaključanim redom blob.
         * Kad: iz DUGE veze pokušamo upis resource_version sa tim hešem
         *       (ono što radi finalizacija, §7.4 korak 8) uz mali
         *       lock_timeout.
         * Onda: upis reference NE uspeva odmah, nego pada na čekanju brave
         *       reda blob (SQLState 55P03 lock_not_available).
         * Hvata: izvedbu koja ne uzima dovoljno JAKU bravu nad redom blob
         *       (npr. INSERT … ON CONFLICT DO NOTHING ili DO UPDATE bez
         *       kolone PK): FK provera uzima samo FOR KEY SHARE, koja se NE
         *       sukobljava sa FOR NO KEY UPDATE — zato odluka 57 svesno
         *       dira kolonu PK (SET sha256 = b.sha256), što zahteva FOR
         *       UPDATE nivo (§7.4 „Zaštita od brisanja ponovo upotrebljenog
         *       sadržaja”; nalaz revizije O3).
         * Zašto baš tako: put „finalizacija dobije bravu prvo, čišćenje vidi
         *       novu referencu” dokazuje fitness red „Kopija van brava” u
         *       T19 (§10.1), pa ovde dokazujemo samo bravu čišćenja. */
        val hes = noviHes(8)
        val sadrzaj = "sadrzaj-t20a-S8".toByteArray()
        postaviObjekat(hes, sadrzaj)
        ubaciBlob(hes, sadrzaj.size.toLong())

        val deletePozvan = CountDownLatch(1)
        val pustiBrisanje = CountDownLatch(1)
        val zadrzano = SkladisteKojeZadrzavaBrisanje(skladiste, kljuc(hes), deletePozvan, pustiBrisanje)
        val greskaUCiscenju = AtomicReference<Throwable?>(null)
        val nit = Thread {
            try {
                BlobCiscenjeServis(zadrzano, jdbc).ocistiNakonOdbijeneFinalizacije(hes, sadrzaj.size.toLong())
            } catch (e: Throwable) {
                greskaUCiscenju.set(e)
            }
        }
        nit.start()
        try {
            if (!deletePozvan.await(15, TimeUnit.SECONDS)) {
                fail(
                    "čišćenje nije ni pozvalo brisanje objekta: " +
                        (greskaUCiscenju.get()?.toString() ?: "bez izuzetka, delete nije pozvan u 15 s"),
                )
            }
            DriverManager.getConnection(pg.jdbcUrl, pg.username, pg.password).use { veza ->
                veza.createStatement().use { it.execute("SET lock_timeout = '500ms'") }
                val (resursId, guildId, korisnik) = ubaciResursBezVerzije()
                val upis =
                    "insert into file.resource_version (id, resource_id, guild_id, number, blob_sha256, " +
                        "size_bytes, mime_type, original_name, uploaded_by) values (" +
                        "'${UUID.randomUUID()}', '$resursId', '$guildId', 1, '\\x${heks(hes)}'::bytea, 1, " +
                        "'application/octet-stream', 't20a-fajl', '$korisnik')"
                val sqlState = try {
                    veza.createStatement().use { naredba -> naredba.execute(upis) }
                    null // upis je prošao ODMAH — nije čekao bravu čišćenja
                } catch (e: SQLException) {
                    e.sqlState
                }
                assertThat(sqlState)
                    .`as`("upis reference mora da čeka bravu reda blob (55P03), a ne da prođe pored čišćenja")
                    .isEqualTo("55P03")
            }
        } finally {
            pustiBrisanje.countDown()
            nit.join(15_000)
        }
        assertThat(greskaUCiscenju.get()).`as`("čišćenje posle pustanja brisanja završava bez greške").isNull()
        assertThat(redPostoji(hes)).`as`("red obrisan — upis reference je pao, referenci nema").isFalse()
        assertThat(objekatPostoji(hes)).`as`("objekat obrisan").isFalse()
    }

    @Test
    fun s9UlazOdluke49TakoDrziBravuReda() {
        /** Dato: blob bez referenci i sa objektom; omotač skladišta koji
         *       ZADRŽAVA poziv delete — čišćenje ulazom odluke 49 je USRED
         *       transakcije, sa zaključanim redom blob (S8 mehanika, ali za
         *       `ocistiNakonBrisanjaResursa`).
         * Kad: iz DUGE veze pokušamo upis resource_version sa tim hešem
         *       (ono što radi finalizacija, §7.4 korak 8) uz mali
         *       lock_timeout.
         * Onda: upis reference pada na čekanju brave reda blob (55P03) i
         *       ovde — §7.4:1498 traži `SELECT … FOR UPDATE` i za 49-tok.
         * Hvata: GREEN izvedbu 49-toka sa SLABIJOM bravom (npr. FOR NO KEY
         *       UPDATE): FK-ova FOR KEY SHARE je ne bi čekala, novi resurs
         *       bi nastao usred čišćenja i ostao bez objekta (otvorena
         *       stavka druge revizije br. 1).
         * Zašto baš tako: naslov tiketa glasi „pod bravom” i odnosi se na
         *       OBA toka; S8 dokazuje upsert (odluka 57), S9 ovaj ulaz. */
        val hes = noviHes(9)
        val sadrzaj = "sadrzaj-t20a-S9".toByteArray()
        postaviObjekat(hes, sadrzaj)
        ubaciBlob(hes, sadrzaj.size.toLong())

        val deletePozvan = CountDownLatch(1)
        val pustiBrisanje = CountDownLatch(1)
        val zadrzano = SkladisteKojeZadrzavaBrisanje(skladiste, kljuc(hes), deletePozvan, pustiBrisanje)
        val greskaUCiscenju = AtomicReference<Throwable?>(null)
        val nit = Thread {
            try {
                BlobCiscenjeServis(zadrzano, jdbc).ocistiNakonBrisanjaResursa(hes)
            } catch (e: Throwable) {
                greskaUCiscenju.set(e)
            }
        }
        nit.start()
        try {
            if (!deletePozvan.await(15, TimeUnit.SECONDS)) {
                fail(
                    "čišćenje nije ni pozvalo brisanje objekta: " +
                        (greskaUCiscenju.get()?.toString() ?: "bez izuzetka, delete nije pozvan u 15 s"),
                )
            }
            DriverManager.getConnection(pg.jdbcUrl, pg.username, pg.password).use { veza ->
                veza.createStatement().use { it.execute("SET lock_timeout = '500ms'") }
                val (resursId, guildId, korisnik) = ubaciResursBezVerzije()
                val upis =
                    "insert into file.resource_version (id, resource_id, guild_id, number, blob_sha256, " +
                        "size_bytes, mime_type, original_name, uploaded_by) values (" +
                        "'${UUID.randomUUID()}', '$resursId', '$guildId', 1, '\\x${heks(hes)}'::bytea, 1, " +
                        "'application/octet-stream', 't20a-fajl', '$korisnik')"
                val sqlState = try {
                    veza.createStatement().use { naredba -> naredba.execute(upis) }
                    null // upis je prošao ODMAH — nije čekao bravu čišćenja
                } catch (e: SQLException) {
                    e.sqlState
                }
                assertThat(sqlState)
                    .`as`("upis reference mora da čeka bravu reda blob i za ulaz odluke 49 (55P03)")
                    .isEqualTo("55P03")
            }
        } finally {
            pustiBrisanje.countDown()
            nit.join(15_000)
        }
        assertThat(greskaUCiscenju.get()).`as`("čišćenje posle pustanja brisanja završava bez greške").isNull()
        assertThat(redPostoji(hes)).`as`("red obrisan — upis reference je pao, referenci nema").isFalse()
        assertThat(objekatPostoji(hes)).`as`("objekat obrisan").isFalse()
    }

    companion object {
        /** Isti digest kao T05a/T05 — ugovor ispituje istu verziju skladišta. */
        private const val RUSTFS_IMAGE =
            "rustfs/rustfs@sha256:ee717072290bec9b11abfc0365f8310b00df1cd9b3639943edae47bdef05044a"

        /** Zaseban bucket — ne dira nijedan drugi bucket ni demo stack. */
        private const val BUCKET = "t20a-ciscenje"

        private val pg = TestcontainersConfiguration().postgresContainer()
        private val rustfs: GenericContainer<*> = GenericContainer(RUSTFS_IMAGE)
            .withEnv("RUSTFS_ACCESS_KEY", "s3demo")
            .withEnv("RUSTFS_SECRET_KEY", "s3demo-secret-key")
            .withExposedPorts(9000)
            .waitingFor(Wait.forListeningPort())

        private lateinit var jdbc: JdbcTemplate
        private lateinit var s3: S3Client
        private lateinit var skladiste: S3BlobStore
        private lateinit var servis: BlobCiscenjeServis

        @BeforeAll
        @JvmStatic
        fun start() {
            pg.start()
            rustfs.start()

            val source = DriverManagerDataSource(pg.jdbcUrl, pg.username, pg.password)
            Flyway.configure().dataSource(source).load().migrate()
            jdbc = JdbcTemplate(source)

            val endpoint = "http://${rustfs.host}:${rustfs.getMappedPort(9000)}"
            s3 = S3Client.builder()
                .endpointOverride(URI.create(endpoint))
                .region(Region.US_EAST_1)
                .credentialsProvider(
                    StaticCredentialsProvider.create(AwsBasicCredentials.create("s3demo", "s3demo-secret-key")),
                )
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .build()
            ensureBucket(s3)
            skladiste = S3BlobStore(s3, presignerFor(endpoint), BUCKET)
            servis = BlobCiscenjeServis(skladiste, jdbc)
        }

        @AfterAll
        @JvmStatic
        fun stop() {
            rustfs.stop()
            pg.stop()
        }

        private fun presignerFor(endpoint: String) =
            software.amazon.awssdk.services.s3.presigner.S3Presigner.builder()
                .endpointOverride(URI.create(endpoint))
                .region(Region.US_EAST_1)
                .credentialsProvider(
                    StaticCredentialsProvider.create(AwsBasicCredentials.create("s3demo", "s3demo-secret-key")),
                )
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .build()

        /** Idempotentno pravi testni bucket (isti obrazac kao T05a i T05). */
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

        /** Deterministički, međusobno različit 32-bajtni „SHA-256” za fixture. */
        private fun noviHes(redniBroj: Int): ByteArray {
            val b = ByteArray(32)
            b[0] = redniBroj.toByte()
            b[31] = (redniBroj + 7).toByte()
            return b
        }

        /** Heksadecimalni zapis heša — za ključ objekta i za bytea literal. */
        private fun heks(hes: ByteArray) = hes.joinToString("") { "%02x".format(it) }

        /** `files/<heš>` — ključ iz §6.7 (storage_key) i §7.4 (odluka 49). */
        private fun kljuc(hes: ByteArray) = "files/" + heks(hes)

        private fun postaviObjekat(hes: ByteArray, sadrzaj: ByteArray) {
            s3.putObject({ it.bucket(BUCKET).key(kljuc(hes)) }, RequestBody.fromBytes(sadrzaj))
        }

        private fun ubaciBlob(hes: ByteArray, velicina: Long) {
            jdbc.update("insert into file.blob (sha256, size_bytes, storage_key) values (?,?,?)", hes, velicina, kljuc(hes))
        }

        /**
         * Resurs + verzija 1 koja pokazuje na blob (isti obrazac kao
         * finalizacija §7.4 korak 8, bez ciklične prečice: current_version_id
         * se upisuje posle verzije).
         */
        private fun ubaciResurs(hes: ByteArray) {
            val resursId = UUID.randomUUID()
            val verzijaId = UUID.randomUUID()
            val guildId = UUID.randomUUID()
            val korisnik = UUID.randomUUID()
            jdbc.update(
                "insert into file.resource (id, guild_id, name, current_version_id, created_by) values (?,?,?,NULL,?)",
                resursId, guildId, "t20a-resurs", korisnik,
            )
            jdbc.update(
                "insert into file.resource_version (id, resource_id, guild_id, number, blob_sha256, size_bytes, mime_type, original_name, uploaded_by) " +
                    "values (?,?,?,?,?,?,?,?,?)",
                verzijaId, resursId, guildId, 1, hes, 1L, "application/octet-stream", "t20a-fajl", korisnik,
            )
            jdbc.update("update file.resource set current_version_id = ? where id = ?", verzijaId, resursId)
        }

        /**
         * Samo resurs, bez verzije — za S8, gde verziju (referencu na blob)
         * pokušava druga veza usred čišćenja.
         */
        private fun ubaciResursBezVerzije(): Triple<UUID, UUID, UUID> {
            val resursId = UUID.randomUUID()
            val guildId = UUID.randomUUID()
            val korisnik = UUID.randomUUID()
            jdbc.update(
                "insert into file.resource (id, guild_id, name, current_version_id, created_by) values (?,?,?,NULL,?)",
                resursId, guildId, "t20a-resurs", korisnik,
            )
            return Triple(resursId, guildId, korisnik)
        }

        private fun objekatPostoji(hes: ByteArray) = skladiste.stat(kljuc(hes)).exists

        private fun redPostoji(hes: ByteArray): Boolean {
            val broj = jdbc.queryForObject("select count(*) from file.blob where sha256 = ?", Int::class.javaObjectType, hes)
            return (broj ?: 0) > 0
        }

        private fun brojReferenci(hes: ByteArray) =
            jdbc.queryForObject("select count(*) from file.resource_version where blob_sha256 = ?", Int::class.javaObjectType, hes)

        private fun procitajBlobRed(hes: ByteArray) =
            jdbc.queryForMap("select size_bytes, storage_key from file.blob where sha256 = ?", hes)
    }

    /**
     * Omotač oko stvarnog skladišta koji pri brisanju ZADATOG ključa baca
     * [StorageUnavailable] — simuliran kvar skladišta (U9) bez diranja
     * adaptera. Sve ostale pozive preusmerava nepromenjeno.
     */
    private class SkladisteSaKvarom(
        private val original: BlobStore,
        private val kvarPriKljucu: String,
    ) : BlobStore {
        override fun presignPut(key: String, ttl: Duration, contentLength: Long, contentType: String) =
            original.presignPut(key, ttl, contentLength, contentType)

        override fun presignGet(key: String, ttl: Duration, responseHeaders: GetResponseHeaders?) =
            original.presignGet(key, ttl, responseHeaders)

        override fun stat(key: String) = original.stat(key)

        override fun open(key: String) = original.open(key)

        override fun copy(src: String, dst: String) = original.copy(src, dst)

        override fun delete(key: String) {
            if (key == kvarPriKljucu) throw StorageUnavailable("Simuliran kvar skladišta pri brisanju: $key")
            original.delete(key)
        }

        override fun provision(policy: ProvisionPolicy) = original.provision(policy)

        override fun health(): Boolean = original.health()
    }

    /**
     * Omotač koji pri brisanju ZADATOG ključa ZADRŽAVA poziv dok test ne
     * pusti [pustiBrisanje] — time je čišćenje usred transakcije, sa
     * zaključanim redom blob, a test proverava ponašanje druge veze (S8).
     * Sve ostale pozive preusmerava nepromenjeno.
     */
    private class SkladisteKojeZadrzavaBrisanje(
        private val original: BlobStore,
        private val zadrzajPriKljucu: String,
        private val deletePozvan: CountDownLatch,
        private val pustiBrisanje: CountDownLatch,
    ) : BlobStore {
        override fun presignPut(key: String, ttl: Duration, contentLength: Long, contentType: String) =
            original.presignPut(key, ttl, contentLength, contentType)

        override fun presignGet(key: String, ttl: Duration, responseHeaders: GetResponseHeaders?) =
            original.presignGet(key, ttl, responseHeaders)

        override fun stat(key: String) = original.stat(key)

        override fun open(key: String) = original.open(key)

        override fun copy(src: String, dst: String) = original.copy(src, dst)

        override fun delete(key: String) {
            if (key == zadrzajPriKljucu) {
                deletePozvan.countDown()
                if (!pustiBrisanje.await(30, TimeUnit.SECONDS)) {
                    throw StorageUnavailable("Test nije pustio brisanje u roku od 30 s: $key")
                }
            }
            original.delete(key)
        }

        override fun provision(policy: ProvisionPolicy) = original.provision(policy)

        override fun health(): Boolean = original.health()
    }
}
