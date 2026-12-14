package rs.raf.dsrm.t05a

import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.BucketLifecycleConfiguration
import software.amazon.awssdk.services.s3.model.LifecycleExpiration
import software.amazon.awssdk.services.s3.model.LifecycleRule
import software.amazon.awssdk.services.s3.model.LifecycleRuleFilter
import software.amazon.awssdk.services.s3.model.NoSuchKeyException
import software.amazon.awssdk.services.s3.model.Tagging
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

/**
 * C6 · U6 — istek objekata po prefiksu (staging/ i verify/, rok 1 dan).
 * Izvor: MVP arhitektura §3.4 (U6), §7.4 („staging objekte i snimke koje niko
 * ne završi briše istek po prefiksu"), odluka 10 (nema pozadinskih poslova).
 *
 * Ovo je NAJVEĆA nepoznata T05a: da li RustFS 1.0.6 podržava lifecycle pravila
 * i kada ih stvarno izvršava. Tiket traži: započeti proveru, zabeležiti vreme
 * starta; ako rok (1 dan) još nije istekao, praćenje se nastavlja tokom T05.
 *
 * Eksperiment 09.12.2026. (privremeno skinut iz koda): RustFS odbija days=0 sa
 * `400 — 'Days' for Expiration action must be a positive integer`, pa je 1 dan
 * najkraći mogući rok (strict AWS validacija) — brže od 1 dan se ne može ispitati.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class C6_LifecycleIT {

    private lateinit var s3: S3Client

    @BeforeAll
    fun priprema() {
        s3 = T05a.s3Client()
        T05a.ensureBucket(s3)
    }

    /**
     * C6-1: postavljanje lifecycle pravila za staging/ i verify/ sa istekom 1 dan.
     * Ako RustFS ne podržava lifecycle API — test pada i to je NALAZ T05a
     * (repro se čuva, platforma mora da odluči zamensko rešenje).
     */
    @Test
    fun c61LifecyclePravilaZaStagingIVerifySePrihvataju() {
        s3.putBucketLifecycleConfiguration {
            it.bucket(T05a.bucket).lifecycleConfiguration(
                BucketLifecycleConfiguration.builder().rules(
                    LifecycleRule.builder()
                        .id("t05a-staging-istek")
                        .filter(LifecycleRuleFilter.builder().prefix("staging/").build())
                        .status("Enabled")
                        .expiration(LifecycleExpiration.builder().days(1).build())
                        .build(),
                    LifecycleRule.builder()
                        .id("t05a-verify-istek")
                        .filter(LifecycleRuleFilter.builder().prefix("verify/").build())
                        .status("Enabled")
                        .expiration(LifecycleExpiration.builder().days(1).build())
                        .build()
                ).build()
            )
        }

        val procitano = s3.getBucketLifecycleConfiguration { it.bucket(T05a.bucket) }
        val pravila = procitano.rules()
        println("C6-1 pravila nazad: ${pravila.map { r -> "${r.id()} prefix=${r.filter()?.prefix()} days=${r.expiration()?.days()} status=${r.status()}" }}")

        assertEquals(2, pravila.size, "oba pravila (staging/ i verify/) moraju biti zapisana")
        assertNotNull(pravila.find { it.filter()?.prefix() == "staging/" })
        assertNotNull(pravila.find { it.filter()?.prefix() == "verify/" })
    }

    /**
     * C6-2: kanari-objekti pod staging/ i verify/ + zabeleženo vreme starta provere.
     * Očekivano ponašanje: objekti se sami brišu posle roka (U6). Pošto je rok 1 dan,
     * brisanje se praktično proverava u T05 — ovde ostaje zabeležen start i canari
     * (tag "t05a-istek" za lakše raščišćavanje).
     */
    @Test
    fun c62CanariZaIstekIVremeStartaProvere() {
        val canariId = UUID.randomUUID().toString()
        val tag = software.amazon.awssdk.services.s3.model.Tag.builder()
            .key("proba").value("t05a-istek").build()
        val tagging = software.amazon.awssdk.services.s3.model.Tagging.builder()
            .tagSet(tag).build()
        val sadrzaj = "T05a C6 canari: provera isteka po prefiksu (U6).".toByteArray()

        s3.putObject(
            { it.bucket(T05a.bucket).key("staging/istek-$canariId").tagging(tagging) },
            software.amazon.awssdk.core.sync.RequestBody.fromBytes(sadrzaj)
        )
        s3.putObject(
            { it.bucket(T05a.bucket).key("verify/istek-$canariId").tagging(tagging) },
            software.amazon.awssdk.core.sync.RequestBody.fromBytes(sadrzaj)
        )

        val sada = Instant.now()
        val start = DateTimeFormatter.ISO_INSTANT.format(sada.truncatedTo(ChronoUnit.SECONDS))
        val rok = DateTimeFormatter.ISO_INSTANT.format(sada.plusSeconds(24 * 3600L))
        println("C6-2 START provere isticanja: $start (UTC)")
        println("C6-2 rok po pravilu (start + 24 h): ~$rok (UTC) — po AWS semantici brisanje je sledeća ponoć UTC NAKON start+24h (ovde: kanar kreiran danas u ~$start, očekivano brisanje sledećeg dana u 00:00 UTC, dakle kasnije od +24 h); vidi README odeljak Praćenje isteka i nalaz 3")
        println("C6-2 canari: staging/istek-$canariId i verify/istek-$canariId (tag proba=t05a-istek)")

        // Kanari su upravo upisani — stat ih vidi (uslov da praćenje u T05 ima šta da prati):
        s3.headObject { it.bucket(T05a.bucket).key("staging/istek-$canariId") }
        s3.headObject { it.bucket(T05a.bucket).key("verify/istek-$canariId") }
    }

    /** Bezbednosna mreža ciklusa: stat nepostojećeg i dalje NoSuchKey (nije pokvarena promenom pravila). */
    @Test
    fun c63StatNepostojecegKljucaNakonLifecyclePravila() {
        assertFailsWith<NoSuchKeyException> {
            s3.headObject { it.bucket(T05a.bucket).key("ne-postoji/c6-proba") }
        }
    }
}
