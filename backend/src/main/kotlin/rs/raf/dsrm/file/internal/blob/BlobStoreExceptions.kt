package rs.raf.dsrm.file.internal.blob

/**
 * Tipizirane greške skladišta (U9). §9.3 mapira ih na 503/507 bez obzira na
 * implementaciju, pa nijedan S3 tip greške (npr. `NoSuchKeyException`) ne sme
 * da procure van `file.internal.blob.s3`.
 */
open class BlobStoreException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/** Skladište nedostupno ili privremeno ne odgovara — 503 (§9.3). */
class StorageUnavailable(message: String, cause: Throwable? = null) : BlobStoreException(message, cause)

/** Skladište puno (kvota ili disk) — 507 (§9.3). */
class StorageFull(message: String, cause: Throwable? = null) : BlobStoreException(message, cause)

/** Traženi ključ ne postoji (`open`/`copy` nad nepostojećim objektom). */
class NotFound(key: String, cause: Throwable? = null) : BlobStoreException("Objekat ne postoji: $key", cause)
