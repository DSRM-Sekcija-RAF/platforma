package rs.raf.dsrm.file.internal.blob.memory

import rs.raf.dsrm.file.internal.blob.BlobStore
import rs.raf.dsrm.file.internal.blob.BlobStat
import rs.raf.dsrm.file.internal.blob.GetResponseHeaders
import rs.raf.dsrm.file.internal.blob.NotFound
import rs.raf.dsrm.file.internal.blob.ProvisionPolicy
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * Testna implementacija ugovora (§3.4, §4.4): bajtovi u memoriji (RAM — mape u
 * ovom objektu), „potpisani URL-ovi" simulirani tokenima. Lažan je SAMO potpis —
 * nema SigV4 kriptografije; sva PONAŠANJA ugovora su stvarna: odbijanje
 * pogrešne veličine, odbijanje isteklog i pokvarenog tokena, snimak pri
 * kopiji, idempotentno brisanje. Prolazi ISTI ugovorni test kao S3BlobStore
 * (§10.1) — to je uslov, ne zgodnost simulacije.
 *
 * Podaci nestaju sa procesom — zato je ovo implementacija ZA TESTOVE
 * (testovi modula File-a u kasnijim tiketima), nikad za produkciju.
 *
 * Preneto 1:1 iz s3-protokol-primer (faza A).
 */
class InMemoryBlobStore : BlobStore {

    /**
     * Simulirani presigned PUT: sve što bi pravi SigV4 potpis uvezao — ključ,
     * rok, najavljena veličina i tip. Nalaz O3: bez `contentLength` i ttl-a u
     * token, c02/c03 bi merile samo simulaciju, ne ugovor.
     */
    private class PutClaim(
        val key: String,
        val expiresAt: Instant,
        val contentLength: Long,
        val contentType: String,
    )

    /** Simulirani presigned GET: ključ, rok i zaglavlja zadata u potpisu (U3). */
    private class GetClaim(
        val key: String,
        val expiresAt: Instant,
        val contentDisposition: String?,
        val contentType: String?,
    )

    /** „Skladište": ključ → bajtovi. Sve živi u RAM-u, nestaje sa procesom. */
    private val objects = mutableMapOf<String, ByteArray>()
    private val putClaims = mutableMapOf<String, PutClaim>()
    private val getClaims = mutableMapOf<String, GetClaim>()
    private var provisioned: ProvisionPolicy? = null

    override fun presignPut(key: String, ttl: Duration, contentLength: Long, contentType: String): String {
        val token = UUID.randomUUID().toString()
        putClaims[token] = PutClaim(key, Instant.now().plus(ttl), contentLength, contentType)
        return "http://in-memory.local/upload/$token"
    }

    override fun presignGet(key: String, ttl: Duration, responseHeaders: GetResponseHeaders?): String {
        val token = UUID.randomUUID().toString()
        getClaims[token] = GetClaim(
            key, Instant.now().plus(ttl),
            responseHeaders?.contentDisposition, responseHeaders?.contentType,
        )
        return "http://in-memory.local/download/$token"
    }

    /**
     * Simulacija servera za PUT na presigned URL — uloga koju u S3 svetu ima
     * RustFS proverom potpisa. Javno NAMERNO: test-klasa igra ulogu HTTP sloja
     * (§7.4 korak 5), a negativni test c02b (pokvaren URL) dokazuje nad istim
     * store-om da odbijanje nije namešteno u test klasi (nalaz O3 iz faze A).
     * Nepoznat/pokvaren token, istekao rok, pogrešna veličina ili tip → 403.
     */
    fun executePut(url: String, body: ByteArray, contentType: String): Int {
        val claim = putClaims[url.substringAfterLast('/')] ?: return 403
        if (Instant.now().isAfter(claim.expiresAt)) return 403
        if (body.size.toLong() != claim.contentLength) return 403
        if (contentType != claim.contentType) return 403
        objects[claim.key] = body.copyOf()
        return 200
    }

    /** Simulacija GET-a na presigned URL (tok preuzimanja, §7.4). */
    fun executeGet(url: String): ExecutedGet {
        val claim = getClaims[url.substringAfterLast('/')]
            ?: return ExecutedGet(403, emptyMap(), ByteArray(0))
        if (Instant.now().isAfter(claim.expiresAt)) return ExecutedGet(403, emptyMap(), ByteArray(0))
        val body = objects[claim.key] ?: return ExecutedGet(404, emptyMap(), ByteArray(0))
        val headers = buildMap {
            claim.contentDisposition?.let { put("Content-Disposition", it) }
            claim.contentType?.let { put("Content-Type", it) }
        }
        return ExecutedGet(200, headers, body)
    }

    /** Rezultat simuliranog GET-a: status, zaglavlja, bajtovi. */
    class ExecutedGet(val status: Int, val headers: Map<String, String>, val body: ByteArray)

    override fun stat(key: String): BlobStat {
        val body = objects[key] ?: return BlobStat(exists = false, size = 0)
        return BlobStat(exists = true, size = body.size.toLong())
    }

    override fun open(key: String): InputStream {
        val body = objects[key] ?: throw NotFound(key)
        return ByteArrayInputStream(body)
    }

    override fun copy(src: String, dst: String) {
        val body = objects[src] ?: throw NotFound(src)
        // Snimak u trenutku kopije (odluka 48): kasniji prepis src-a ne menja dst.
        objects[dst] = body.copyOf()
    }

    override fun delete(key: String) {
        objects.remove(key) // nepostojeći ključ = tiho (U5; §7.4 korak 7a)
    }

    override fun provision(policy: ProvisionPolicy) {
        // Idempotentno po definiciji: svaki start samo zapamti najnoviju politiku.
        provisioned = policy
    }

    override fun health(): Boolean = true // memorija ne može da padne; down-strana nema smisla
}
