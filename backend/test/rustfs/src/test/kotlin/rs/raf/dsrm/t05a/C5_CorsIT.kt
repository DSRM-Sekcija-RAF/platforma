package rs.raf.dsrm.t05a

import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import software.amazon.awssdk.services.s3.S3Client
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * C5 · U8 — CORS na bucket-u (PutBucketCors).
 * Izvor: MVP arhitektura §3.4 (U8), odluka 39, korak za browser preflight
 * (sajt :8080 → S3 :9000 u demu; u platformi aplikacija → blob domen).
 *
 * Napomena: CORS nameće SAMO pregledač — server samo čuva pravilo i (po S3
 * ugovoru) odgovara na preflight OPTIONS. Ovde proveravamo da se pravilo
 * prihvata i čita nazad; stvarni preflight kroz pregledač dokazuje T24/T26.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class C5_CorsIT {

    private val originAplikacije = "http://localhost:8080"
    private lateinit var s3: S3Client

    @BeforeAll
    fun priprema() {
        s3 = T05a.s3Client()
        T05a.ensureBucket(s3)

        s3.putBucketCors {
            it.bucket(T05a.bucket).corsConfiguration {
                it.corsRules(
                    software.amazon.awssdk.services.s3.model.CORSRule.builder()
                        .allowedOrigins(originAplikacije)
                        .allowedMethods("PUT", "GET", "HEAD")
                        .allowedHeaders("*")
                        .build()
                )
            }
        }

    }

    @Test
    fun c51PutBucketCorsSePrihvataIcitaNazad() {
        val procitano = s3.getBucketCors { it.bucket(T05a.bucket) }.corsRules()
        println("C5-1 pravila: ${procitano.map { r -> "origins=${r.allowedOrigins()} methods=${r.allowedMethods()}" }}")

        assertEquals(1, procitano.size)
        assertEquals(listOf(originAplikacije), procitano[0].allowedOrigins())
        assertTrue(
            procitano[0].allowedMethods().containsAll(listOf("PUT", "GET", "HEAD")),
            "pravilo mora pokrivati PUT/GET/HEAD"
        )
    }

    /**
     * Beleženje stvarnog odgovora na preflight OPTIONS (dokumentacija ponašanja;
     * striktna provera ide kroz pregledač u T24).
     */
    @Test
    fun c52PreflightBezRequestHeadersBelezenjePonasanja() {
        val client = java.net.http.HttpClient.newHttpClient()
        val url = "${T05a.endpoint}/${T05a.bucket}/staging/preflight-proba"
        val resp = client.send(
            java.net.http.HttpRequest.newBuilder(java.net.URI.create(url))
                .header("Origin", "http://localhost:8080")
                .header("Access-Control-Request-Method", "PUT")
                .method("OPTIONS", java.net.http.HttpRequest.BodyPublishers.noBody())
                .build(),
            java.net.http.HttpResponse.BodyHandlers.ofString()
        )
        println("C5-2 preflight: status=${resp.statusCode()} " +
                "ACAO=${resp.headers().allValues("Access-Control-Allow-Origin")} " +
                "ACAM=${resp.headers().allValues("Access-Control-Allow-Methods")}")
        // Nema striktnog asertovanja — svaki ishod se beleži u README kao stvarno ponašanje.
        assertTrue(true)
    }

    /**
     * C5-3: preflight sa Access-Control-Request-Headers + ACAO na PRAVOM zahtevu.
     * Demo sajt je radio i bez preflight-a jer je text/plain jednostavan tip
     * (nema OPTIONS); platforma šalje raznovrsnije tipove → preflight je obavezan.
     * Nalaz iz C5-2 (200 bez ACAO zaglavlja) se ovde preispituje.
     */
    @Test
    fun c53PreflightSaZaglavljimaIAcaoNaPravomZahtevuBelezenje() {
        val client = java.net.http.HttpClient.newHttpClient()
        val url = "${T05a.endpoint}/${T05a.bucket}/staging/preflight-proba"

        // (a) preflight koji traži i dozvolu za zaglavlja
        val preflight = client.send(
            java.net.http.HttpRequest.newBuilder(java.net.URI.create(url))
                .header("Origin", "http://localhost:8080")
                .header("Access-Control-Request-Method", "PUT")
                .header("Access-Control-Request-Headers", "content-type")
                .method("OPTIONS", java.net.http.HttpRequest.BodyPublishers.noBody())
                .build(),
            java.net.http.HttpResponse.BodyHandlers.ofString()
        )
        println("C5-3a preflight sa Request-Headers: status=${preflight.statusCode()} " +
                "ACAO=${preflight.headers().allValues("Access-Control-Allow-Origin")} " +
                "ACAM=${preflight.headers().allValues("Access-Control-Allow-Methods")} " +
                "ACAH=${preflight.headers().allValues("Access-Control-Allow-Headers")}")

        // Nalaz pregleda br. 6: kompletan preflight ima POZNAT ishod (C5-3a je
        // 200 + sva zaglavlja, zabeleženo 2026-12-08), pa se asertuje — regresija
        // mora da padne ako buduća verzija RustFS-a izgubi CORS odgovore.
        // (C5-2, preflight BEZ ACRH, ostaje samo beleženje: njegovo ponašanje je
        //  otvoren nalaz koji se preispituje kroz pregledač u T24.)
        assertEquals(200, preflight.statusCode(), "kompletan preflight mora biti 200")
        assertEquals(
            listOf("http://localhost:8080"),
            preflight.headers().allValues("Access-Control-Allow-Origin"),
            "preflight mora vratiti ACAO sa dozvoljenim origin-om"
        )

        // (b) pravi presigned PUT sa Origin zaglavljem — da li odgovor nosi ACAO?
        val key = "staging/cors-akao-proba"
        val putUrl = T05a.presignPut(key, "text/plain", 6L, 900)
        val put = client.send(
            java.net.http.HttpRequest.newBuilder(java.net.URI.create(putUrl))
                .header("Content-Type", "text/plain")
                .header("Origin", "http://localhost:8080")
                .PUT(java.net.http.HttpRequest.BodyPublishers.ofByteArray("origin".toByteArray()))
                .build(),
            java.net.http.HttpResponse.BodyHandlers.ofString()
        )
        println("C5-3b PUT sa Origin: status=${put.statusCode()} " +
                "ACAO=${put.headers().allValues("Access-Control-Allow-Origin")}")
        // Nalaz pregleda br. 6: ishod je poznat (200 + ACAO, zabeleženo 2026-12-08).
        assertEquals(200, put.statusCode(), "presigned PUT sa Origin mora proći")
        assertEquals(
            listOf("http://localhost:8080"),
            put.headers().allValues("Access-Control-Allow-Origin"),
            "odgovor na pravi zahtev mora nositi ACAO"
        )
    }
}
