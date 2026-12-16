package rs.raf.dsrm.auth

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import rs.raf.dsrm.TestcontainersConfiguration
import rs.raf.dsrm.auth.T06Pomocno.SVOJSTVO_KID
import rs.raf.dsrm.auth.T06Pomocno.SVOJSTVO_TAJNA
import rs.raf.dsrm.auth.T06Pomocno.login
import rs.raf.dsrm.auth.T06Pomocno.register

/**
 * Issue #22 / O-grupa, HTTP nivo: prag ograničavanja brzine iz §7.1 mora da važi na pravom
 * toku prijave — brojači su deljeni, 429 se vraća PRE provere lozinke, a ključ brojača je
 * normalizovan kao `lower(email)`.
 *
 * Sam prag i klizni prozor pokriveni su jediničnim testovima RateLimiter-a (OgranicenjeBrzineTest).
 * Ovde ostaju samo tvrdnje koje ruta dodaje: O1 (ivica 5→429 na realnom HTTP toku), O2 (blokirani
 * zahtev ne izvodi nijedan upit u bazu, dokazano brojačem upita) i O4 (veličina slova i razmaci
 * u ključu brojača).
 */
@SpringBootTest(
  webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
  properties = [SVOJSTVO_KID, SVOJSTVO_TAJNA],
)
@Import(TestcontainersConfiguration::class, SaBrojacUpita::class)
class OgranicenjeBrzineRuteTest(
  @Value("\${local.server.port}") private val port: Int,
  @Autowired private val jdbc: JdbcTemplate,
  @Autowired private val brojac: BrojacUpita,
) {

  private val lozika = "IspravnaLozinka123"

  private fun registrovaniNalog(oznaka: String): String {
    val email = "$oznaka-${System.nanoTime()}@t06.test"
    assertThat(register(port, email, lozika, "O $oznaka").status).isEqualTo(201)
    return email
  }

  /** O1: pet neuspešnih prijava prolazi (svaka 401), šesta u istom prozoru je 429 sa pozitivnim retry_after. */
  @Test
  fun `O1 na ruti peti neuspeh je jos 401 a sledeci 429 sa retry_after`() {
    val email = registrovaniNalog("o1")
    repeat(5) { i ->
      val g = login(port, email, "pogresna-$i")
      assertThat(g.status).describedAs("neuspeh #${i + 1} mora biti 401, ne 429".format()).isEqualTo(401)
      assertThat(g.kod).isEqualTo("invalid_credentials")
    }
    val blokirano = login(port, email, "jos-jedna")
    assertThat(blokirano.status).describedAs("telo=%s", blokirano.telo).isEqualTo(429)
    assertThat(blokirano.kod).isEqualTo("rate_limited")
    val retry = blokirano.json.path("retry_after")
    assertThat(retry.isNumber).describedAs("retry_after je ceo broj sekundi (§7.1), ne string").isTrue()
    assertThat(retry.asLong()).isBetween(1L, 600L)

    // i ispravna lozinka pod blokadom dobija 429: ograničavanje prethodi proveri lozinke (§7.1)
    assertThat(login(port, email, lozika).status).isEqualTo(429)
  }

  /** O2 (brojač upita): blokirani zahtev ne dira bazu — nula upita na nalog i sesiju; zahtev ispod praga čita nalog. */
  @Test
  fun `O2 blokirana prijava ne cita nalog ni sesiju, za razliku od one ispod praga`() {
    val email = registrovaniNalog("o2")

    // kontrola ispod praga: jedan neuspeh prolazi kroz čitanje naloga (korak 2 iz §7.1)
    brojac.reset()
    assertThat(login(port, email, "pogresna-1").status).isEqualTo(401)
    val upitaKontrola = brojac.broj("auth.account")
    assertThat(upitaKontrola).describedAs("401 putanja čita auth.account (SELECT lower(email))").isGreaterThan(0)

    repeat(4) { login(port, email, "pogresna-$it") } // do pet ukupno
    brojac.reset()
    assertThat(login(port, email, "pogresna-X").status).isEqualTo(429)
    assertThat(brojac.broj("auth.account"))
      .describedAs("429 se daje PRE čitanja naloga (§7.1 korak 1; brojač upita je deterministički dokaz)")
      .isEqualTo(0)
    assertThat(brojac.broj("auth.session")).isEqualTo(0)
  }

  /** O4: ključ brojača se normalizuje kao `lower(email)` (§6.3) — sve varijante zapisa istog emaila broje se zajedno. */
  @Test
  fun `O4 neuspesi prijavljeni u razlicitim zapisima istog emaila broje se zajedno`() {
    val email = registrovaniNalog("o4")
    val varijante = listOf(
      email.uppercase(),
      " $email ",
      email.replaceFirstChar(Char::uppercaseChar),
      email,
      email.uppercase(),
    )
    varijante.forEachIndexed { i, v ->
      assertThat(login(port, v, "pogresna-$i").status)
        .describedAs("varijanta '$v' #$i: 401 (isto brojanje kao lower(email) iz §6.3)").isEqualTo(401)
    }
    assertThat(login(port, email, "pogresna-6").status)
      .describedAs("pet mešanih neuspeha = pun prozor; šesti je 429 bez obzira na zapis")
      .isEqualTo(429)
  }
}
