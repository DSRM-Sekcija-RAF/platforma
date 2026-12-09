package rs.raf.dsrm.t05a

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.S3Configuration
import software.amazon.awssdk.services.s3.model.NoSuchBucketException
import software.amazon.awssdk.services.s3.model.GetObjectRequest
import software.amazon.awssdk.services.s3.model.PutObjectRequest
import software.amazon.awssdk.services.s3.presigner.S3Presigner
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest
import java.net.URI
import java.time.Duration

/**
 * Zajednicka postavka T05a provere (issue #19).
 *
 * Sve dolazi iz env varijabli; podrazumevane vrednosti su javni demo par
 * s3demo / s3demo-secret-key, objavljen u README-u s3-prokol-primer (korak 4,
 * prijava na RustFS konzolu; .env.example tog repozitorijuma ima samo
 * placeholder-e). Namena: LOKALNA provera. Nista se ne hardcode-uje u repo
 * kao tajna (gitleaks, §10.1).
 *
 * Klijent je "rad sa servera" deo ugovora (U5): stat, copy, delete.
 * Presigned URL-ovi se potpisuju S3Presigner-om u pojedinacnim testovima,
 * na isti nacin kao u S3PresignService iz s3-prokol-primer.
 */
object T05a {

    /** Endpoint ka RustFS-u (stvarna instanca iz s3-drive-demo compose-a). */
    val endpoint: String = System.getenv("T05A_S3_ENDPOINT") ?: "http://localhost:9000"

    val accessKey: String = System.getenv("T05A_ACCESS_KEY") ?: "s3demo"
    val secretKey: String = System.getenv("T05A_SECRET_KEY") ?: "s3demo-secret-key"

    /** Poseban probni bucket — ne dira demo bucket "s3-drive-demo". */
    val bucket: String = System.getenv("T05A_BUCKET") ?: "t05a-provera"

    /** S3 klijent: endpoint override + path-style (U1; MinIO/RustFS dijalekat). */
    fun s3Client(): S3Client = S3Client.builder()
        .endpointOverride(URI.create(endpoint))
        .region(Region.US_EAST_1)
        .credentialsProvider(
            StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey))
        )
        .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
        .build()

    /** Idempotentno obezbedjuje probni bucket (isti obrazac kao bucketInitializer u demu). */
    fun ensureBucket(s3: S3Client) {
        try {
            s3.headBucket { it.bucket(bucket) }
        } catch (e: NoSuchBucketException) {
            s3.createBucket { it.bucket(bucket) }
        }
    }

    private fun pathStyle(): S3Configuration =
        S3Configuration.builder().pathStyleAccessEnabled(true).build()

    private fun credentials(): StaticCredentialsProvider =
        StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey))

    /**
     * U2: potpisivanje PUT URL-a sa UVEZANOM veličinom i tipom (§7.4 korak 3).
     * Nalaz pregleda br. 5: OVO NIJE „isto kao" u demu — S3PresignService.presignUpload
     * u s3-prokol-primer postavlja SAMO contentType; ova proba dodatno uvezuje
     * contentLength u SigV4 potpis (to je srž nalaza 1 u README-u: RustFS odbija
     * neusaglašenu veličinu sa 403).
     */
    fun presignPut(key: String, contentType: String, contentLength: Long, ttlSeconds: Long): String {
        val put = PutObjectRequest.builder()
            .bucket(bucket)
            .key(key)
            .contentType(contentType)
            .contentLength(contentLength)   // najavljena veličina ide u SigV4 potpis
            .build()
        return S3Presigner.builder()
            .endpointOverride(URI.create(endpoint))
            .region(Region.US_EAST_1)
            .credentialsProvider(credentials())
            .serviceConfiguration(pathStyle())
            .build()
            .presignPutObject(
                PutObjectPresignRequest.builder()
                    .signatureDuration(Duration.ofSeconds(ttlSeconds))
                    .putObjectRequest(put)
                    .build()
            ).url().toString()
    }

    /**
     * U3: potpisivanje GET URL-a sa zaglavljima koja zadaje aplikacija —
     * ključ je heš, pa ime i tip dolaze iz potpisa (§7.4, tok preuzimanja).
     */
    fun presignGet(
        key: String,
        fileName: String? = null,
        contentType: String? = null,
        ttlSeconds: Long = 300
    ): String {
        val get = GetObjectRequest.builder().bucket(bucket).key(key)
        if (fileName != null) {
            get.responseContentDisposition("attachment; filename=\"$fileName\"")
        }
        if (contentType != null) {
            get.responseContentType(contentType)
        }
        return S3Presigner.builder()
            .endpointOverride(URI.create(endpoint))
            .region(Region.US_EAST_1)
            .credentialsProvider(credentials())
            .serviceConfiguration(pathStyle())
            .build()
            .presignGetObject(
                GetObjectPresignRequest.builder()
                    .signatureDuration(Duration.ofSeconds(ttlSeconds))
                    .getObjectRequest(get.build())
                    .build()
            ).url().toString()
    }

    /** HTTP PUT bajtova na presigned URL — uloga klijenta/pregledača (§7.4, korak 5). */
    fun httpPut(url: String, body: ByteArray, contentType: String): Pair<Int, String> {
        val client = java.net.http.HttpClient.newHttpClient()
        val req = java.net.http.HttpRequest.newBuilder(URI.create(url))
            .header("Content-Type", contentType)
            .PUT(java.net.http.HttpRequest.BodyPublishers.ofByteArray(body))
            .build()
        val resp = client.send(req, java.net.http.HttpResponse.BodyHandlers.ofString())
        return resp.statusCode() to resp.body()
    }

    /** HTTP GET sa presigned URL-a — vraća status, zaglavlja i bajtove. */
    fun httpGet(url: String): Triple<Int, Map<String, List<String>>, ByteArray> {
        val client = java.net.http.HttpClient.newHttpClient()
        val resp = client.send(
            java.net.http.HttpRequest.newBuilder(URI.create(url)).GET().build(),
            java.net.http.HttpResponse.BodyHandlers.ofByteArray()
        )
        return Triple(resp.statusCode(), resp.headers().map(), resp.body())
    }
}
