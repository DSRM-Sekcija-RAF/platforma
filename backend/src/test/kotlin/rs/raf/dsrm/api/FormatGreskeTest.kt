package rs.raf.dsrm.api

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import rs.raf.dsrm.TestcontainersConfiguration
import rs.raf.dsrm.auth.T06Pomocno.Odgovor
import rs.raf.dsrm.auth.T06Pomocno.SVOJSTVO_KID
import rs.raf.dsrm.auth.T06Pomocno.SVOJSTVO_TAJNA
import rs.raf.dsrm.auth.T06Pomocno.login
import rs.raf.dsrm.auth.T06Pomocno.post
import rs.raf.dsrm.auth.T06Pomocno.register
import tools.jackson.databind.JsonNode

/**
 * Issue #22 / G-grupa: sve greške na auth rutama moraju da izađu u zajedničkom REST formatu
 * (tiket #22; §9.1–9.3). Testovi prolaze kroz pravi Spring dispatch na HTTP nivou, a ne kroz
 * izolovanu komponentu za rukovanje greškama — ugovor obuhvata više stvari odjednom:
 * Content-Type, zaglavlje X-Request-Id i telo bez internih detalja.
 */
@SpringBootTest(
  webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
  properties = [SVOJSTVO_KID, SVOJSTVO_TAJNA],
)
@Import(TestcontainersConfiguration::class)
class FormatGreskeTest(
  @Value("\${local.server.port}") private val port: Int,
  @Autowired private val jdbc: org.springframework.jdbc.core.JdbcTemplate,
) {

  /** Zajednička provera problem+json strukture iz §9.1: polja status/code/title/detail postoje i imaju tačne tipove. */
  private fun assertProblemFormat(o: Odgovor, ocekivaniStatus: Int, ocekivaniKod: String) {
    assertThat(o.status).describedAs("HTTP status; telo=%s", o.telo).isEqualTo(ocekivaniStatus)
    assertThat(o.glava("content-type").firstOrNull())
      .describedAs("§9.1: application/problem+json — Spring default {error:...} nije dovoljan")
      .startsWith("application/problem+json")
    val json: JsonNode = o.json
    listOf("status", "code", "title", "detail").forEach { polje ->
      assertThat(json.has(polje)).describedAs("polje '%s' mora postojati: %s", polje, o.telo).isTrue()
    }
    assertThat(json.path("status").isNumber).describedAs("status je number").isTrue()
    assertThat(json.path("code").isString).describedAs("code je string (frontend grana samo po njemu, §9.1)").isTrue()
    assertThat(json.path("code").asString()).describedAs("mašinski kod iz kataloga §9.3").isEqualTo(ocekivaniKod)
    assertThat(json.path("title").isString).isTrue()
    assertThat(json.path("detail").isString).isTrue()
    assertThat(o.telo.lowercase())
      .describedAs("§9.1: nikad stack trace, SQL ni interni id-evi")
      .doesNotContain("stack")
      .doesNotContain("exception")
      .doesNotContain("select ")
    val rid = o.glava("x-request-id")
    assertThat(rid).describedAs("§9.1: id zahteva ide u zaglavlje, ne u telo").hasSize(1)
    assertThat(rid.first()).isNotBlank()
  }

  /** G1+G2: 400 mora biti u istom formatu i za oštećen JSON i za zahtev kome nedostaje obavezno polje. */
  @Test
  fun `G1 G2 osecen JSON i nedostajuce polje daju 400 invalid_request u problem-json formatu`() {
    assertProblemFormat(post(port, "/api/v1/auth/register", "{\"email\": "), 400, "invalid_request")
    assertProblemFormat(
      post(port, "/api/v1/auth/register", """{"email":"g1-${System.nanoTime()}@t06.test","display_name":"Ana"}"""),
      400, "invalid_request",
    )
  }

  /** G2: duplikat emaila se prevodi iz konflikta jedinstvenog indeksa u 409 email_taken iz kataloga §9.3 — a ne u 500. */
  @Test
  fun `G2 duplikat emaila je 409 email_taken u zajednickom formatu`() {
    val email = "g2-${System.nanoTime()}@t06.test"
    assertThat(register(port, email, "IspravnaLozinka123", "Ana").status).isEqualTo(201)
    assertProblemFormat(register(port, email, "DrugaIspravna1234", "Anica"), 409, "email_taken")
  }

  /** G2: nepoznat email i pogrešna lozinka vraćaju potpuno istu grešku — odgovor ne sme da otkrije da li nalog postoji (§9.3). */
  @Test
  fun `G2 neispravni kredencijali su 401 invalid_credentials bez obzira na postojanje naloga`() {
    val email = "g3-${System.nanoTime()}@t06.test"
    assertThat(register(port, email, "IspravnaLozinka123", "Ana").status).isEqualTo(201)

    assertProblemFormat(login(port, "nepostojeca-g3@t06.test", "BiloSta123456789"), 401, "invalid_credentials")
    assertProblemFormat(login(port, email, "PogresnaLozinka1234"), 401, "invalid_credentials")
  }

  /**
   * G2: blokiran nalog sa ispravnom lozinkom dobija 403 account_disabled (§9.3).
   * Blokada se postavlja direktnim SQL-om — rutu za blokadu donosi kasniji tiket po roadmapu;
   * ovde se meri samo format odgovora.
   */
  @Test
  fun `G2 blokiran nalog sa ispravnom lozinkom je 403 account_disabled u formatu`() {
    val email = "g4-${System.nanoTime()}@t06.test"
    assertThat(register(port, email, "IspravnaLozinka123", "Ana").status).isEqualTo(201)
    // blokada naloga bez rute: stanje se postavlja direktnim SQL-om (isto fixture kao u P5)
    jdbc.update("update auth.account set status = 'disabled' where lower(email) = ?", email)
    assertProblemFormat(login(port, email, "IspravnaLozinka123"), 403, "account_disabled")
  }

  /** G2: greška 429 nosi dodatno polje retry_after (§9.1 dozvoljava dodatna polja po mašinskom kodu; §7.1: vrednost su cele sekunde). */
  @Test
  fun `G2 limitiran prijavni zahtev dodaje retry_after u problem-json`() {
    val email = "g5-${System.nanoTime()}@t06.test"
    assertThat(register(port, email, "IspravnaLozinka123", "Ana").status).isEqualTo(201)
    repeat(5) { login(port, email, "pogresna-$it") }
    val o = login(port, email, "pogresna-6")
    assertThat(o.status).describedAs("telo=%s", o.telo).isEqualTo(429)
    assertThat(o.glava("content-type").firstOrNull()).startsWith("application/problem+json")
    assertThat(o.json.path("code").asString()).isEqualTo("rate_limited")
    assertThat(o.json.path("retry_after").isNumber)
      .describedAs("§9.1: retry_after je dodatno polje po kodu (§7.1: cele sekunde)")
      .isTrue()
  }
}
