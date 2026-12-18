package rs.raf.dsrm.file.internal.blob

import java.io.InputStream
import java.time.Duration

/**
 * Ugovor skladišta fajlova (U1–U9; MVP arhitektura §3.4 i §7.4).
 *
 * Raspored po §4.4: interfejs je u `file/internal/blob/`, implementacije u
 * `s3/` i `memory/`. `internal` je privatan paket modula — ostatak aplikacije
 * ne vidi ni interfejs ni implementacije; koristi ga samo File modul.
 *
 * Interfejs je opisan pojmovima aplikacije (ključ, rok, veličina), ne pojmovima
 * S3-a: S3 pozivi su dopušteni SAMO u podpaketu `file.internal.blob.s3`
 * (§10.1: „AWS SDK samo u file.internal.blob.s3").
 *
 * Ključevi (U1): `staging/<upload_id>` — otpremanje u toku;
 * `verify/<upload_id>` — snimak koji se proverava (za njega se NIKAD ne izdaje
 * potpisan URL za upis, odluka 48); `files/<sha256>` — verifikovan sadržaj.
 *
 * Pravilo „nikad PUT URL za verify/ i files/" (odluka 48) živi u APLIKACIONOM
 * sloju (tok §7.4) — ovaj interfejs ne ograničava ključeve, jer ugovorne probe
 * i dijagnostika smeju da pišu svuda (npr. `files/` u ugovornim testovima).
 * Da bi pravilo bilo ukvašeno, to je posao integracione provere toka, ne
 * ugovornog testa (nalaz revizije O4 u demu).
 */
interface BlobStore {

    /**
     * U2: potpisan URL za upis — privremen, za jedan ključ, ograničen na
     * najavljenu veličinu i tip. Klijent PUT-uje bajtove DIREKTNO na URL;
     * aplikacija ne prenosi bajtove (odluka 12).
     */
    fun presignPut(key: String, ttl: Duration, contentLength: Long, contentType: String): String

    /**
     * U3: potpisan URL za čitanje sa zaglavljima koja zadaje aplikacija —
     * ključ je heš, pa ime i tip fajla dolaze iz potpisa, ne iz ključa.
     */
    fun presignGet(key: String, ttl: Duration, responseHeaders: GetResponseHeaders?): String

    /**
     * U5: postoji li objekat i koliki je. Za nepostojeći ključ vraća
     * `exists = false` (ne baca) — tako ga koristi verifikacija (§7.4).
     */
    fun stat(key: String): BlobStat

    /**
     * U5: čitanje toka bajtova. SAMO slušalac verifikacije, nikad u putanji
     * zahteva (§7.4, §10.1 „Bajtovi van putanje zahteva").
     * Nepostojeći ključ → [NotFound].
     */
    fun open(key: String): InputStream

    /** U5: kopija unutar skladišta (`staging/` → `verify/`, `verify/` → `files/`). Nepostojeći izvor → [NotFound]. */
    fun copy(src: String, dst: String)

    /** U5: brisanje objekta. Brisanje nepostojećeg ključa NIJE greška. */
    fun delete(key: String)

    /**
     * U6 + U8: podešavanje skladišta pri startu, idempotentno — istek objekata
     * po prefiksu (lifecycle pravila) i CORS za domen aplikacije.
     */
    fun provision(policy: ProvisionPolicy)

    /** U9: javlja da li skladište radi (`true` = up). */
    fun health(): Boolean
}

/** Rezultat `stat`: postoji li objekat i kolika je njegova veličina. */
data class BlobStat(val exists: Boolean, val size: Long)

/**
 * Zaglavlja koja aplikacija zadaje u GET potpisu (§7.4 tok preuzimanja):
 * ime fajla (`Content-Disposition: attachment; filename*=…`) i tip.
 */
data class GetResponseHeaders(
    val contentDisposition: String? = null,
    val contentType: String? = null,
)

/**
 * Politika provision-a (§7.4): objekti pod navedenim prefiksima ističu posle
 * zadatog roka (U6: `staging/` i `verify/`, 1 dan), a CORS dozvoljava domen
 * aplikacije (U8).
 */
data class ProvisionPolicy(
    val expirePrefixes: List<String>,
    val expireAfter: Duration,
    val corsOrigin: String,
)
