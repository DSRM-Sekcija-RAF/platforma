package rs.raf.dsrm.t05a

import software.amazon.awssdk.services.s3.model.GetObjectTaggingRequest

/**
 * Alat za praćenje isteka (U6) — NIJE test, ne asertuje ništa i ne ulazi u regresiju.
 *
 * Izlistava sve objekte u probnom bucket-u (ključ, veličina, vreme poslednje
 * izmene, tagovi) da bi se videlo DA LI lifecycle pravilo (staging/, verify/,
 * days=1) stvarno briše objekte i na kraju kojeg dana. Nastao iz privremenog
 * C6b testa (T05a, nalazi nezavisnih pregleda 09.12.): sposobnost „izlistaj
 * bucket" ostaje trajno u probe, ali kao alat, ne kao test koji ne može da padne
 * — pa regresija ostaje 14/14 čistih ugovornih provera.
 *
 * Pokretanje (iz backend/test/rustfs):
 *   ./gradlew -q listaBucketa          (git-bash)  /  gradlew.bat -q listaBucketa  (cmd)
 * Kredencijali i endpoint: iste env varijable kao i testovi (T05A_*).
 * S3 ekvivalent: `aws s3 ls s3://<bucket> --recursive`.
 */
fun main() {
    val s3 = T05a.s3Client()
    println("Lista objekata u bucketu '${T05a.bucket}':")
    var broj = 0
    s3.listObjectsV2Paginator { it.bucket(T05a.bucket) }.contents().forEach { obj ->
        // Tagovi (npr. proba=t05a-istek) razdvajaju kanare od radnih objekata testova.
        val tagovi = runCatching {
            s3.getObjectTagging(
                GetObjectTaggingRequest.builder().bucket(T05a.bucket).key(obj.key()).build()
            ).tagSet().joinToString(",") { "${it.key()}=${it.value()}" }
        }.getOrDefault("?")   // greška čitanja tagova ne prekida listing — belezimo "?"
        println(
            "  ${obj.key()}  velicina=${obj.size()}  " +
                "poslednjaIzmena=${obj.lastModified()}  tagovi=[$tagovi]"
        )
        broj++
    }
    println("UKUPNO objekata: $broj")
}
