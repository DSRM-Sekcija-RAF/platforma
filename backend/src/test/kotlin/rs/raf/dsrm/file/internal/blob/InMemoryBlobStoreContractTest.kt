package rs.raf.dsrm.file.internal.blob

import rs.raf.dsrm.file.internal.blob.memory.InMemoryBlobStore

/**
 * Ugovorni test nad [InMemoryBlobStore] — ISTI skup testova kao nad S3
 * implementacijom (§10.1). Dodatna „down" provera (C7b) nema smisla nad
 * memorijom: skladište u memoriji ne može da padne, pa je ne postavlja.
 */
class InMemoryBlobStoreContractTest : BlobStoreContractTest() {

    private val storage = InMemoryBlobStore()

    override fun store(): BlobStore = storage

    /**
     * Simulacija pregledača: URL sadrži token simuliranog potpisa, a
     * `executePut` je simulirani „HTTP sloj" skladišta — proverava rok i
     * najavljenu veličinu isto kao što bi stvarni S3 server proverio potpis.
     */
    override fun putBytes(url: String, body: ByteArray, contentType: String): PutResult =
        PutResult(storage.executePut(url, body, contentType))

    override fun getBytes(url: String): GetResult {
        val r = storage.executeGet(url)
        val headers = r.headers.entries.associate { (k, v) -> k.lowercase() to listOf(v) }
        return GetResult(r.status, headers, r.body)
    }
}
