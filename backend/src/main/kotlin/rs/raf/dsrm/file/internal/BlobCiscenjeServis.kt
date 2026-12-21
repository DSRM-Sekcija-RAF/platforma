package rs.raf.dsrm.file.internal

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DataSourceTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import rs.raf.dsrm.file.internal.blob.BlobStore

/**
 * T20a · Zajednička transakciona operacija čišćenja jednog bloba (roadmap T20a;
 * §7.4 „Slušalac čišćenja (resource.deleted)” i „Čišćenje neuspelog otpremanja”;
 * odluke 49 i 57).
 *
 * DVA javna ulaza nad jednom zajedničkom izvedbom (nalaz revizije O1): tokovi
 * se razlikuju samo kada red bloba ne postoji — odluka 49 kaže „nema reda:
 * kraj”, a odluka 57 traži upsert pa čišćenje.
 *
 * Izvedba (svi koraci u JEDNOJ NOVOJ transakciji koju vodi ova operacija —
 * [TransactionTemplate] sa PROPAGATION_REQUIRES_NEW nad vezom iz
 * [JdbcTemplate]; odluka 57, korak 2: „U novoj kratkoj transakciji
 * (REQUIRES_NEW)”, a 49-tok je „transakcija po h” (§7.4:1497) — svaki poziv
 * je tačno jedna transakcija, pa kvar skladišta vraća samo taj heš, ne i
 * čišćenja ostalih heševa istog slušaoca):
 *
 *  1. Zaključavanje reda `file.blob`:
 *     - ulaz 49: `SELECT … FOR UPDATE` (§7.4:1498); nema reda → kraj
 *       („nema reda: kraj”; dokazuje S6);
 *     - ulaz 57: `INSERT … ON CONFLICT (sha256) DO UPDATE SET sha256 =
 *       EXCLUDED.sha256` (odluka 57, korak 2) — pravi i zaključava
 *       nedostajući red, zaključava postojeći BEZ promene metapodataka
 *       (dokazuje S5). Dira se kolona PK namerno: ažuriranje ključa uzima
 *       FOR UPDATE nivo brave, pa FK provera upisa nove reference (FOR KEY
 *       SHARE) mora da čeka čišćenje (§7.4 „Zaštita od brisanja ponovo
 *       upotrebljenog sadržaja”; dokazuje S8/S9).
 *  2. Pod bravom provera `resource_version.blob_sha256` — ako postoji
 *     referenca, objekat i red ostaju (odluka 49; odluka 57, korak 3;
 *     dokazuje S1/S5).
 *  3. PRVO objekat `files/<heš>` u skladištu, PA red `blob` (odluka 49:
 *     „red se briše tek posle objekta”). Brisanje nepostojećeg ključa nije
 *     greška (U5; dokazuje S7).
 *  4. Kvar skladišta ([StorageUnavailable]) prekida operaciju — rollback
 *     ostavlja red kao zapis za ponovni pokušaj (§7.4 „Oporavak kad baza
 *     uspe, a skladište ne”; dokazuje S3). Izuzetak se propagira pozivaocu
 *     da ga registar događaja zabeleži (objava ostaje FAILED, §5.3).
 *
 * Redosled koraka 3 NIJE vidljiv iz krajnjeg stanja niti iz testova (nalaz
 * revizije P1) — čita se ovde: poziv `skladiste.delete` stoji iznad
 * `DELETE FROM file.blob`, pa skladište ne može da „proguta” brisanje reda
 * koje bi se desilo pre njegovog kvara.
 *
 * // TODO u produkciji: povezivanje slušalaca `resource.deleted` (T21),
 * // `upload.completed` čišćenje (T20) i `guild.deleted` korak 2 (T20) na ovu
 * // operaciju; Bean za BlobStore dolazi sa T26a. Kratak rok na `delete`
 * // (odluke 49/55/57) sprovodi se konfiguracijom klijenta pri povezivanju.
 */
class BlobCiscenjeServis(
    private val skladiste: BlobStore,
    private val jdbc: JdbcTemplate,
) {

    private val transakcije =
        TransactionTemplate(DataSourceTransactionManager(requireNotNull(jdbc.dataSource) { "JdbcTemplate bez veze" })).apply {
            // REQUIRES_NEW: odluka 57, korak 2 („U novoj kratkoj transakciji
            // (REQUIRES_NEW)”) i 49-tok „transakcija po h” (§7.4:1497). Ako
            // slušalac iz T20/T21 radi u svojoj transakciji, ova operacija je
            // NE joinuje: kvar skladišta vraća samo čišćenje tog heša.
            propagationBehavior = org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW
        }

    /**
     * Čisti jedan heš iz toka `resource.deleted` (odluka 49): objekat
     * `files/<heš>` i red `file.blob`, samo ako blob nema referenci.
     * Nema reda → kraj (ništa ne radi, bez greške); ne koristi upsert.
     */
    fun ocistiNakonBrisanjaResursa(hes: ByteArray) {
        transakcije.execute { ocistiPodBravom(hes, velicinaZaUpsert = null) }
    }

    /**
     * Čisti jedan heš iz toka posle odbijene finalizacije (odluka 57):
     * ako reda bloba nema, najpre upsert (pravi i zaključava red), pa
     * provera referenci i čišćenje.
     *
     * @param hes      SHA-256 sadržaja (32 bajta; PK kolona `file.blob.sha256`)
     * @param velicina očekivana veličina iz trajnog događaja
     *                 (`expected_size`, §5.7) — koristi se SAMO ako red bloba
     *                 pravimo; postojeći red se ne prepisuje
     */
    fun ocistiNakonOdbijeneFinalizacije(hes: ByteArray, velicina: Long) {
        transakcije.execute { ocistiPodBravom(hes, velicinaZaUpsert = velicina) }
    }

    /**
     * Zajednička izvedba — zove se ISKLJUČIVO unutar [transakcije], da bi
     * zaključani red, provera referenci, brisanje objekta i brisanje reda
     * bili sve-ili-ništa (odluka 49: „pod bravom”).
     */
    private fun ocistiPodBravom(hes: ByteArray, velicinaZaUpsert: Long?) {
        // Korak 1: zaključaj red — ili ga napravi (ulaz 57), ili stani (ulaz 49).
        if (velicinaZaUpsert == null) {
            val nemaReda = jdbc.queryForList("select sha256 from file.blob where sha256 = ? for update", hes).isEmpty()
            if (nemaReda) return // odluka 49: „nema reda: kraj” (§7.4:1498)
        } else {
            jdbc.update(
                // DO UPDATE dira kolonu PK (bez promene vrednosti): uzima
                // FOR UPDATE nivo brave i ne menja metapodatke postojećeg
                // reda (odluka 57, korak 2; §7.4:1504).
                "insert into file.blob (sha256, size_bytes, storage_key) values (?,?,?) " +
                    "on conflict (sha256) do update set sha256 = excluded.sha256",
                hes, velicinaZaUpsert, kljuc(hes),
            )
        }

        // Korak 2: pod bravom — da li sadržaj ponovo koristi neki resurs?
        val reference =
            jdbc.queryForObject(
                "select count(*) from file.resource_version where blob_sha256 = ?",
                Int::class.javaObjectType,
                hes,
            ) ?: 0
        if (reference > 0) return // sačuvaj objekat i red (odluka 49; odluka 57, korak 3)

        // Korak 3: PRVO objekat u skladištu, PA red u bazi (odluka 49).
        // Nepostojeći ključ nije greška (U5) — pokriva prekid posle brisanja
        // objekta, pre commit-a (§7.4:1508).
        skladiste.delete(kljuc(hes))
        jdbc.update("delete from file.blob where sha256 = ?", hes)
        // Kvar skladišta iznad baca StorageUnavailable pre ovog DELETE-a, pa
        // rollback vraća (eventualno upisani/zaključani) red — zapis za
        // ponovni pokušaj (§7.4 „Oporavak kad baza uspe, a skladište ne”).
    }

    /** `files/<heš>` — ključ iz §6.7 (storage_key) i §7.4 (odluka 49). */
    private fun kljuc(hes: ByteArray) = "files/" + hes.joinToString("") { "%02x".format(it) }
}
