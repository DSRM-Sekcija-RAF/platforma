package rs.raf.dsrm.file.internal.blob

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import rs.raf.dsrm.file.internal.blob.memory.InMemoryBlobStore
import rs.raf.dsrm.file.internal.blob.s3.S3BlobStore
import java.time.Duration
import java.util.UUID

/**
 * Ugovorni test skladišta (§10.1 „Ugovor skladišta"): ISTI skup testova za
 * svaku implementaciju [BlobStore]. Pokriva U1–U5 i U9, uključujući odbijanje
 * pogrešne veličine (u oba smera) i istek potpisa (PUT i GET). U6–U8 se
 * proveravaju jednom, pri izboru implementacije (dokazi iz T05a; idempotentnost
 * provision-a i čitanje pravila nazad su ovde).
 *
 * Dva konkretna slučaja:
 *  - [InMemoryBlobStoreContractTest] — simulacija u memoriji;
 *  - [S3BlobStoreContractTest] — RustFS u Testcontainers-u, slika prikovana
 *    digestom iz T05a (rustfs 1.0.6).
 *
 * Preneto 1:1 iz s3-protokol-primer (faza A, dokazana 34/34); nazivi testova
 * srpski camelCase sa prefiksom scenarija, po dogovoru tima.
 */
abstract class BlobStoreContractTest {

    /** Implementacija koja se ispituje. */
    protected abstract fun store(): BlobStore

    /**
     * Uloga klijenta/pregledača (§7.4 korak 5): PUT bajtova na presigned URL.
     * Nad S3-om je to stvaran HTTP zahtev ka RustFS-u; nad InMemory simulacijom
     * skladišnog HTTP sloja. Asertacije su iste u oba slučaja.
     */
    protected abstract fun putBytes(url: String, body: ByteArray, contentType: String): PutResult

    /** Uloga klijenta: GET sa presigned URL-a (tok preuzimanja, §7.4). */
    protected abstract fun getBytes(url: String): GetResult

    data class PutResult(val status: Int)
    data class GetResult(val status: Int, val headers: Map<String, List<String>>, val body: ByteArray)

    /** Nov ključ po testu — testovi ne zavise jedan od drugog. */
    private fun uniqueKey(prefix: String): String = "$prefix${UUID.randomUUID()}"

    /** Objekat zadatog sadržaja na zadatom ključu (kroz pravi presigned PUT). */
    private fun upload(key: String, body: ByteArray): Int {
        val url = store().presignPut(key, Duration.ofSeconds(60), body.size.toLong(), "text/plain")
        return putBytes(url, body, "text/plain").status
    }

    /**
     * C1 · U2 + U4 — propisan PUT i čitanje posle upisa (read-after-write).
     *
     * Dato:  prazan prostor ključeva.
     * Kad:   izdamo presigned PUT (najavljena veličina i tip), klijent pošalje
     *        tačno toliko bajtova i ODMAH pitamo `stat`.
     * Onda:  PUT je prihvaćen (200), a `stat` već vidi da objekat postoji i da
     *        je veličina baš najavljena.
     *
     * Hvata: presigner koji nije uvezao veličinu/tip u potpis i skladište bez
     * atomičnog upisa (poluupis bi bio vidljiv pre kraja ili nikad).
     */
    @Test
    fun c01PropisanPutOstavljaObjekatAStatGaOdmahVidi() {
        val key = uniqueKey("staging/")
        val body = "sadrzaj-prvog-scenarija".toByteArray()

        val put = putBytes(
            store().presignPut(key, Duration.ofSeconds(60), body.size.toLong(), "application/pdf"),
            body, "application/pdf",
        )

        assertEquals(200, put.status, "PUT tacne velicine i tipa prolazi (U2)")
        val stat = store().stat(key)
        assertTrue(stat.exists, "stat ODMAH posle upisa vidi objekat (U4 read-after-write)")
        assertEquals(body.size.toLong(), stat.size, "stat vidi najavljenu velicinu")
    }

    /**
     * C2 · U2 — odbijanje pogrešne veličine.
     *
     * Dato:  presigned PUT sa najavljenom veličinom od 10 B.
     * Kad:   klijent pošalje samo 5 B (manje od najavljene).
     * Onda:  odgovor nije uspešan (nije 2xx; RustFS vraća 403 — nalaz T05a br. 1)
     *        i objekat nije ostavljen.
     *
     * Hvata: presigner koji NIJE uvezao Content-Length u SigV4 potpis — tada bi
     * skladište prihvatilo sadržaj druge veličine, a ugovor traži da URL bude
     * „ograničen na najavljenu veličinu". Tačan kod odbijanja ugovor ne garantuje.
     */
    @Test
    fun c02PutPogresneVelicineJeOdbijenBezObjekta() {
        val key = uniqueKey("staging/")
        val url = store().presignPut(key, Duration.ofSeconds(60), 10L, "text/plain")

        val put = putBytes(url, "kraci".toByteArray(), "text/plain") // 5 bajtova, najavljeno 10

        assertTrue(put.status !in 200..299, "pogresna velicina se odbija (nalaz T05a: RustFS vraca 403)")
        assertFalse(store().stat(key).exists, "odbijeni upis ne ostavlja objekat")
    }

    /**
     * C2b · U2/U9 — izmenjen (pokvaren) URL se odbija (nalaz revizije 1, O3).
     *
     * Dato:  ispravan presigned PUT.
     * Kad:   klijent pošalje zahtev na URL-u kom je izmenjen poslednji znak.
     * Onda:  odbijen (nije 2xx) i objekat nije ostavljen.
     *
     * Zašto: dokazuje da odbijanje ne živi u test klasi nego u store-u — nad
     * InMemory je nepoznat token, nad S3 potpis koji više ne odgovara.
     */
    @Test
    fun c02bPutSaIzmenjenimUrlomJeOdbijen() {
        val key = uniqueKey("staging/")
        val url = store().presignPut(key, Duration.ofSeconds(60), 5L, "text/plain")
        val pokvaren = url.dropLast(1) + "x"

        val put = putBytes(pokvaren, "kraci".toByteArray(), "text/plain")

        assertTrue(put.status !in 200..299, "izmenjen URL se odbija (potpis ne odgovara)")
        assertFalse(store().stat(key).exists, "odbijeni upis ne ostavlja objekat")
    }

    /**
     * C2c · U2 — telo VEĆE od najavljenog se takođe odbija (nalaz revizije 2, O-B).
     *
     * Dato:  presigned PUT sa najavljenih 10 B.
     * Kad:   klijent pošalje 20 B (više od najavljenog).
     * Onda:  odbijen (nije 2xx) i objekat nije ostavljen.
     *
     * Zašto: c02 dokazuje samo smer „manje"; uvezana veličina mora da štiti u
     * oba smera, inače bi se sadržaj mogao „prosiriti" preko najave.
     */
    @Test
    fun c02cPutVecegTelaJeOdbijen() {
        val key = uniqueKey("staging/")
        val url = store().presignPut(key, Duration.ofSeconds(60), 10L, "text/plain")

        val put = putBytes(url, "duzi-od-najavljenog!".toByteArray(), "text/plain") // 20 B, najavljeno 10

        assertTrue(put.status !in 200..299, "vece telo od najavljenog se odbija")
        assertFalse(store().stat(key).exists, "odbijeni upis ne ostavlja objekat")
    }

    /**
     * C2d · U2 — pogrešan Content-Type pri PUT se odbija (nalaz revizije 2, O-C).
     *
     * Dato:  presigned PUT sa tipom text/plain uvežanim u potpis.
     * Kad:   klijent pošalje tačnu veličinu, ali sa drugim Content-Type.
     * Onda:  odbijen (nije 2xx) i objekat nije ostavljen.
     *
     * Zašto: presign_put u ugovoru (§7.4) uvezuje i tip; bez ovoga bi
     * implementacija mogla da izda URL bez vezanog tipa.
     */
    @Test
    fun c02dPutSaPogresnimTipomJeOdbijen() {
        val key = uniqueKey("staging/")
        val url = store().presignPut(key, Duration.ofSeconds(60), 5L, "text/plain")

        val put = putBytes(url, "kraci".toByteArray(), "application/json") // tip ne odgovara potpisu

        assertTrue(put.status !in 200..299, "pogresan Content-Type se odbija")
        assertFalse(store().stat(key).exists, "odbijeni upis ne ostavlja objekat")
    }

    /**
     * C3 · U2 + §10.1 („uključujući istek potpisanog URL-a") — istek PUT potpisa.
     *
     * Dato:  presigned PUT sa rokom važenja od samo 1 s.
     * Kad:   klijent sačeka 2,5 s (potpis je sigurno istekao), pa pokuša PUT.
     * Onda:  zahtev je odbijen (nije 2xx) i objekat nije ostavljen.
     *
     * Hvata: implementaciju koja izdaje URL bez stvarnog roka (npr. InMemory
     * token bez ttl-a ili presigner bez signatureDuration).
     */
    @Test
    fun c03PutPosleIstekaPotpisaJeOdbijenBezObjekta() {
        val key = uniqueKey("staging/")
        val body = "istekao-potpis".toByteArray()
        val url = store().presignPut(key, Duration.ofSeconds(1), body.size.toLong(), "text/plain")
        Thread.sleep(2500) // potpis istekne (rok 1 s)

        val put = putBytes(url, body, "text/plain")

        assertTrue(put.status !in 200..299, "PUT po isteklom potpisu se odbija")
        assertFalse(store().stat(key).exists, "odbijeni upis ne ostavlja objekat")
    }

    /**
     * C3b · U3 — istek GET potpisa (nalaz revizije 2, O-A).
     *
     * Dato:  objekat postoji i izdat je presigned GET sa rokom od 1 s.
     * Kad:   klijent sačeka 2,5 s pa pokuša preuzimanje.
     * Onda:  GET je odbijen (nije 2xx), ali objekat OSTAJE — istekao je URL,
     *        ne sadržaj (za razliku od PUT isteka gde objekat ni ne nastane).
     *
     * Zašto: U3 traži „privremen" URL, a §10.1 „istek potpisanog URL-a" ne
     * pravi razliku između PUT i GET — bez ovoga bi implementacija koja izdaje
     * GET bez roka prolazila suite (nalaz O-A).
     */
    @Test
    fun c03bGetPosleIstekaPotpisaJeOdbijen() {
        val key = uniqueKey("files/")
        assertEquals(200, upload(key, "istekao-get-potpis".toByteArray()))
        val url = store().presignGet(key, Duration.ofSeconds(1), null)
        Thread.sleep(2500) // potpis istekne (rok 1 s)

        val get = getBytes(url)

        assertTrue(get.status !in 200..299, "GET po isteklom potpisu se odbija")
        assertTrue(store().stat(key).exists, "istek URL-a ne briše objekat")
    }

    /**
     * C4 · U3 — GET sa imenom i tipom iz potpisa.
     *
     * Dato:  objekat upisan pod ključem files/<heš> (ključ ne nosi ime ni tip).
     * Kad:   izdamo presigned GET sa Content-Disposition (ime fajla) i
     *        Content-Type zadatim u potpisu, pa klijent preuzme bajtove.
     * Onda:  200, bajtovi identični upisanim, a oba zaglavlja TAČNO ona iz
     *        potpisa (porede se normalizovano, malim slovima).
     *
     * Hvata: presigner koji ignoriše responseHeaders — u toku preuzimanja (§7.4)
     * ime i tip moraju da dolaze iz potpisa, jer je ključ heš.
     */
    @Test
    fun c04GetVracaBajtoveImeITipIzPotpisa() {
        val key = uniqueKey("files/")
        val body = "bajtovi-za-preuzimanje".toByteArray()
        assertEquals(200, upload(key, body))

        val getUrl = store().presignGet(
            key, Duration.ofSeconds(60),
            GetResponseHeaders(
                contentDisposition = "attachment; filename=\"predavanje-05.pdf\"",
                contentType = "application/pdf",
            ),
        )

        val get = getBytes(getUrl)
        assertEquals(200, get.status)
        assertArrayEquals(body, get.body, "bajtovi identicni onima upisanim")
        assertEquals(
            listOf("attachment; filename=\"predavanje-05.pdf\""),
            get.headers["content-disposition"],
            "ime dolazi iz potpisa, ne iz kljuca (kljuc je hes)",
        )
        assertEquals(listOf("application/pdf"), get.headers["content-type"], "tip dolazi iz potpisa")
    }

    /**
     * C5 · U5 + odluka 48 — snimak verify/ preživljava prepis staging-a.
     *
     * Dato:  sadržaj A u staging/, iskopiran u verify/ (snimak, §7.4 korak 7b).
     * Kad:   staging/ se prepiše sadržajem B — baš ono što „već izdat PUT URL
     *        ne opoziva se" (odluka 43) dozvoljava posle complete.
     * Onda:  verify/ i dalje sadrži A — isti broj bajtova i `open` čita A.
     *
     * Hvata: copy koji nije pravi snimak (prepisivanje izvora menja i kopiju) —
     * verifikacija mora da čita nepromenljiv objekat, inače bi neproveren
     * sadržaj završio pod files/<heš>.
     */
    @Test
    fun c05SnimakNaVerifyOstajePoslePrepisaStaginga() {
        val staging = uniqueKey("staging/")
        val verify = uniqueKey("verify/")
        val a = "sadrzaj-A-za-snimak".toByteArray()
        val b = "sadrzaj-B-prepisan-kasnije".toByteArray()

        assertEquals(200, upload(staging, a))
        store().copy(staging, verify) // snimak staging -> verify (§7.4 korak 7b)
        assertEquals(200, upload(staging, b)) // napadač/kašnjenje prepisuje staging

        val verifyStat = store().stat(verify)
        assertTrue(verifyStat.exists)
        assertEquals(a.size.toLong(), verifyStat.size, "snimak verify cuva A iako je staging prepisan (odluka 48)")
        assertArrayEquals(a, store().open(verify).readBytes(), "open cita ORIGINALNI snimak (U5)")
    }

    /**
     * C6 · U5 — stat nad nepostojećim ključem.
     *
     * Dato:  ključ pod kojim ništa nije upisano.
     * Kad:   pitamo `stat`.
     * Onda:  vraća exists = false, BEZ izuzetka.
     *
     * Zašto baš tako: verifikacija (§7.4) razlikuje „nema objekta" (ishod
     * content_missing) od greške skladišta (privremeni kvar → ponavljanje).
     */
    @Test
    fun c06StatNepostojecegVracaExistsFalse() {
        assertFalse(store().stat(uniqueKey("verify/")).exists, "nepostojeci kljuc: stat ne baca, vraca exists=false")
    }

    /**
     * C6 · U9 — open nad nepostojećim ključem baca TIPIZIRANU NotFound.
     *
     * Dato:  ključ pod kojim ništa nije upisano.
     * Kad:   pozovemo `open`.
     * Onda:  baca rs.raf.dsrm.file.internal.blob.NotFound — ne S3-ov
     * NoSuchKeyException ni drugi SDK tip (oni ne smeju da procure van
     * file.internal.blob.s3, §10.1).
     *
     * Hvata: adapter koji preskače mapiranje SDK grešaka u tipizirane.
     */
    @Test
    fun c06bOpenNepostojecegBacaNotFound() {
        assertThrows(NotFound::class.java) {
            store().open(uniqueKey("verify/"))
        }
    }

    /**
     * C6 · U5 — brisanje nepostojećeg ključa NIJE greška.
     *
     * Dato:  ključ pod kojim ništa nije upisano.
     * Kad:   pozovemo `delete`.
     * Onda:  prolazi tiho, bez izuzetka.
     *
     * Zašto baš tako: ponovljena isporuka događaja (§7.4 korak 7a — restart ili
     * duplikat) često briše ključ koji je već obrisan; čišćenje mora biti
     * idempotentno.
     */
    @Test
    fun c06cBrisanjeNepostojecegNijeGreska() {
        store().delete(uniqueKey("files/")) // bez izuzetka (U5)
    }

    /**
     * C6 · U9 — copy nad nepostojećim izvorom baca TIPIZIRANU NotFound
     * (nalaz revizije 1, O2).
     *
     * Dato:  staging/ ključ koji ne postoji — npr. lifecycle (U6) obrisao
     *        staging pre nego što je slušalac stigao da ga iskopira
     *        (§7.4 korak 7b).
     * Kad:   pozovemo `copy(staging, verify)`.
     * Onda:  baca rs.raf.dsrm.file.internal.blob.NotFound — na osnovu nje
     * slušalac evidentira ishod content_missing; sirova S3 greška bi to
     * pokvarila.
     */
    @Test
    fun c06eCopyNepostojecegBacaNotFound() {
        assertThrows(NotFound::class.java) {
            store().copy("staging/nema-${UUID.randomUUID()}", "verify/${UUID.randomUUID()}")
        }
    }

    /**
     * C6 · U5 — brisanje postojećeg ključa zaista uklanja objekat.
     *
     * Dato:  objekat upisan pod files/<heš>.
     * Kad:   pozovemo `delete`, pa `stat`.
     * Onda:  stat javlja exists = false (objekat više nije tamo).
     *
     * Ovo pokriva nalaz pregleda T05a br. 1: sam test „delete nepostojećeg"
     * nije dokazivao da brisanje uopšte briše postojeće.
     */
    @Test
    fun c06dBrisanjePostojecegUklanjaObjekat() {
        val key = uniqueKey("files/")
        assertEquals(200, upload(key, "brisanje-postojeceg".toByteArray()))

        store().delete(key)

        assertFalse(store().stat(key).exists, "objekat je uklonjen")
    }

    /**
     * C7 · U9 — zdravlje nad živim skladištem.
     *
     * Dato:  dostupno skladište.
     * Kad:   pitamo `health()`.
     * Onda:  vraća true (up).
     *
     * Zašto: provera zdravlja aplikacije (§3.5: /actuator/health uključuje
     * BlobStore.health; §9.3: 503 kad skladište ne radi) zavisi od ovoga.
     * Down-strana se vežba u c07b (samo S3 — memorija ne može da padne).
     */
    @Test
    fun c07HealthPrijavljujeDaJeSkladisteUp() {
        assertTrue(store().health(), "zivo skladiste je up (U9)")
    }

    /**
     * C8 · U6 + U8 — provision je idempotentan.
     *
     * Dato:  politika (istek po prefiksima staging/ i verify/, rok 1 dan,
     *        CORS origin domena aplikacije).
     * Kad:   pozovemo `provision` DVA PUTA — aplikacija ga zove pri svakom
     *        startu (§3.4: „pri startu, idempotentno").
     * Onda:  drugi poziv ne baca ništa, a skladište i dalje normalno radi.
     *
     * S3-specifično čitanje pravila nazad je u c08b (sa asertacijom iz nalaza
     * O1: tačno dva lifecycle pravila, bez dupliranja).
     */
    @Test
    fun c08ProvisionDvaputNeMenjaPonasanje() {
        val policy = ProvisionPolicy(
            expirePrefixes = listOf("staging/", "verify/"),
            expireAfter = Duration.ofDays(1),
            corsOrigin = "http://localhost:8080",
        )

        store().provision(policy)
        store().provision(policy) // drugi poziv: bez izuzetka

        // skladište i dalje radi normalno
        val key = uniqueKey("files/")
        assertEquals(200, upload(key, "posle-provisiona".toByteArray()))
        assertTrue(store().stat(key).exists)
    }
}
