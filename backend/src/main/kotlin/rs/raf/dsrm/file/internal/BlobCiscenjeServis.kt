package rs.raf.dsrm.file.internal

import rs.raf.dsrm.file.internal.blob.BlobStore
import org.springframework.jdbc.core.JdbcTemplate

/**
 * T20a · Zajednička transakciona operacija čišćenja jednog bloba (roadmap T20a;
 * §7.4 „Slušalac čišćenja (resource.deleted)” i „Čišćenje neuspelog otpremanja”;
 * odluke 49 i 57).
 *
 * RED faza — namerni stub: testovi u `CiscenjeBlobaTest` moraju da budu
 * kompajlirani da bi RED dokazivao PONAŠANJE (pad očekivanja), a ne grešku
 * kompilacije. Isti obrazac korišćen je u T05 („RED 34/34 padova nakon prenosa
 * testova sa stubovima (NotImplementedError)”).
 *
 * DVA javna ulaza nad jednom zajedničkom izvedbom (nalaz revizije O1): tokovi
 * se razlikuju samo kada red bloba ne postoji — odluka 49 kaže „nema reda:
 * kraj”, a odluka 57 traži upsert pa čišćenje.
 *
 * Željeno zajedničko ponašanje (implementacija sledi u GREEN fazi):
 *  1. jedna transakcija oko cele operacije (odluka 49: „pod bravom”);
 *  2. zaključavanje reda `file.blob`: ulaz 57 kroz
 *     `INSERT … ON CONFLICT (sha256) DO UPDATE SET sha256 = b.sha256`
 *     (pravi i zaključava nedostajući red, zaključava postojeći BEZ promene
 *     metapodataka; diranje kolone PK uzima FOR UPDATE nivo brave, §7.4
 *     „Zaštita od brisanja ponovo upotrebljenog sadržaja”); ulaz 49 kroz
 *     `SELECT … FOR UPDATE` — nema reda → kraj;
 *  3. pod bravom provera `resource_version.blob_sha256` — ako postoji
 *     referenca, objekat i red ostaju (odluka 49; odluka 57, korak 3);
 *  4. inače se PRVO briše objekat `files/<heš>` u skladištu, PA red `blob`
 *     (odluka 49: „red se briše tek posle objekta”);
 *  5. kvar skladišta (`StorageUnavailable`) prekida operaciju — rollback
 *     ostavlja red kao zapis za ponovni pokušaj (§7.4, „Oporavak kad baza
 *     uspe, a skladište ne”).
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

    /**
     * Čisti jedan heš iz toka `resource.deleted` (odluka 49): objekat
     * `files/<heš>` i red `file.blob`, samo ako blob nema referenci.
     * Nema reda → kraj (ništa ne radi, bez greške); ne koristi upsert.
     */
    fun ocistiNakonBrisanjaResursa(hes: ByteArray) {
        TODO("T20a GREEN faza: implementacija po §7.4 i odluci 49 — sledi tek posle odobrenja")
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
        TODO("T20a GREEN faza: implementacija po §7.4 i odluci 57 — sledi tek posle odobrenja")
    }
}
