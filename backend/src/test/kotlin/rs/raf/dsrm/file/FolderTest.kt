package rs.raf.dsrm.file

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import rs.raf.dsrm.TestcontainersConfiguration
import rs.raf.dsrm.auth.T06Pomocno.SVOJSTVO_KID
import rs.raf.dsrm.auth.T06Pomocno.SVOJSTVO_TAJNA
import rs.raf.dsrm.file.T17Pomocno.Korisnik
import rs.raf.dsrm.file.T17Pomocno.Zajednica
import rs.raf.dsrm.file.T17Pomocno.dodajClana
import rs.raf.dsrm.file.T17Pomocno.folder
import rs.raf.dsrm.file.T17Pomocno.koreni
import rs.raf.dsrm.file.T17Pomocno.napraviGuildTabeleAkoTreba
import rs.raf.dsrm.file.T17Pomocno.napraviUloguSaDozvoljom
import rs.raf.dsrm.file.T17Pomocno.napraviZajednicu
import rs.raf.dsrm.file.T17Pomocno.napustiZajednicu
import rs.raf.dsrm.file.T17Pomocno.registrujIUloguj
import rs.raf.dsrm.file.T17Pomocno.sadrzaj
import java.util.UUID

/**
 * T17 (issue: folderi zajednice): integracioni testovi CRUD operacija nad folderima preko REST API-ja.
 * Izvor: MVP_arhitektura §6.7, §6.13, §7.4 (Folderi), §8.2.
 *
 * Prethodnici: T08 (zajednica i provera dozvola), T17a (migracija file.folder).
 * Svaki test registruje sopstvene korisnike i pravi sopstvenu zajednicu, pa su nezavisni.
 *
 * Testovi su u fazi RED (TDD): padaju dok File modul ne bude implementiran.
 */
@SpringBootTest(
  webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
  properties = [SVOJSTVO_KID, SVOJSTVO_TAJNA],
)
@Import(TestcontainersConfiguration::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FolderTest(
  @Value("\${local.server.port}") private val port: Int,
  @Autowired private val jdbc: JdbcTemplate,
) {

  @BeforeAll
  fun guildTabele() {
    napraviGuildTabeleAkoTreba(jdbc)
  }

  /** Registruje korisnika i pravi zajednicu u kojoj je on vlasnik. */
  private fun vlasnikSaZajednicom(oznaka: String): Triple<Korisnik, Zajednica, UUID> {
    val korisnik = registrujIUloguj(port, jdbc, oznaka)
    val zajednica = napraviZajednicu(jdbc, korisnik.id)
    return Triple(korisnik, zajednica, zajednica.guildId)
  }

  // ---------------------------------------------------------------------------
  // F1–F3: Kreiranje i listanje
  // ---------------------------------------------------------------------------

  @Test
  fun `F1 kreiranje korenog foldera vraca 201 sa id-jem foldera`() {
    val (korisnik, _, guildId) = vlasnikSaZajednicom("f1")

    val odgovor = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Predavanja"), korisnik.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(201)
    assertThat(odgovor.json.path("id").asString()).describedAs("odgovor sadrži id novog foldera").isNotBlank()
  }

  @Test
  fun `F2 kreiranje podfoldera u postojecem folderu vraca 201`() {
    val (korisnik, _, guildId) = vlasnikSaZajednicom("f2")

    val koren = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Sesije"), korisnik.token)
    assertThat(koren.status).describedAs("fixture: koren").isEqualTo(201)
    val korenId = koren.json.path("id").asString()

    val pod = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Sesija 1", "parent_id" to korenId), korisnik.token)

    assertThat(pod.status).describedAs("telo=%s", pod.telo).isEqualTo(201)
    assertThat(pod.json.path("id").asString()).isNotBlank()
  }

  @Test
  fun `F3 listanje korena vraca kreirane foldere`() {
    val (korisnik, _, guildId) = vlasnikSaZajednicom("f3")

    T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Predavanja"), korisnik.token)
    T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Vežbe"), korisnik.token)

    val odgovor = T17Pomocno.get(port, koreni(guildId), korisnik.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(200)
    val imena: Set<String> = odgovor.json.toList().map { it.path("name").asString() }.toSet()
    assertThat(imena).isEqualTo(setOf("Predavanja", "Vežbe"))
  }

  // ---------------------------------------------------------------------------
  // F4–F6: Prikaz sadržaja
  // ---------------------------------------------------------------------------

  @Test
  fun `F4 sadrzaj foldera prikazuje podfoldere`() {
    val (korisnik, _, guildId) = vlasnikSaZajednicom("f4")

    val koren = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Sesije"), korisnik.token)
    val korenId = koren.json.path("id").asString()
    T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Sesija 1", "parent_id" to korenId), korisnik.token)
    T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Sesija 2", "parent_id" to korenId), korisnik.token)

    val odgovor = T17Pomocno.get(port, sadrzaj(guildId, UUID.fromString(korenId)), korisnik.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(200)
    val podImenica: Set<String> = odgovor.json.path("subfolders").toList().map { it.path("name").asString() }.toSet()
    assertThat(podImenica).isEqualTo(setOf("Sesija 1", "Sesija 2"))
  }

  @Test
  fun `F5 nepostojeci folder daje 404 folder_not_found`() {
    val (korisnik, _, guildId) = vlasnikSaZajednicom("f5")

    val odgovor = T17Pomocno.get(port, sadrzaj(guildId, UUID.randomUUID()), korisnik.token)

    assertThat(odgovor.status).isEqualTo(404)
    assertThat(odgovor.kod).isEqualTo("folder_not_found")
  }

  @Test
  fun `F6 folder iz druge zajednice daje 404 folder_not_found, ne 403`() {
    val (korisnikA, _, guildA) = vlasnikSaZajednicom("f6a")
    val (korisnikB, _, guildB) = vlasnikSaZajednicom("f6b")

    val folderA = T17Pomocno.post(port, koreni(guildA), mapOf("name" to "Tajni"), korisnikA.token)
    assertThat(folderA.status).describedAs("fixture").isEqualTo(201)
    val folderAId = UUID.fromString(folderA.json.path("id").asString())

    // Korisnik B traži folder iz zajednice A koristeći ID zajednice B — §6.13: 404
    val odgovor = T17Pomocno.get(port, sadrzaj(guildB, folderAId), korisnikB.token)

    assertThat(odgovor.status).isEqualTo(404)
    assertThat(odgovor.kod).isEqualTo("folder_not_found")
  }

  // ---------------------------------------------------------------------------
  // F7–F10: Ograničenja imena
  // ---------------------------------------------------------------------------

  @Test
  fun `F7 duplikat imena u istom roditelju daje 409 folder_name_taken`() {
    val (korisnik, _, guildId) = vlasnikSaZajednicom("f7")

    T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Predavanja"), korisnik.token)
    val duplikat = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Predavanja"), korisnik.token)

    assertThat(duplikat.status).describedAs("telo=%s", duplikat.telo).isEqualTo(409)
    assertThat(duplikat.kod).isEqualTo("folder_name_taken")
  }

  @Test
  fun `F8 isto ime u razlicitim roditeljima iste zajednice prolazi`() {
    val (korisnik, _, guildId) = vlasnikSaZajednicom("f8")

    val a = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Sesija 1"), korisnik.token)
    val b = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Sesija 2"), korisnik.token)
    val aId = a.json.path("id").asString()
    val bId = b.json.path("id").asString()

    val uA = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Slajdovi", "parent_id" to aId), korisnik.token)
    val uB = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Slajdovi", "parent_id" to bId), korisnik.token)

    assertThat(uA.status).describedAs("Slajdovi u Sesija 1").isEqualTo(201)
    assertThat(uB.status).describedAs("Slajdovi u Sesija 2").isEqualTo(201)
  }

  @Test
  fun `F9 isto ime korenog foldera u razlicitim zajednicama prolazi`() {
    val (korisnikA, _, guildA) = vlasnikSaZajednicom("f9a")
    val (korisnikB, _, guildB) = vlasnikSaZajednicom("f9b")

    val uA = T17Pomocno.post(port, koreni(guildA), mapOf("name" to "Predavanja"), korisnikA.token)
    val uB = T17Pomocno.post(port, koreni(guildB), mapOf("name" to "Predavanja"), korisnikB.token)

    assertThat(uA.status).isEqualTo(201)
    assertThat(uB.status).isEqualTo(201)
  }

  @Test
  fun `F10 preimenovanje u postojece ime istog roditelja daje 409 folder_name_taken`() {
    val (korisnik, _, guildId) = vlasnikSaZajednicom("f10")

    T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Predavanja"), korisnik.token)
    val drugi = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Vežbe"), korisnik.token)
    val drugiId = UUID.fromString(drugi.json.path("id").asString())

    val odgovor = T17Pomocno.patch(port, folder(drugiId), mapOf("name" to "Predavanja"), korisnik.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(409)
    assertThat(odgovor.kod).isEqualTo("folder_name_taken")
  }

  // ---------------------------------------------------------------------------
  // F11–F17: Premeštanje
  // ---------------------------------------------------------------------------

  @Test
  fun `F11 premestanje foldera u drugi folder uspeva`() {
    val (korisnik, _, guildId) = vlasnikSaZajednicom("f11")

    val a = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Stari"), korisnik.token)
    val b = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Novi"), korisnik.token)
    val aId = UUID.fromString(a.json.path("id").asString())
    val bId = b.json.path("id").asString()

    val odgovor = T17Pomocno.patch(port, folder(aId), mapOf("parent_id" to bId), korisnik.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isIn(200, 204)

    // Stari je sada podfolder Novog
    val sadrzajNovog = T17Pomocno.get(port, sadrzaj(guildId, UUID.fromString(bId)), korisnik.token)
    val podImena: Set<String> = sadrzajNovog.json.path("subfolders").toList().map { it.path("name").asString() }.toSet()
    assertThat(podImena).describedAs("Stari je sada podfolder Novog").contains("Stari")
  }

  @Test
  fun `F12 premestanje foldera na koren uspeva`() {
    val (korisnik, _, guildId) = vlasnikSaZajednicom("f12")

    val roditelj = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Roditelj"), korisnik.token)
    val roditeljId = roditelj.json.path("id").asString()
    val dete = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Dete", "parent_id" to roditeljId), korisnik.token)
    val deteId = UUID.fromString(dete.json.path("id").asString())

    // Premesti dete na koren (parent_id = null)
    val odgovor = T17Pomocno.patch(port, folder(deteId), mapOf("parent_id" to null), korisnik.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isIn(200, 204)

    // Dete se sada pojavljuje u korenima
    val koreniOdgovor = T17Pomocno.get(port, koreni(guildId), korisnik.token)
    val imena: Set<String> = koreniOdgovor.json.toList().map { it.path("name").asString() }.toSet()
    assertThat(imena).describedAs("Dete se sada pojavljuje u korenima").contains("Dete")
  }

  @Test
  fun `F13 premestanje foldera u sebe daje 409 folder_cycle`() {
    val (korisnik, _, guildId) = vlasnikSaZajednicom("f13")

    val f = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Folder"), korisnik.token)
    val fId = UUID.fromString(f.json.path("id").asString())

    val odgovor = T17Pomocno.patch(port, folder(fId), mapOf("parent_id" to fId.toString()), korisnik.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(409)
    assertThat(odgovor.kod).isEqualTo("folder_cycle")
  }

  @Test
  fun `F14 premestanje foldera u sopstveno dete daje 409 folder_cycle`() {
    val (korisnik, _, guildId) = vlasnikSaZajednicom("f14")

    val roditelj = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Roditelj"), korisnik.token)
    val roditeljId = roditelj.json.path("id").asString()
    val dete = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Dete", "parent_id" to roditeljId), korisnik.token)
    val deteId = dete.json.path("id").asString()

    val odgovor = T17Pomocno.patch(port, folder(UUID.fromString(roditeljId)), mapOf("parent_id" to deteId), korisnik.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(409)
    assertThat(odgovor.kod).isEqualTo("folder_cycle")
  }

  @Test
  fun `F15 premestanje foldera u duboki potomak daje 409 folder_cycle`() {
    val (korisnik, _, guildId) = vlasnikSaZajednicom("f15")

    // A -> B -> C; pokušaj premeštanja A u C
    val a = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "A"), korisnik.token)
    val aId = a.json.path("id").asString()
    val b = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "B", "parent_id" to aId), korisnik.token)
    val bId = b.json.path("id").asString()
    val c = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "C", "parent_id" to bId), korisnik.token)
    val cId = c.json.path("id").asString()

    val odgovor = T17Pomocno.patch(port, folder(UUID.fromString(aId)), mapOf("parent_id" to cId), korisnik.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(409)
    assertThat(odgovor.kod).isEqualTo("folder_cycle")
  }

  @Test
  fun `F16 premestanje foldera u brata koji nije potomak uspeva`() {
    val (korisnik, _, guildId) = vlasnikSaZajednicom("f16")

    val a = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "A"), korisnik.token)
    val aId = a.json.path("id").asString()
    val b = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "B"), korisnik.token)
    val bId = b.json.path("id").asString()

    val odgovor = T17Pomocno.patch(port, folder(UUID.fromString(aId)), mapOf("parent_id" to bId), korisnik.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isIn(200, 204)
  }

  @Test
  fun `F17 premestanje foldera u folder druge zajednice daje 404 folder_not_found`() {
    val (korisnikA, _, guildA) = vlasnikSaZajednicom("f17a")
    val (korisnikB, _, guildB) = vlasnikSaZajednicom("f17b")

    val fA = T17Pomocno.post(port, koreni(guildA), mapOf("name" to "MojFolder"), korisnikA.token)
    val fAId = UUID.fromString(fA.json.path("id").asString())
    val fB = T17Pomocno.post(port, koreni(guildB), mapOf("name" to "TudjFolder"), korisnikB.token)
    val fBId = fB.json.path("id").asString()

    // A pokušava premestiti svoj folder u folder zajednice B
    val odgovor = T17Pomocno.patch(port, folder(fAId), mapOf("parent_id" to fBId), korisnikA.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(404)
    assertThat(odgovor.kod).isEqualTo("folder_not_found")
  }

  // ---------------------------------------------------------------------------
  // F18–F21: Brisanje
  // ---------------------------------------------------------------------------

  @Test
  fun `F18 brisanje praznog foldera vraca 204`() {
    val (korisnik, _, guildId) = vlasnikSaZajednicom("f18")

    val f = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Privremeni"), korisnik.token)
    val fId = UUID.fromString(f.json.path("id").asString())

    val odgovor = T17Pomocno.delete(port, folder(fId), korisnik.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(204)

    // Folder se više ne pojavljuje u korenima
    val koreniOdgovor = T17Pomocno.get(port, koreni(guildId), korisnik.token)
    val imena: Set<String> = koreniOdgovor.json.toList().map { it.path("name").asString() }.toSet()
    assertThat(imena).describedAs("obrisan folder nestaje iz korena").doesNotContain("Privremeni")
  }

  @Test
  fun `F19 brisanje foldera koji ima podfolder daje 409 folder_not_empty`() {
    val (korisnik, _, guildId) = vlasnikSaZajednicom("f19")

    val roditelj = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Roditelj"), korisnik.token)
    val roditeljId = UUID.fromString(roditelj.json.path("id").asString())
    T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Dete", "parent_id" to roditeljId.toString()), korisnik.token)

    val odgovor = T17Pomocno.delete(port, folder(roditeljId), korisnik.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(409)
    assertThat(odgovor.kod).isEqualTo("folder_not_empty")
  }

  @Test
  fun `F20 brisanje foldera koji ima materijal daje 409 folder_not_empty`() {
    val (korisnik, _, guildId) = vlasnikSaZajednicom("f20")

    val f = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "SaMaterijalom"), korisnik.token)
    val fId = UUID.fromString(f.json.path("id").asString())

    // Ubaci folder_item direktno u bazu (simulira dodavanje materijala iz T22)
    val resourceId = UUID.randomUUID()
    val blobSha = ByteArray(32) { 0x42 }
    jdbc.update(
      "INSERT INTO file.blob (sha256, size_bytes, storage_key) VALUES (?, ?, ?)",
      blobSha, 100L, "files/test",
    )
    jdbc.update(
      "INSERT INTO file.resource (id, guild_id, name, created_by) VALUES (?, ?, ?, ?)",
      resourceId, guildId, "test.pdf", korisnik.id,
    )
    jdbc.update(
      "INSERT INTO file.folder_item (folder_id, resource_id, guild_id, added_by, added_at) VALUES (?, ?, ?, ?, now())",
      fId, resourceId, guildId, korisnik.id,
    )

    val odgovor = T17Pomocno.delete(port, folder(fId), korisnik.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(409)
    assertThat(odgovor.kod).isEqualTo("folder_not_empty")
  }

  @Test
  fun `F21 brisanje nepostojeceg foldera daje 404 folder_not_found`() {
    val (korisnik, _, _) = vlasnikSaZajednicom("f21")

    val odgovor = T17Pomocno.delete(port, folder(UUID.randomUUID()), korisnik.token)

    assertThat(odgovor.status).isEqualTo(404)
    assertThat(odgovor.kod).isEqualTo("folder_not_found")
  }

  // ---------------------------------------------------------------------------
  // F22–F28: Autorizacija (§7.4 tabela Folderi, §7.2)
  // ---------------------------------------------------------------------------

  @Test
  fun `F22 neclan zajednice dobija 403 za listanje foldera`() {
    val (vlasnik, _, guildId) = vlasnikSaZajednicom("f22-vlasnik")
    val neclan = registrujIUloguj(port, jdbc, "f22-neclan")
    // neclan NIJE dodat u zajednicu

    val odgovor = T17Pomocno.get(port, koreni(guildId), neclan.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(403)
  }

  @Test
  fun `F23 clan bez FILES_WRITE dobija 403 za kreiranje foldera`() {
    val (vlasnik, zajednica, guildId) = vlasnikSaZajednicom("f23-vlasnik")
    val citac = registrujIUloguj(port, jdbc, "f23-citac")
    // Uloga sa samo FILES_READ (bit 7), bez FILES_WRITE (bit 8)
    val samoReadRoleId = napraviUloguSaDozvoljom(jdbc, guildId, "SamoCitanje-f23", 7)
    dodajClana(jdbc, guildId, citac.id, samoReadRoleId)

    val odgovor = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Zabranjeno"), citac.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(403)
  }

  @Test
  fun `F24 clan sa FILES_WRITE kreira folder uspesno`() {
    val (vlasnik, zajednica, guildId) = vlasnikSaZajednicom("f24-vlasnik")
    val clan = registrujIUloguj(port, jdbc, "f24-clan")
    dodajClana(jdbc, guildId, clan.id, zajednica.clanRoleId)

    val odgovor = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Dozvoljeno"), clan.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(201)
  }

  @Test
  fun `F25 autor sa FILES_WRITE preimenjuje svoj folder`() {
    val (vlasnik, zajednica, guildId) = vlasnikSaZajednicom("f25-vlasnik")
    val autor = registrujIUloguj(port, jdbc, "f25-autor")
    dodajClana(jdbc, guildId, autor.id, zajednica.clanRoleId)

    val f = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Staro"), autor.token)
    assertThat(f.status).describedAs("fixture").isEqualTo(201)
    val fId = UUID.fromString(f.json.path("id").asString())

    val odgovor = T17Pomocno.patch(port, folder(fId), mapOf("name" to "Novo"), autor.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isIn(200, 204)
  }

  @Test
  fun `F26 ne-autor sa FILES_WRITE ne moze preimeniti tudj folder`() {
    val (vlasnik, zajednica, guildId) = vlasnikSaZajednicom("f26-vlasnik")
    val autor = registrujIUloguj(port, jdbc, "f26-autor")
    val drugi = registrujIUloguj(port, jdbc, "f26-drugi")
    dodajClana(jdbc, guildId, autor.id, zajednica.clanRoleId)
    dodajClana(jdbc, guildId, drugi.id, zajednica.clanRoleId)

    val f = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Autorovo"), autor.token)
    assertThat(f.status).describedAs("fixture").isEqualTo(201)
    val fId = UUID.fromString(f.json.path("id").asString())

    // Drugi (sa FILES_WRITE, ali nije autor) pokušava preimenovanje
    val odgovor = T17Pomocno.patch(port, folder(fId), mapOf("name" to "Preuzeto"), drugi.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(403)
  }

  @Test
  fun `F27 ne-autor sa FILES_MANAGE preimenjuje tudj folder`() {
    val (vlasnik, zajednica, guildId) = vlasnikSaZajednicom("f27-vlasnik")
    val autor = registrujIUloguj(port, jdbc, "f27-autor")
    val admin = registrujIUloguj(port, jdbc, "f27-admin")
    dodajClana(jdbc, guildId, autor.id, zajednica.clanRoleId)
    dodajClana(jdbc, guildId, admin.id, zajednica.adminRoleId)

    val f = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Autorovo"), autor.token)
    assertThat(f.status).describedAs("fixture").isEqualTo(201)
    val fId = UUID.fromString(f.json.path("id").asString())

    // Admin (sa FILES_MANAGE) preimenjuje tuđ folder
    val odgovor = T17Pomocno.patch(port, folder(fId), mapOf("name" to "Upravljano"), admin.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isIn(200, 204)
  }

  @Test
  fun `F28 bivsi clan sa statusom left dobija 403`() {
    val (vlasnik, zajednica, guildId) = vlasnikSaZajednicom("f28-vlasnik")
    val clan = registrujIUloguj(port, jdbc, "f28-clan")
    dodajClana(jdbc, guildId, clan.id, zajednica.clanRoleId)

    // Napusti zajednicu
    napustiZajednicu(jdbc, guildId, clan.id)

    val odgovor = T17Pomocno.get(port, koreni(guildId), clan.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(403)
  }

  // ---------------------------------------------------------------------------
  // F29: Preimenovanje foldera
  // ---------------------------------------------------------------------------

  @Test
  fun `F29 preimenovanje foldera menja ime`() {
    val (korisnik, _, guildId) = vlasnikSaZajednicom("f29")

    val f = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Staro ime"), korisnik.token)
    val fId = UUID.fromString(f.json.path("id").asString())

    T17Pomocno.patch(port, folder(fId), mapOf("name" to "Novo ime"), korisnik.token)

    val koreniOdgovor = T17Pomocno.get(port, koreni(guildId), korisnik.token)
    val imena: Set<String> = koreniOdgovor.json.toList().map { it.path("name").asString() }.toSet()
    assertThat(imena).describedAs("novo ime je vidljivo").contains("Novo ime")
    assertThat(imena).describedAs("staro ime je nestalo").doesNotContain("Staro ime")
  }

  // ---------------------------------------------------------------------------
  // F30: Kreiranje sa nepostojećim roditeljem
  // ---------------------------------------------------------------------------

  @Test
  fun `F30 kreiranje foldera sa nepostojecim roditeljem daje 404 folder_not_found`() {
    val (korisnik, _, guildId) = vlasnikSaZajednicom("f30")

    val odgovor = T17Pomocno.post(
      port, koreni(guildId),
      mapOf("name" to "Sirotče", "parent_id" to UUID.randomUUID().toString()),
      korisnik.token,
    )

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(404)
    assertThat(odgovor.kod).isEqualTo("folder_not_found")
  }

  // ---------------------------------------------------------------------------
  // F31: Brisanje foldera od strane ne-autora
  // ---------------------------------------------------------------------------

  @Test
  fun `F31 ne-autor sa FILES_WRITE ne moze obrisati tudj folder`() {
    val (vlasnik, zajednica, guildId) = vlasnikSaZajednicom("f31-vlasnik")
    val autor = registrujIUloguj(port, jdbc, "f31-autor")
    val drugi = registrujIUloguj(port, jdbc, "f31-drugi")
    dodajClana(jdbc, guildId, autor.id, zajednica.clanRoleId)
    dodajClana(jdbc, guildId, drugi.id, zajednica.clanRoleId)

    val f = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Autorovo"), autor.token)
    val fId = UUID.fromString(f.json.path("id").asString())

    val odgovor = T17Pomocno.delete(port, folder(fId), drugi.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(403)
  }

  @Test
  fun `F32 ne-autor sa FILES_MANAGE moze obrisati tudj prazan folder`() {
    val (vlasnik, zajednica, guildId) = vlasnikSaZajednicom("f32-vlasnik")
    val autor = registrujIUloguj(port, jdbc, "f32-autor")
    val admin = registrujIUloguj(port, jdbc, "f32-admin")
    dodajClana(jdbc, guildId, autor.id, zajednica.clanRoleId)
    dodajClana(jdbc, guildId, admin.id, zajednica.adminRoleId)

    val f = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Autorovo"), autor.token)
    val fId = UUID.fromString(f.json.path("id").asString())

    val odgovor = T17Pomocno.delete(port, folder(fId), admin.token)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(204)
  }

  // ---------------------------------------------------------------------------
  // F33–F34: Događaji (§5.7: folder.changed)
  // ---------------------------------------------------------------------------

  @Test
  fun `F33 kreiranje foldera emituje folder_changed dogadjaj`() {
    val (korisnik, _, guildId) = vlasnikSaZajednicom("f33")

    // Počisti eventualne nedovršene događaje
    jdbc.update("DELETE FROM platform.event_publication")

    val f = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "Novi"), korisnik.token)
    assertThat(f.status).describedAs("fixture").isEqualTo(201)

    // Proveri da je objavljen FolderChanged događaj
    val dogadjaji = jdbc.queryForList(
      "SELECT event_type, serialized_event FROM platform.event_publication WHERE event_type LIKE '%FolderChanged%'",
    )
    assertThat(dogadjaji).describedAs("mora postojati bar jedan FolderChanged").isNotEmpty()
  }

  @Test
  fun `F34 brisanje foldera emituje folder_changed dogadjaj`() {
    val (korisnik, _, guildId) = vlasnikSaZajednicom("f34")

    val f = T17Pomocno.post(port, koreni(guildId), mapOf("name" to "BrisiMe"), korisnik.token)
    assertThat(f.status).describedAs("fixture").isEqualTo(201)
    val fId = UUID.fromString(f.json.path("id").asString())

    jdbc.update("DELETE FROM platform.event_publication")

    T17Pomocno.delete(port, folder(fId), korisnik.token)

    val dogadjaji = jdbc.queryForList(
      "SELECT event_type, serialized_event FROM platform.event_publication WHERE event_type LIKE '%FolderChanged%'",
    )
    assertThat(dogadjaji).describedAs("brisanje mora emitovati FolderChanged").isNotEmpty()
  }

  // ---------------------------------------------------------------------------
  // F35: Kreiranje sa roditeljem iz druge zajednice
  // ---------------------------------------------------------------------------

  @Test
  fun `F35 kreiranje podfoldera ciji roditelj pripada drugoj zajednici daje 404`() {
    val (korisnikA, _, guildA) = vlasnikSaZajednicom("f35a")
    val (korisnikB, _, guildB) = vlasnikSaZajednicom("f35b")

    val roditeljA = T17Pomocno.post(port, koreni(guildA), mapOf("name" to "Roditelj"), korisnikA.token)
    assertThat(roditeljA.status).describedAs("fixture").isEqualTo(201)
    val roditeljAId = roditeljA.json.path("id").asString()

    // B pokušava da napravi podfolder u zajednici B sa roditeljem iz zajednice A
    val odgovor = T17Pomocno.post(
      port, koreni(guildB),
      mapOf("name" to "Uljez", "parent_id" to roditeljAId),
      korisnikB.token,
    )

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(404)
    assertThat(odgovor.kod).isEqualTo("folder_not_found")
  }
}
