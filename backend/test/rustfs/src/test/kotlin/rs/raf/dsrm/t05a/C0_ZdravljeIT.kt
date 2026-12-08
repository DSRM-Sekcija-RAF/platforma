package rs.raf.dsrm.t05a

import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.assertThrows
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.NoSuchKeyException
import kotlin.test.assertTrue

/**
 * C0 · U9 — zdravlje skladišta i tipizirane greške.
 * Izvor: MVP arhitektura §3.4 (U9), §7.4 („brisanje nepostojećeg ključa nije greška").
 * Ovo je temelj: ako ovo pada, problem je okruženje, ne sposobnost skladišta.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class C0_ZdravljeIT {

    private lateinit var s3: S3Client

    @BeforeAll
    fun priprema() {
        s3 = T05a.s3Client()
        T05a.ensureBucket(s3)
    }

    /** U9: bucket dostupan — osnovna "health" provera (analog BlobStore.health). */
    @Test
    fun c01BucketJeDostupan() {
        s3.headBucket { it.bucket(T05a.bucket) }   // ne baca = "up"
    }

    /**
     * U9: stat nad nepostojećim ključem mora biti TIPIZIRANA NotFound greška.
     * Platforma iz toga pravi content_missing (§7.4) — ako RustFS ne vraća
     * NoSuchKey nego nešto drugo, to je nalaz (belezimo stvarni odgovor).
     */
    @Test
    fun c02StatNepostojecegKljucaVracaNoSuchKey() {
        val e = assertThrows<NoSuchKeyException> {
            s3.headObject {
                it.bucket(T05a.bucket).key("ne-postoji/c0-proba")
            }
        }
        println("C0-2 stvarni odgovor: status=${e.statusCode()} code=${e.awsErrorDetails()?.errorCode()}")

        // Sigurnosna mreža: bilo koja 404 greška je „nema objekta", ali tražimo
        // NoSuchKeyException tip (to assertThrows i proverava); ovo je dokumentacija:
        assertTrue(e.statusCode() == 404, "očekivan 404, dobijeno ${e.statusCode()}")
    }

    /** U9 + §7.4: brisanje nepostojećeg ključa NIJE greška (idempotentno čišćenje). */
    @Test
    fun c03BrisanjeNepostojecegKljucaJeIdempotentno() {
        s3.deleteObject {
            it.bucket(T05a.bucket).key("ne-postoji/c0-proba")
        }
    }
}
