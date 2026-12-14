package rs.raf.dsrm.t05a

import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import software.amazon.awssdk.services.s3.S3Client
import java.security.MessageDigest
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * C3 (S3) · U3 — GET sa imenom i tipom iz potpisa.
 * C4 (S4) · U5 — copy staging → verify i očuvanje snimka posle prepisa staging-a (odluka 48).
 * Izvor: MVP arhitektura §3.4 (U3, U5), §7.4 (tok preuzimanja; korak 7b), odluka 48.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class C3C4_GetCopyIT {

    private lateinit var s3: S3Client

    @BeforeAll
    fun priprema() {
        s3 = T05a.s3Client()
        T05a.ensureBucket(s3)
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /**
     * C3-1: presigned GET vraća iste bajtove NOSI zadato ime fajla i tip sadržaja.
     * Platforma: ključ je files/<sha256>, pa ime i tip dolaze iz potpisa, ne iz ključa.
     * Objekat se upisuje server-side (putObject) — u platformi u files/ NIKAD ne ide
     * presigned PUT (§7.4: „klijent nikad ne piše direktno u ključ po hešu").
     */
    @Test
    fun c31GetNosiZadatoImeTipIIdentitcneBajtove() {
        val sadrzaj = "T05a C3: sadržaj za preuzimanje sa zadatim imenom i tipom.\n".toByteArray()
        val kljuc = "files/${sha256(sadrzaj)}"

        s3.putObject({ it.bucket(T05a.bucket).key(kljuc) },
            software.amazon.awssdk.core.sync.RequestBody.fromBytes(sadrzaj))

        val url = T05a.presignGet(
            key = kljuc,
            fileName = "predavanje-05.pdf",
            contentType = "application/pdf",
            ttlSeconds = 300            // §7.4: GET traje 300 s
        )
        val (status, headers, body) = T05a.httpGet(url)
        println("C3-1 GET status=$status")
        println("C3-1 Content-Disposition=${headers["Content-Disposition"]}")
        println("C3-1 Content-Type=${headers["Content-Type"]}")

        assertEquals(200, status)
        assertEquals(sadrzaj.toList(), body.toList(), "bajtovi moraju biti identični")
        assertTrue(
            headers["Content-Disposition"]?.any { it.contains("predavanje-05.pdf") } == true,
            "Content-Disposition mora nositi zadato ime, dobio: ${headers["Content-Disposition"]}"
        )
        assertTrue(
            headers["Content-Type"]?.any { it.contains("application/pdf") } == true,
            "Content-Type mora biti zadat iz potpisa, dobio: ${headers["Content-Type"]}"
        )
    }

    /**
     * C4-1: zaštita iz odluke 48 — snimak verify/<id> NE SME da se promeni
     * prepisivanjem staging-a. Redosled kao u §7.4 koraku 7b:
     *   1) klijent PUT-uje A u staging/<id> (presigned, kao u pravom toku)
     *   2) „slušalac" radi copy staging → verify  (server-side, U5)
     *   3) klijent prepisuje staging sa B (nov presigned PUT, odluka 43 dozvoljava)
     *   4) verify i dalje vraća A — snimak je ono što se proverava i kopira u files/
     */
    @Test
    fun c41PrepisStagingaNeMenjaVerifySnimak() {
        val id = UUID.randomUUID().toString()
        val a = "T05a C4: sadržaj A — verifikovan snimak.\n".toByteArray()
        val b = "T05a C4: sadržaj B — prepisan staging posle complete.\n".toByteArray()
        val staging = "staging/$id"
        val verify = "verify/$id"

        // 1) presigned PUT A u staging
        val urlA = T05a.presignPut(staging, "text/plain", a.size.toLong(), 900)
        val (sA, _) = T05a.httpPut(urlA, a, "text/plain")
        assertEquals(200, sA)

        // 2) server-side copy (uloga slušaoca verifikacije)
        s3.copyObject {
            it.sourceBucket(T05a.bucket).sourceKey(staging)
              .destinationBucket(T05a.bucket).destinationKey(verify)
        }

        // 3) prepis staging-a sa B (nov presigned URL)
        val urlB = T05a.presignPut(staging, "text/plain", b.size.toLong(), 900)
        val (sB, _) = T05a.httpPut(urlB, b, "text/plain")
        assertEquals(200, sB)

        // 4) verify i dalje mora biti A; staging je B
        val verifySadrzaj = s3.getObject { it.bucket(T05a.bucket).key(verify) }
            .readAllBytes()
        assertEquals(a.toList(), verifySadrzaj.toList(),
            "snimak verify mora ostati A posle prepisa staging-a (odluka 48)")

        val stagingSadrzaj = s3.getObject { it.bucket(T05a.bucket).key(staging) }
            .readAllBytes()
        assertEquals(b.toList(), stagingSadrzaj.toList(), "staging sada sadrži B")
        println("C4-1 OK: verify=A (${sha256(verifySadrzaj).take(12)}…), staging=B (${sha256(stagingSadrzaj).take(12)}…)")
    }
}
