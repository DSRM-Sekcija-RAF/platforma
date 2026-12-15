package rs.raf.dsrm.auth

import io.jsonwebtoken.Jwts
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import rs.raf.dsrm.TestcontainersConfiguration
import rs.raf.dsrm.auth.T06Pomocno.KID
import rs.raf.dsrm.auth.T06Pomocno.Odgovor
import rs.raf.dsrm.auth.T06Pomocno.SVOJSTVO_KID
import rs.raf.dsrm.auth.T06Pomocno.SVOJSTVO_TAJNA
import rs.raf.dsrm.auth.T06Pomocno.TAJNA
import rs.raf.dsrm.auth.T06Pomocno.kolacic
import rs.raf.dsrm.auth.T06Pomocno.login
import rs.raf.dsrm.auth.T06Pomocno.register
import java.security.MessageDigest
import java.text.Normalizer
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.UUID

/**
 * Issue #22 / P-grupa: prijava `POST /api/v1/auth/login` — svojstva JWT access tokena i refresh
 * kolačića (§7.1, odluke 27–29, 61), semantika 401 naspram 403 (odluka 58), NFC normalizacija
 * lozinke i pravilo „lozinka se ne skraćuje”.
 *
 * Fixture: svaki test najpre registruje nalog i proveri uspeh te registracije, pa pad posle toga
 * znači da nedostaje funkcija koja se ispituje — a ne da je test loše spremljen.
 */
@SpringBootTest(
  webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
  properties = [SVOJSTVO_KID, SVOJSTVO_TAJNA],
)
@Import(TestcontainersConfiguration::class)
class PrijavaTest(
  @Value("\${local.server.port}") private val port: Int,
  @Autowired private val jdbc: JdbcTemplate,
) {

  private val lozika = "IspravnaLozinka123"

  private fun emailec(oznaka: String) = "$oznaka-${System.nanoTime()}@t06.test"

  private fun registrovaniNalog(oznaka: String, lozinka: String = lozika): Pair<String, UUID> {
    val email = emailec(oznaka)
    assertThat(register(port, email, lozinka, "P $oznaka").status)
      .describedAs("fixture registracija za %s mora prvo da prođe", oznaka).isEqualTo(201)
    val id = jdbc.queryForObject(
      "select id from auth.account where lower(email) = ?", UUID::class.java, email.lowercase(),
    ) ?: error("fixture: nalog '$email' ne postoji")
    return email to id
  }

  private fun kolonije(odgovor: Odgovor): List<String> = odgovor.glava("set-cookie")

  /** Vraća minimum od n uzastopnih merenja jedne operacije; donja granica niza merenja je stabilnija od proseka. */
  private fun merenje(n: Int, blok: () -> Unit): Long =
    (1..n).map {
      val kreni = System.nanoTime()
      blok()
      Duration.ofNanos(System.nanoTime() - kreni).toMillis()
    }.min()

  // ---- P1 ----

  @Test
  fun `P1 uspesna prijava daje 200 sa tokenom HS256 kid sub sid i rokom od 15 minuta`() {
    val (email, nalogId) = registrovaniNalog("p1")
    val odgovor = login(port, email, lozika)

    assertThat(odgovor.status).describedAs("telo=%s", odgovor.telo).isEqualTo(200)
    val token = odgovor.json.path("access_token").asString()
    assertThat(token).isNotBlank()

    val kljuc = javax.crypto.spec.SecretKeySpec(TAJNA, "HmacSHA256")
    val jws = Jwts.parser().verifyWith(kljuc).build().parseSignedClaims(token)
    assertThat(jws.header.keyId).describedAs("kid mora postojati i biti aktivni (§7.1, rotacija)").isEqualTo(KID)
    assertThat(jws.header.algorithm).describedAs("HMAC-SHA256, nijedan drugi algoritam").isEqualTo("HS256")

    val tvrdnje = jws.payload
    assertThat(tvrdnje.subject).describedAs("sub = id naloga iz tabele").isEqualTo(nalogId.toString())
    val sidSesije = jdbc.queryForObject(
      "select id from auth.session where account_id = ? order by created_at desc limit 1", UUID::class.java, nalogId,
    )
    assertThat(tvrdnje.get("sid", String::class.java))
      .describedAs("sid = id reda sesije u bazi (§6.3)").isEqualTo(sidSesije.toString())

    val preostalo = Duration.between(Instant.now(), tvrdnje.expiration.toInstant()).seconds
    assertThat(preostalo).describedAs("§7.1: exp = izdavanje + 15 minuta; opseg 14–16 minuta pokriva obradu, a odbija podrazumevani rok biblioteke").isBetween(14 * 60L, 16 * 60L)
  }

  // ---- P2 ----

  @Test
  fun `P2 refresh kolacic je trajan HttpOnly Secure SameSite-Strict uzan path, a baza cuva SHA-256 dekodiranih bajtova`() {
    val (email, nalogId) = registrovaniNalog("p2")
    val odgovor = login(port, email, lozika)
    assertThat(odgovor.status).isEqualTo(200)

    val ceo = kolonije(odgovor).firstOrNull { it.trimStart().startsWith("refresh_token=") }
    assertThat(ceo).describedAs("mora postojati Set-Cookie refresh_token; zaglavlja=%s", odgovor.headeri.keys).isNotNull()
    assertThat(ceo).describedAs("odluka 28: HttpOnly (XSS ne krade), Secure").contains("HttpOnly").contains("Secure")
    assertThat(ceo).describedAs("§7.1: SameSite=Strict sprečava cross-site obnovu").contains("SameSite=Strict")
    assertThat(ceo).describedAs("§7.1: Path=/ je šira CSRF površina").contains("Path=/api/v1/auth")

    val maxAge = Regex("(?i)max-age=(\\d+)").find(ceo!!)?.groupValues?.get(1)?.toLong()
    assertThat(maxAge).describedAs("trajan kolačić (odluka 61): Max-Age mora postojati — session cookie je krivi odgovor").isNotNull()

    val vrednost = kolacic(odgovor, "refresh_token")!!
    assertThat(vrednost).describedAs("Base64URL BEZ dopune (§7.1): 43 znaka, bez '='").matches("[A-Za-z0-9_-]{43}")
    val bajtovi = Base64.getUrlDecoder().decode(vrednost)
    assertThat(bajtovi.size).describedAs("256 slučajnih bita = 32 bajta").isEqualTo(32)

    val red = jdbc.queryForMap(
      "select refresh_token_hash, expires_at, revoked_at from auth.session where account_id = ? order by created_at desc limit 1",
      nalogId,
    )
    val ocekivaniHes = MessageDigest.getInstance("SHA-256").digest(bajtovi)
    assertThat(java.util.Arrays.equals(red["refresh_token_hash"] as ByteArray, ocekivaniHes))
      .describedAs("§7.1: SHA-256 nad DEKODIRANIM BAJTOVIMA — ne nad stringom, ne plaintext (uporedivo iz kolačića)")
      .isTrue()
    assertThat(red["revoked_at"]).describedAs("nova sesija važi").isNull()

    val rok = Duration.between(Instant.now(), (red["expires_at"] as java.time.OffsetDateTime).toInstant()).seconds
    assertThat(rok).describedAs("sesija: 7 dana (§6.3)").isBetween(6L * 24 * 3600, 7L * 24 * 3600 + 120)
    assertThat(maxAge).describedAs("kolačić ističe ISTOVREMENO sa sesijom (§7.1 korak 5)")
      .isBetween(rok - 120, rok + 120)

    assertThat(jdbc.queryForObject("select last_login_at is not null from auth.account where id = ?", Boolean::class.java, nalogId))
      .describedAs("last_login_at se osvežava prijavom (§6.3)").isTrue()
  }

  @Test
  fun `P2b dve prijave istog naloga daju dve sesije sa razlicitim heševima`() {
    val (email, nalogId) = registrovaniNalog("p2b")
    val a = kolacic(login(port, email, lozika), "refresh_token")
    val b = kolacic(login(port, email, lozika), "refresh_token")
    assertThat(a).describedAs("oba kolačića postoje").isNotNull()
    assertThat(b).isNotNull()
    assertThat(a).describedAs("slučajni tokeni se ne smeju ponavljati").isNotEqualTo(b)
    val hesevi = jdbc.queryForList(
      "select refresh_token_hash from auth.session where account_id = ?", ByteArray::class.java, nalogId,
    )
    assertThat(hesevi).describedAs("jedan red po uređaju (§6.3)").hasSize(2)
    assertThat(hesevi.map { (it ?: ByteArray(0)).joinToString() }.distinct())
      .describedAs("heševi dve prijave su različiti").hasSize(2)
  }

  // ---- P3 ----

  @Test
  fun `P3 NFC se primenjuje pre provere — registracija u jednom zapisu, prijava u drugom uspeva`() {
    val nfc = "ć".repeat(15)
    val nfd = Normalizer.normalize(nfc, Normalizer.Form.NFD)
    assertThat(nfd).describedAs("fixture: različiti sirovi zapisi iste lozinke").isNotEqualTo(nfc)

    val (email1, _) = registrovaniNalog("p3a", nfd)
    assertThat(login(port, email1, nfc).status)
      .describedAs("NFD registracija + NFC prijava: odluka 61 je odbila poređenje po izvornom zapisu")
      .isEqualTo(200)

    val (email2, _) = registrovaniNalog("p3b", nfc)
    assertThat(login(port, email2, nfd).status).describedAs("i obrnuti smer").isEqualTo(200)
  }

  // ---- P4 ----

  @Test
  fun `P4 nepoznat email i pogrešna lozinka daju identicno telo, a Argon2 se racuna i za nepoznat email`() {
    val (email, _) = registrovaniNalog("p4")
    val strano = "nepostojeca-${System.nanoTime()}@t06.test"

    // Referenca se meri ISTOM cenom heširanja: uspešna prijava nad poznatim nalogom.
    val referenca = merenje(3) {
      assertThat(login(port, email, lozika).status).describedAs("referenca: uspešna prijava mora prvo da radi").isEqualTo(200)
    }

    val nepoznat = login(port, strano, lozika)
    val pogresna = login(port, email, "SvePogresnaLozinkica99999")
    assertThat(nepoznat.status).describedAs("nepoznat email: 401; telo=%s", nepoznat.telo).isEqualTo(401)
    assertThat(pogresna.status).isEqualTo(401)
    assertThat(nepoznat.kod).isEqualTo("invalid_credentials")
    assertThat(nepoznat.telo).describedAs("§9.3: ISTA poruka za oba — telo ne sme odavati postojanje naloga")
      .isEqualTo(pogresna.telo)

    // Donja granica: §7.1 traži da se i za nepoznat email računa Argon2id nad lažnim hešom.
    // Poredi se odnos prema sopstvenoj referenci, a ne apsolutne milisekunde: šum u sistemu samo
    // DODAJE vreme, dok greška (rani izlaz bez heširanja) skraćuje odgovor za redove veličine.
    val brzina = merenje(3) {
      assertThat(login(port, strano, lozika).status).describedAs("nepoznat: 401").isEqualTo(401)
    }
    assertThat(brzina)
      .describedAs("nepoznat email mora platiti heš: %d ms >= %d ms / 3 (ista cena kao za poznat)", brzina, referenca)
      .isGreaterThanOrEqualTo(referenca / 3)
  }

  // ---- P5, P6 ----

  @Test
  fun `P5 blokiran nalog sa ispravnom lozinkom daje 403 account_disabled bez sesije i bez kolačića`() {
    val (email, nalogId) = registrovaniNalog("p5")
    jdbc.update("update auth.account set status = 'disabled' where id = ?", nalogId)

    val odgovor = login(port, email, lozika)
    assertThat(odgovor.status).describedAs("odluka 58: tek posle provere kredencijala; telo=%s", odgovor.telo).isEqualTo(403)
    assertThat(odgovor.kod).isEqualTo("account_disabled")
    assertThat(kolonije(odgovor)).describedAs("pod blokadom ne sme osvanuti kolačić").isEmpty()
    assertThat(jdbc.queryForObject("select count(*) from auth.session where account_id = ?", Int::class.java, nalogId))
      .describedAs("sesija ne nastaje").isEqualTo(0)
  }

  @Test
  fun `P6 blokiran nalog sa pogresnom lozinkom daje 401 kao i aktivan — blokada ne sme da procure`() {
    val (email, nalogId) = registrovaniNalog("p6")
    jdbc.update("update auth.account set status = 'disabled' where id = ?", nalogId)

    val odgovor = login(port, email, "NijeNjegovaLozinka12345")
    assertThat(odgovor.status).describedAs("pogrešna lozinka: 401, NE 403 (odluka 58)").isEqualTo(401)
    assertThat(odgovor.kod).isEqualTo("invalid_credentials")
    assertThat(odgovor.telo).describedAs("telo identično kao za aktivan nalog s pogrešnom lozinkom")
      .isEqualTo(login(port, email, "DrugaPogresna12345678").telo)
  }

  // ---- P7 ----

  @Test
  fun `P7 prijava ima svoj opseg lozinke 1-128 — kratka je 401, a 0 i 129 tacaka su 400`() {
    val (emailKratka, _) = registrovaniNalog("p7a")
    assertThat(login(port, emailKratka, "x").status)
      .describedAs("1 tačka: validan FORMAT prijave (1–128) → 401, ne 400 — zajednički DTO sa registracijom kvari ovo")
      .isEqualTo(401)
    assertThat(login(port, emailKratka, "xxxxx").kod).isEqualTo("invalid_credentials")

    val (emailFormat, _) = registrovaniNalog("p7b")
    val prazna = login(port, emailFormat, "")
    assertThat(prazna.status).describedAs("0 tačaka je van 1–128 → 400").isEqualTo(400)
    assertThat(prazna.kod).isEqualTo("invalid_request")
    assertThat(login(port, emailFormat, "A".repeat(129)).status).isEqualTo(400)

    // 400 se ne broji u prag (§7.1: broji se SAMO 401 invalid_credentials), pa niz formatnih
    // grešaka ne sme da proizvede 429 — prijava i dalje mora da stigne do provere lozinke (401)
    assertThat(login(port, emailFormat, "").status).isEqualTo(400)
    assertThat(login(port, emailFormat, "").status).isEqualTo(400)
    assertThat(login(port, emailFormat, "pogresna").status)
      .describedAs("nakon niza 400-ica prijava i dalje STIŽE do provere lozinke (401, ne 429)").isEqualTo(401)
  }

  // ---- P8 ----

  @Test
  fun `P8 lozinka se ne skracuje — rep od 128 visebajtnih tacaka odlucuje o uspehu`() {
    val a = "č".repeat(128) // 128 kodnih tačaka = 256 UTF-8 bajtova
    assertThat(a.toByteArray().size).describedAs("fixture: granica u tačkama, ne u bajtovima").isGreaterThan(128)

    val (email, _) = registrovaniNalog("p8", a)
    assertThat(login(port, email, a).status).isEqualTo(200)
    // obe probe menjaju SAMO rep lozinke: kad bi heš video skraćeni ulaz (obrazac „prvih N bajtova”
    // koji je odluka 29 odbila), obe probe bi prošle kao 200 — zato se ovde očekuje 401
    assertThat(login(port, email, a.substring(0, 127)).status)
      .describedAs("prefiks od 127 tačaka ne sme da prođe").isEqualTo(401)
    assertThat(login(port, email, a.substring(0, 127) + "š").status)
      .describedAs("ista dužina, zamenjen poslednji znak: rep mora ući u heš").isEqualTo(401)

    val razmaci = " ".repeat(128)
    val (emailR, _) = registrovaniNalog("p8b", razmaci)
    assertThat(login(port, emailR, razmaci).status)
      .describedAs("svi razmaci se čuvaju, bez politike složenosti").isEqualTo(200)
  }
}
