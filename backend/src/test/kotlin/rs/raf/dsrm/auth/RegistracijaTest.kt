package rs.raf.dsrm.auth

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import rs.raf.dsrm.TestcontainersConfiguration
import rs.raf.dsrm.auth.T06Pomocno.kolacic
import rs.raf.dsrm.auth.T06Pomocno.login
import rs.raf.dsrm.auth.T06Pomocno.post
import rs.raf.dsrm.auth.T06Pomocno.register
import java.text.Normalizer

/**
 * Issue #22 / R-grupa: registracija `POST /api/v1/auth/register` — ugovor iz §7.1 i odluke 61:
 * 201 bez sesije, transakcija nalog+profil, granice polja i NFC normalizacija, 400 za format,
 * 409 za duplikat.
 *
 * Fixture: pozitivna kontrola (prva registracija koja mora proći u testu) dokazuje da mehanika
 * rade, pa pad na nekom drugom ulazu znači odsustvo funkcije — a ne loše spreman test.
 */
@SpringBootTest(
  webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
  properties = [T06Pomocno.SVOJSTVO_KID, T06Pomocno.SVOJSTVO_TAJNA],
)
@Import(TestcontainersConfiguration::class)
class RegistracijaTest(
  @Value("\${local.server.port}") private val port: Int,
  @Autowired private val jdbc: JdbcTemplate,
) {

  /** Jedinstven email po pozivu: Testcontainers baza se deli između testova u istoj klasi, pa adrese ne smeju da se sudare. */
  private fun emailec(oznaka: String) = "$oznaka-${System.nanoTime()}@t06.test"

  /** 18 kodnih tačaka — sigurno unutar granice 15–128 (naziv nosi donju granicu kao oznaku). */
  private fun lozinka15() = "IspravnaLozinka123"

  // ---- R1 ----

  /** R1: ispravna registracija daje 201 bez tela i bez prijave — odluka 61 je „automatsku prijavu” odbila, pa nema ni kolačića ni sesije. */
  @Test
  fun `R1 ispravna registracija daje 201 bez tela, bez kolačića i bez sesije, a nalog i profil imaju isti id`() {
    val email = emailec("r1")
    val odgovor = register(port, email, lozinka15(), "Ana Horić")

    assertThat(odgovor.status).describedAs("status; telo=%s", odgovor.telo).isEqualTo(201)
    assertThat(odgovor.telo).describedAs("201 ima prazno telo").isEmpty()
    assertThat(odgovor.glava("set-cookie")).describedAs("bez prijave: nema refresh kolačića").isEmpty()
    assertThat(odgovor.headeri.keys.filter { it.equals("authorization", true) }).isEmpty()

    val nalog = jdbc.queryForMap(
      "select id, status, password_hash from auth.account where lower(email) = ?", email.lowercase(),
    )
    val id = java.util.UUID.fromString(nalog["id"] as String)
    assertThat(nalog["status"]).describedAs("nalog startuje kao aktivan").isEqualTo("active")
    assertThat(nalog["password_hash"] as String)
      .describedAs("u bazi je Argon2id heš, ne lozinka")
      .startsWith("\$argon2id")
      .doesNotContain(lozinka15())

    val profil = jdbc.queryForMap("select display_name from users.profile where user_id = ?", id)
    assertThat((profil["display_name"] as String).trim()).isEqualTo("Ana Horić")

    val sesije = jdbc.queryForObject("select count(*) from auth.session where account_id = ?", Int::class.java, id)
    assertThat(sesije).describedAs("registracija ne otvara sesiju (§7.1 posle commit-a: bez sesije)").isEqualTo(0)
  }

  // ---- R2 ----

  /** R2: jedinstvenost se računa po indeksu `lower(email)` (§6.3); registracija, pronalaženje naloga i limit brzine moraju da dele isti ključ. */
  @Test
  fun `R2 duplikat koji se razlikuje samo u velicini slova i razmacima je 409 email_taken, a prijava uspeva obe verzije`() {
    val bazni = emailec("r2") // sve mali
    assertThat(register(port, bazni, lozinka15(), "Ana").status).describedAs("prva registracija mora proći").isEqualTo(201)

    val duplikat = "  " + bazni.replaceFirstChar(Char::uppercaseChar) + " "
    val odgovor = register(port, duplikat, "DrugaLozinka1234", "Anica")
    assertThat(odgovor.status).describedAs("status; telo=%s", odgovor.telo).isEqualTo(409)
    assertThat(odgovor.kod).isEqualTo("email_taken")

    // ista normalizacija važi i za pronalaženje naloga: prijava drugačije napisanom varijantom
    // istog emaila mora da prepozna nalog
    val prijava = login(port, duplikat.trim(), lozinka15())
    assertThat(prijava.status).describedAs("prijava kroz varijantu slova; telo=%s", prijava.telo).isEqualTo(200)
  }

  /** R3: jedinstvenost ne filtrira po statusu — email blokiranog naloga ostaje zauzet (§6.3: indeks je bez filtera). */
  @Test
  fun `R3 email blokiranog naloga je i dalje zauzet`() {
    val email = emailec("r3")
    assertThat(register(port, email, lozinka15(), "Ana").status).isEqualTo(201)
    val menjano = jdbc.update("update auth.account set status = 'disabled' where lower(email) = ?", email)
    assertThat(menjano).describedAs("fixture: blokada radi").isEqualTo(1)

    val odgovor = register(port, email, "DrugaLozinka1234", "Nova Ana")
    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(409)
    assertThat(odgovor.kod).isEqualTo("email_taken")
  }

  // ---- R4 ----

  /**
   * R4: neuspeh upisa profila mora da poništi i nalog — registracija je jedna transakcija nad dva
   * zapisa (odluka 22a, §7.1). Kvar se ubacuje privremenim DB triggerom koji pada na svakom INSERT
   * u users.profile; posle odbijene registracije ni nalog ni profil ne smeju da postoje.
   */
  @Test
  fun `R4 neuspeh profila u transakciji registracije ponistava i nalog`() {
    // pozitivna kontrola istog toka: registracija bez ulovljenog kvara mora da uspe,
    // da bi pad posle toga merio baš transakciju, a ne celu rutu
    assertThat(register(port, emailec("r4-ok"), lozinka15(), "Kontrola").status)
      .describedAs("kontrola: normalna registracija uspeva").isEqualTo(201)

    val email = emailec("r4")
    jdbc.execute("""
      create temporary function r4_baci_profil() returns trigger language plpgsql as ${'$'}${'$'}
      begin raise exception 'T06 R4: inekcija kvara users.profile'; end ${'$'}${'$'}
    """.trimIndent())
    jdbc.execute("create temporary trigger r4_kvar_profile before insert on users.profile for each row execute function r4_baci_profil()")
    try {
      val odgovor = register(port, email, lozinka15(), "Neće profil")
      assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(500)
      assertThat(odgovor.kod).describedAs("i pad nosi zajednički format (§9.1)").isEqualTo("internal_error")

      val nalozi = jdbc.queryForObject(
        "select count(*) from auth.account where lower(email) = ?", Int::class.java, email,
      )
      val profili = jdbc.queryForObject(
        "select count(*) from users.profile p where p.user_id in (select id from auth.account where lower(email) = ?)",
        Int::class.java, email,
      )
      assertThat(nalozi).describedAs("transakcija: ne sme ostati nalog bez profila").isEqualTo(0)
      assertThat(profili).isEqualTo(0)
    } finally {
      jdbc.execute("drop trigger if exists r4_kvar_profile on users.profile")
      jdbc.execute("drop function if exists r4_baci_profil()")
    }
  }

  // ---- R5 ----

  /** R5: granice emaila proveravaju se doslovnim primerima iz §7.1, sa obe strane svake granice dužine. */
  @Test
  fun `R5 email granice prihvataju i odbijaju tacno prema primerima iz arhitekture`() {
    // više-bajtne, NFC-stabilne ćirilice: 254 kodne tačke, ali VIŠE od 254 bajta u UTF-8 —
    // jedan prihvatajući primer prikazuje u kojoj jedinici se meri granica (kodne tačke, ne bajtovi)
    val domen = "primer.rs"
    val lokalni254 = "ć".repeat(254 - 1 - domen.length) + "@" + domen
    assertThat(lokalni254.codePointCount(0, lokalni254.length)).describedAs("fixture granice").isEqualTo(254)
    assertThat(lokalni254.toByteArray(Charsets.UTF_8).size).describedAs("fixture: UTF-8 duži od granice").isGreaterThan(254)

    listOf(
      " Ana+test@primer.rs " to 201,           // §7.1: spoljni razmaci se uklanjaju, znak + sme
      "a@x.rs" to 201,                          // najmanji ispravan: 1 lokalni, 1 domen
      lokalni254 to 201,                        // prihvatanje na samoj granici
      (lokalni254 + "ć") to 400,               // 255: korak preko
      "ana @primer.rs" to 400,                  // §7.1: unutrašnji razmak
      "ana@@primer.rs" to 400,                  // §7.1: dva @
      "ana@" to 400,                            // §7.1: prazan domen
      "@primer.rs" to 400,                      // prazan lokalni deo
      "ana${'\u0007'}@primer.rs" to 400,        // kontrolni znak
      "ana${'\n'}@primer.rs" to 400,            // prelom reda
    ).forEach { (email, ocekivano) ->
      // adrese ponavljamo između iteracija smeju jer odbijeni ulazi ne upisuju nalog,
      // a granične adrese se međusobno razlikuju
      val odgovor = register(port, email, lozinka15(), "R5")
      assertThat(odgovor.status).describedAs("email『%s』→ očekivano %d; telo=%s", email, ocekivano, odgovor.telo)
        .isEqualTo(ocekivano)
      if (ocekivano == 400) assertThat(odgovor.kod).describedAs("email %s".format(email)).isEqualTo("invalid_request")
    }
  }

  // ---- R6 ----

  /** R6: lozinka se normalizuje u NFC PRE brojanja (odluka 61), opseg 15–128 kodnih tačaka, bez politike složenosti. */
  @Test
  fun `R6 lozinka se normalizuje u NFC pre brojanja, prihvata 15-128 tacaka, bez politike složenosti`() {
    val nfd15 = Normalizer.normalize("ć".repeat(15), Normalizer.Form.NFD)  // 30 sirovih znakova, 15 NFC
    val nfd14 = Normalizer.normalize("ć".repeat(14), Normalizer.Form.NFD)  // 28 sirovih znakova, 14 NFC
    assertThat(nfd14.length).describedAs("NFD ima više od minimalnih 15, a NFC manje").isGreaterThan(15)

    assertThat(register(port, emailec("r6-nfc15"), nfd15, "Ana").status)
      .describedAs("15 tačaka nakon NFC-a: prihvati čak iako je sirovi zapis duži").isEqualTo(201)
    val kratka = register(port, emailec("r6-nfc14"), nfd14, "Ana")
    assertThat(kratka.status).describedAs("14 tačaka nakon NFC-a: 400 iako sirovi string broji više od 15; telo=%s", kratka.telo)
      .isEqualTo(400)
    assertThat(kratka.kod).isEqualTo("invalid_request")

    assertThat(register(port, emailec("r6-128"), "A".repeat(128), "Ana").status).isEqualTo(201)
    assertThat(register(port, emailec("r6-129"), "A".repeat(129), "Ana").status).isEqualTo(400)
    assertThat(register(port, emailec("r6-prazna"), "", "Ana").status).describedAs("prazna je formatna greška").isEqualTo(400)
    // „svi razmaci i veličina slova se čuvaju... nema obaveznih kombinacija”: 15 razmaka je validna lozinka
    assertThat(register(port, emailec("r6-razmaci"), " ".repeat(15), "Ana").status).isEqualTo(201)
  }

  // ---- R7 ----

  /** R7: display_name je 1–80 kodnih tačaka nakon trimovanja; kontrolni znakovi se odbijaju i na krajevima. */
  @Test
  fun `R7 display_name granice 1 do 80 tacaka i odbijanje kontrolnih znakova na krajevima`() {
    assertThat(register(port, emailec("r7-trim"), lozinka15(), "  Ana  ").status)
      .describedAs("spoljni razmaci se uklanjaju").isEqualTo(201)
    assertThat(register(port, emailec("r7-unutra"), lozinka15(), "Ana Marić Žarković").status)
      .describedAs("unutrašnji razmaci i dijakritika smeju").isEqualTo(201)

    val ime80 = "đ".repeat(80) // NFC-stabilno, 160 UTF-8 bajta — granica mora da broji tačke, ne bajtove
    assertThat(ime80.codePointCount(0, ime80.length)).isEqualTo(80)
    assertThat(register(port, emailec("r7-80"), lozinka15(), ime80).status).isEqualTo(201)

    val predugo = register(port, emailec("r7-81"), lozinka15(), ime80 + "đ")
    assertThat(predugo.status).describedAs("telo=%s", predugo.telo).isEqualTo(400)
    assertThat(predugo.kod).isEqualTo("invalid_request")

    assertThat(register(port, emailec("r7-prazno"), lozinka15(), "   ").status).isEqualTo(400)
    assertThat(register(port, emailec("r7-nl"), lozinka15(), "Ana" + '\n').status)
      .describedAs("prelom reda se odbija i na kraju").isEqualTo(400)
    assertThat(register(port, emailec("r7-tab"), lozinka15(), "Ana" + '\t').status).isEqualTo(400)
  }

  // ---- R8 ----

  /** R8: svaki neispravan zahtev je 400 invalid_request — nikad 401 ni 500; i nedostajuće polje i pogrešan tip su greška formata. */
  @Test
  fun `R8 osetecen JSON, nedostajuće polje i pogrešan tip daju 400 invalid_request, nikad 401`() {
    // nevalidan JSON
    val slomljen = post(port, "/api/v1/auth/register", "{\"email\": ", )
    assertThat(slomljen.status).describedAs("telo=%s", slomljen.telo).isEqualTo(400)
    assertThat(slomljen.kod).isEqualTo("invalid_request")

    // nedostaje obavezno polje
    val bezLozinke = post(port, "/api/v1/auth/register", """{"email":"r8-${System.nanoTime()}@t06.test","display_name":"Ana"}""")
    assertThat(bezLozinke.status).describedAs("telo=%s", bezLozinke.telo).isEqualTo(400)
    assertThat(bezLozinke.kod).isEqualTo("invalid_request")

    // pogrešan tip (broj umesto stringa)
    val pogresanTip = post(port, "/api/v1/auth/register", """{"email":"r8b-${System.nanoTime()}@t06.test","password":123456789012345,"display_name":"Ana"}""")
    assertThat(pogresanTip.status).describedAs("telo=%s", pogresanTip.telo).isEqualTo(400)
    assertThat(pogresanTip.kod).describedAs("tip je greška formata, ne kredencijala").isEqualTo("invalid_request")
  }
}
