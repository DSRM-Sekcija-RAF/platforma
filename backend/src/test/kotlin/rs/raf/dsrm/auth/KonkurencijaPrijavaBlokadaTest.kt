package rs.raf.dsrm.auth

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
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
import java.sql.DriverManager
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Issue #22 / K-grupa: konkurentna prijava i blokada naloga — oba redosleda iz scenarija
 * „Konkurentnost” u §7.1 i odluke 58.
 *
 * „Blokada” se ovde izvodi iz posebne SQL veze: drži FOR UPDATE bravu na redu naloga,
 * postavlja status 'disabled' i opoziva sesije — ista operacija koju radi Auth.revokeSessions
 * (rutu za blokadu donosi kasniji tiket po roadmapu).
 */
@SpringBootTest(
  webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
  properties = [SVOJSTVO_KID, SVOJSTVO_TAJNA],
)
@Import(TestcontainersConfiguration::class)
class KonkurencijaPrijavaBlokadaTest(
  @Value("\${local.server.port}") private val port: Int,
  @Autowired private val jdbc: JdbcTemplate,
  @Autowired private val auth: Auth,
  @Autowired private val postgres: org.testcontainers.postgresql.PostgreSQLContainer,
) {

  private val lozika = "IspravnaLozinka123"

  private fun registrovaniNalog(oznaka: String): Pair<String, UUID> {
    val email = "$oznaka-${System.nanoTime()}@t06.test"
    assertThat(register(port, email, lozika, "K $oznaka").status).describedAs("fixture").isEqualTo(201)
    val id = jdbc.queryForObject("select id from auth.account where lower(email) = ?", UUID::class.java, email)
      ?: error("fixture: nalog '$email' ne postoji")
    return email to id
  }

  /**
   * Pomoćnik koji drži FOR UPDATE bravu nad redom naloga u otvorenoj transakciji, dok test ne
   * potvrdi izmene — ovako se opisuje korak iz scenarija „Konkurentnost” (§7.1) u kome blokada
   * menja red naloga dok je prijava u toku.
   */
  private class DrzalacBrave(val nalogId: UUID, val veza: java.sql.Connection) : AutoCloseable {
    init {
      veza.autoCommit = false
      veza.createStatement().use { it.executeQuery("select id from auth.account where id = '$nalogId' for update") }
    }

    fun zakljuciIOpozovi() {
      veza.createStatement().use { st ->
        st.execute("update auth.account set status = 'disabled' where id = '$nalogId'")
        st.execute("update auth.session set revoked_at = now() where account_id = '$nalogId' and revoked_at is null")
      }
    }

    fun potvrdi() = veza.commit()
    override fun close() {
      runCatching { veza.rollback(); veza.close() }
    }
  }

  private fun veza(): java.sql.Connection =
    DriverManager.getConnection(postgres.jdbcUrl, postgres.username, postgres.password)

  // ---- K1: blokada prva ----

  /**
   * K1 („Konkurentnost”, §7.1): status naloga se proverava POD BRAVOM reda, posle uspešne
   * provere lozinke. Prijava sa ispravnom lozinkom startuje dok blokada drži bravu i mora da
   * je sačeka. Kad blokada potvrdi, prijava dobija 403 account_disabled i sesija ne nastaje.
   * Ako implementacija pročita status pre uzimanja brave, videće 'active', napraviti sesiju
   * i vratiti 200 — test tada pada na očekivanom 403.
   */
  @Test
  fun `K1 kad blokada prva dobije bravu, prijava sa ispravnom lozinkom daje 403 i ne upisuje sesiju`() {
    val (email, nalogId) = registrovaniNalog("k1")

    DrzalacBrave(nalogId, veza()).use { drzalac ->
      val izvrsilac = Executors.newSingleThreadExecutor()
      try {
        val prijava: java.util.concurrent.Future<T06Pomocno.Odgovor> =
          izvrsilac.submit(java.util.concurrent.Callable { login(port, email, lozika) })

        // da prijava stigne do koraka koji uzima bravu naloga (ako je uopšte uzima)
        Thread.sleep(500)
        drzalac.zakljuciIOpozovi()
        drzalac.potvrdi()

        val odgovor = prijava.get(20, TimeUnit.SECONDS)
        assertThat(odgovor.status)
          .describedAs("blokada prva potvrđena → 403 account_disabled; telo=%s", odgovor.telo)
          .isEqualTo(403)
        assertThat(odgovor.kod).isEqualTo("account_disabled")
        assertThat(jdbc.queryForObject(
          "select count(*) from auth.session where account_id = ? and created_at > now() - interval '30 seconds'",
          Int::class.java, nalogId,
        )).describedAs("sesija ne nastaje (§7.1 Konkurentnost)").isEqualTo(0)
      } finally {
        izvrsilac.shutdownNow()
      }
    }
  }

  // ---- K2: prijava prva ----

  /**
   * K2 (§7.1): „Ako prijava prva potvrdi novu sesiju, blokada opoziva i nju.” Opoziv se radi
   * pozivom Auth.revokeSessions (API iz §8.1). Posledica se meri verify_access-om nad tokenom
   * te sveže nastale sesije — ne samo nad sesijama viđenim pre uzimanja brave.
   */
  @Test
  fun `K2 ako prijava prva potvrdi sesiju, blokada naloga opoziva i nju`() {
    val (email, nalogId) = registrovaniNalog("k2")
    val prijava = login(port, email, lozika)
    assertThat(prijava.status).describedAs("fixture: uspešna prijava; telo=%s", prijava.telo).isEqualTo(200)
    val token = prijava.json.path("access_token").asString()
    val sesijaPre = jdbc.queryForObject(
      "select count(*) from auth.session where account_id = ?", Int::class.java, nalogId,
    )
    assertThat(sesijaPre).describedAs("prijava upisuje sesiju").isEqualTo(1)

    auth.revokeSessions(nalogId)

    assertThatThrownBy { auth.verifyAccess(token) }
      .describedAs("nova sesija mora pasti sa blokadom — ne samo one viđene pre brave")
      .isInstanceOf(TokenRevoked::class.java)
  }
}
