package rs.raf.dsrm.file.internal.blob.s3

import rs.raf.dsrm.file.internal.blob.BlobStore
import rs.raf.dsrm.file.internal.blob.BlobStat
import rs.raf.dsrm.file.internal.blob.BlobStoreException
import rs.raf.dsrm.file.internal.blob.GetResponseHeaders
import rs.raf.dsrm.file.internal.blob.NotFound
import rs.raf.dsrm.file.internal.blob.ProvisionPolicy
import rs.raf.dsrm.file.internal.blob.StorageFull
import rs.raf.dsrm.file.internal.blob.StorageUnavailable
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.BucketLifecycleConfiguration
import software.amazon.awssdk.services.s3.model.CORSConfiguration
import software.amazon.awssdk.services.s3.model.CORSRule
import software.amazon.awssdk.services.s3.model.CopyObjectRequest
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest
import software.amazon.awssdk.services.s3.model.ExpirationStatus
import software.amazon.awssdk.services.s3.model.GetObjectRequest
import software.amazon.awssdk.services.s3.model.HeadBucketRequest
import software.amazon.awssdk.services.s3.model.HeadObjectRequest
import software.amazon.awssdk.services.s3.model.LifecycleExpiration
import software.amazon.awssdk.services.s3.model.LifecycleRule
import software.amazon.awssdk.services.s3.model.LifecycleRuleFilter
import software.amazon.awssdk.services.s3.model.NoSuchBucketException
import software.amazon.awssdk.services.s3.model.NoSuchKeyException
import software.amazon.awssdk.services.s3.model.PutBucketCorsRequest
import software.amazon.awssdk.services.s3.model.PutBucketLifecycleConfigurationRequest
import software.amazon.awssdk.services.s3.model.PutObjectRequest
import software.amazon.awssdk.services.s3.model.S3Exception
import software.amazon.awssdk.services.s3.presigner.S3Presigner
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest
import java.io.InputStream
import java.time.Duration

/**
 * Referentna implementacija ugovora nad S3-kompatibilnim skladištem (RustFS,
 * odluka 56). S3 biblioteka je dopuštena SAMO ovde (§10.1: „AWS SDK samo u
 * file.internal.blob.s3"; to čuva i ArchUnit pravilo).
 *
 * Prenos 1:1 iz s3-protokol-primer (faza A, dokazana 34/34): presignPut sa
 * uvezanom veličinom i tipom (T05a nalaz 1), presignGet sa response
 * zaglavljima, stat preko HEAD (404 → exists=false), open/copy sa mapiranjem
 * NoSuchKey→NotFound, DeleteObject tiho, health (konekcija/5xx → down),
 * provision = PutBucketLifecycleConfiguration (zamena cele konfiguracije,
 * nalaz O1) + PutBucketCors.
 *
 * Mapiranje grešaka (U9, §9.3): `NoSuchKeyException`/404 → `NotFound` ili
 * `exists=false`; konekcione greške i 5xx → `StorageUnavailable` (503);
 * kvota/pun disk (507) → `StorageFull` — deklarisan, vežba se kad postoji
 * izazvaljiv scenario (nalaz revizije O5).
 */
class S3BlobStore(
    private val s3: S3Client,
    private val presigner: S3Presigner,
    private val bucket: String,
) : BlobStore {

    override fun presignPut(key: String, ttl: Duration, contentLength: Long, contentType: String): String {
        val put = PutObjectRequest.builder()
            .bucket(bucket)
            .key(key)
            .contentType(contentType)
            // Najavljena veličina ide u SigV4 potpis (T05a nalaz 1: RustFS odbija
            // neusaglašen body sa 403 — to je U2 „ograničen na najavljenu veličinu").
            .contentLength(contentLength)
            .build()
        return presigner.presignPutObject(
            PutObjectPresignRequest.builder()
                .signatureDuration(ttl)
                .putObjectRequest(put)
                .build()
        ).url().toString()
    }

    override fun presignGet(key: String, ttl: Duration, responseHeaders: GetResponseHeaders?): String {
        val get = GetObjectRequest.builder().bucket(bucket).key(key)
        responseHeaders?.contentDisposition?.let { get.responseContentDisposition(it) }
        responseHeaders?.contentType?.let { get.responseContentType(it) }
        return presigner.presignGetObject(
            GetObjectPresignRequest.builder()
                .signatureDuration(ttl)
                .getObjectRequest(get.build())
                .build()
        ).url().toString()
    }

    override fun stat(key: String): BlobStat =
        try {
            val head = s3.headObject(HeadObjectRequest.builder().bucket(bucket).key(key).build())
            BlobStat(exists = true, size = head.contentLength())
        } catch (e: NoSuchKeyException) {
            BlobStat(exists = false, size = 0) // nepostojeći ključ nije greška (§7.4)
        } catch (e: S3Exception) {
            if (e.statusCode() == 404) BlobStat(exists = false, size = 0) else throw unavailable(e)
        } catch (e: Exception) {
            throw unavailable(e) // konekcija/timeout → StorageUnavailable (503)
        }

    override fun open(key: String): InputStream =
        try {
            // SDK vraća InputStream; greška statusa se baca ODMAH pri pozivu.
            s3.getObject(GetObjectRequest.builder().bucket(bucket).key(key).build())
        } catch (e: NoSuchKeyException) {
            throw NotFound(key, e)
        } catch (e: S3Exception) {
            if (e.statusCode() == 404) throw NotFound(key, e)
            throw unavailable(e)
        } catch (e: Exception) {
            throw unavailable(e)
        }

    override fun copy(src: String, dst: String) {
        try {
            // CopyObject je atomičan snimak izvora u trenutku poziva (odluka 48).
            s3.copyObject(
                CopyObjectRequest.builder()
                    .sourceBucket(bucket).sourceKey(src)
                    .destinationBucket(bucket).destinationKey(dst)
                    .build()
            )
        } catch (e: NoSuchKeyException) {
            throw NotFound(src, e) // §7.4 korak 7b: staging nestao → content_missing
        } catch (e: S3Exception) {
            if (e.statusCode() == 404) throw NotFound(src, e)
            throw unavailable(e)
        } catch (e: Exception) {
            throw unavailable(e)
        }
    }

    override fun delete(key: String) {
        try {
            // DeleteObject nad nepostojećim ključem uspeva tiho (U5) — S3 semantika.
            s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build())
        } catch (e: Exception) {
            throw unavailable(e)
        }
    }

    override fun provision(policy: ProvisionPolicy) {
        // U6: lifecycle pravila. PutBucketLifecycleConfiguration ZAMENJUJE celu
        // konfiguraciju bucket-a, pa ponovni provision NE DUPLIRA pravila — to
        // asertuje c08b (nalaz O1: tačno dva pravila posle proizvoljno mnogo starta).
        val rules = policy.expirePrefixes.map { prefix ->
            LifecycleRule.builder()
                .id("t05-istek-${prefix.trimEnd('/')}")
                .filter(LifecycleRuleFilter.builder().prefix(prefix).build())
                .status(ExpirationStatus.ENABLED)
                .expiration(LifecycleExpiration.builder().days(policy.expireAfter.toDays().toInt()).build())
                .build()
        }
        s3.putBucketLifecycleConfiguration(
            PutBucketLifecycleConfigurationRequest.builder()
                .bucket(bucket)
                .lifecycleConfiguration(BucketLifecycleConfiguration.builder().rules(rules).build())
                .build()
        )
        // U8: CORS za domen aplikacije (pregledač otprema direktno na skladište).
        s3.putBucketCors(
            PutBucketCorsRequest.builder()
                .bucket(bucket)
                .corsConfiguration(
                    CORSConfiguration.builder()
                        .corsRules(
                            CORSRule.builder()
                                .allowedOrigins(policy.corsOrigin)
                                .allowedMethods("PUT", "GET", "HEAD")
                                .allowedHeaders("*")
                                .maxAgeSeconds(3600)
                                .build()
                        )
                        .build()
                )
                .build()
        )
    }

    override fun health(): Boolean =
        try {
            s3.headBucket(HeadBucketRequest.builder().bucket(bucket).build())
            true
        } catch (e: NoSuchBucketException) {
            // Skladište ODGOVARA — bucket još nije napravljen, ali je up.
            // (O-F: semantika „up = skladište radi i pristup prolazi”; bucket
            // može da se napravi kasnije, npr. provision pri startu.)
            true
        } catch (e: Exception) {
            // Sve ostalo je down (§3.5, §9.3): 403 — kredencijali ne rade (svaki
            // stvarni poziv bi pao, a health bi lažno javio up), 5xx — preopterećenje,
            // konekcija/timeout/DNS — skladište ne odgovara.
            false
        }

    /** Mapiranje SDK grešaka na tipizirane (U9, §9.3): 5xx/konekcija → 503 semantika. */
    private fun unavailable(e: Exception): BlobStoreException {
        // 507/quota bi ovde mapirao na StorageFull (nalaz O5/O-D) — RustFS bez
        // kvote ga ne proizvodi; dodati kad postoji izazvaljiv scenario.
        return StorageUnavailable("Skladište nedostupno: ${e.message}", e)
    }
}
