package rs.raf.dsrm.t05a

import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.NoSuchKeyException
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * C1 (S1) · U2/U4 — propisan PUT sa uvezanom veličinom i tipom.
 * C2 (S2) · U2 — skladište odbija slanje pogrešne veličine.
 * Izvor: MVP arhitektura §3.4 (U2: „ograničen na najavljenu veličinu"), §7.4 koraci 3 i 5,
 * §9.3 („veličina pri upisu ne odgovara potpisu — skladište fajlova odbija").
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class C1C2_PutIT {

    private lateinit var s3: S3Client

    @BeforeAll
    fun priprema() {
        s3 = T05a.s3Client()
        T05a.ensureBucket(s3)
    }

    /**
     * C1-1: PUT tačno najavljene veličine preko presigned URL-a.
     * URL potpisan sa contentLength = N i contentType = text/plain (§7.4, korak 3),
     * klijent šalje tačno N bajtova (korak 5) → očekivan 200.
     */
    @Test
    fun c11PropisanPutNajavljeneVelicineProlazi() {
        val id = UUID.randomUUID().toString()
        val key = "staging/$id"
        val content = "T05a S1: poznat sadržaj, najavljena veličina = tačna.\n".toByteArray()

        val url = T05a.presignPut(
            key = key,
            contentType = "text/plain",
            contentLength = content.size.toLong(),
            ttlSeconds = 900          // 15 min, §7.4 korak 3
        )
        val (status, telo) = T05a.httpPut(url, content, "text/plain")
        println("C1-1 PUT status=$status telo=${telo.take(200)}")
        assertEquals(200, status, "propisan PUT najavljene veličine mora proći")

        // U4: stat odmah posle upisa vidi objekat, ceo (§3.4 U4; §7.4 korak 7c ideja)
        val head = s3.headObject { it.bucket(T05a.bucket).key(key) }
        assertEquals(content.size.toLong(), head.contentLength())
        assertEquals("text/plain", head.contentType())
    }

    /**
     * C2-1: PUT sa veličinom koja NE odgovara potpisu mora biti ODBIJEN.
     * Ne pretpostavljamo kod — belezimo stvarni status i telo odgovora.
     * Kritičan nalaz: ako skladište PRIHVATI (200), platforma može da se osloniti
     * samo na verify snimak (size_mismatch, §7.4) — to se dokumentuje.
     */
    @Test
    fun c21PutPogresneVelicineJeOdbijen() {
        val id = UUID.randomUUID().toString()
        val key = "staging/$id"
        val url = T05a.presignPut(
            key = key,
            contentType = "text/plain",
            contentLength = 50L,      // najavljeno 50 bajtova
            ttlSeconds = 900
        )
        val wrong = "samo 10 bajtova".toByteArray()   // 15 bajtova (dužina literala) ≠ 50 najavljenih
        check(wrong.size != 50) { "sadržaj mora imati veličinu različitu od najavljene" }

        val (status, telo) = T05a.httpPut(url, wrong, "text/plain")
        println("C2-1 stvarni odgovor: status=$status telo=${telo.take(300)}")

        assertTrue(status != 200, "skladište je PRIHVALILO pogrešnu veličinu (status=$status) — kritičan nalaz za U2")

        // Odbijen zahtev ne sme ostaviti objekat:
        assertFailsWith<NoSuchKeyException>("odbijen PUT ne sme napraviti objekat") {
            s3.headObject { it.bucket(T05a.bucket).key(key) }
        }
    }
}
