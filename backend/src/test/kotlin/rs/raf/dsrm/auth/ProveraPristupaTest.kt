package rs.raf.dsrm.auth

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.event.EventListener
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import rs.raf.dsrm.TestcontainersConfiguration
import rs.raf.dsrm.auth.T06Pomocno.KID
import rs.raf.dsrm.auth.T06Pomocno.SVOJSTVO_KID
import rs.raf.dsrm.auth.T06Pomocno.SVOJSTVO_TAJNA
import rs.raf.dsrm.auth.T06Pomocno.TAJNA
import rs.raf.dsrm.auth.T06Pomocno.napraviJwt
import java.security.SecureRandom
import java.sql.DriverManager
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.UUID
import javax.sql.DataSource

/**
 * Issue #22 / T-grupa: javni API Auth modula iz §8.1 nad stvarnim PostgreSQL-om (Testcontainers,
 * Flyway migracije V2/V3) — tiket traži verify_access, check_session i lock_session_for_write sa
 * PostgreSQL testom nad aktivnom i već opozvanom sesijom.
 *
 * Sesije i nalozi upisuju se DIREKTNIM SQL-om: ovde se ispituje ČITAČ sesije, a mehanizam kojim
 * sesija nastaje ili se opoziva je konstanta testa. Tokeni se grade testnom tajnom iz svojstava
 * `dsrm.auth.jwt.*` (i namerno pokvareni tamo gde test očekuje odbijanje). Brojač upita
 * ([BrojacUpita]) daje deterministički dokaz redosleda „potpis pre baze” bez merenja vremena.
 */
@SpringBootTest(properties = [SVOJSTVO_KID, SVOJSTVO_TAJNA])
@Import(TestcontainersConfiguration::class, SaBrojacUpita::class, ProveraPristupaTest.Zaprezilac::class)
class ProveraPristupaTest(
  @Autowired private val auth: Auth,
  @Autowired private val jdbc: JdbcTemplate,
  @Autowired private val brojac: BrojacUpita,
  @Autowired private val transakcija: TransactionTemplate,
  @Autowired private val postgres: org.testcontainers.postgresql.PostgreSQLContainer,
  @Autowired private val zaprezi: ZaprezilacDogadjaja,
) {

  /** Snima imena svih objavljenih aplikacionih događaja; koristi ga T8 za proveru `session.revoked` iz kataloga §5.7. */
  @TestConfiguration(proxyBeanMethods = false)
  class Zaprezilac {
    @Bean
    fun zaprezilacDogadjaja() = ZaprezilacDogadjaja()
  }

  class ZaprezilacDogadjaja {
    val imena: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())

    @EventListener
    fun hvati(dogadjaj: Any) {
      if (dogadjaj !is ApplicationReadyEvent) imena.add(dogadjaj.javaClass.simpleName)
    }
  }

  private fun tajniBajtovi(): ByteArray = ByteArray(32).also { SecureRandom().nextBytes(it) }

  private fun nalog(status: String = "active"): UUID {
    val id = UUID.randomUUID()
    jdbc.update(
      "insert into auth.account (id, email, password_hash, status) values (?, ?, ?, ?)",
      id, "t-$id@t06.test", "\$argon2id\$v=19\$m=1,t=1,p=1\$x\$y", status,
    )
    return id
  }

  private fun sesija(
    accountId: UUID,
    expiresZa: Long = 604_800,
    revoked: OffsetDateTime? = null,
  ): Pair<UUID, ByteArray> {
    val sid = UUID.randomUUID()
    val heš = tajniBajtovi()
    jdbc.update(
      "insert into auth.session (id, account_id, refresh_token_hash, expires_at, revoked_at) values (?, ?, ?, ?, ?)",
      sid, accountId, heš, OffsetDateTime.now().plusSeconds(expiresZa), revoked,
    )
    return sid to heš
  }

  private fun token(sid: UUID, accountId: UUID, zaSekunde: Long = 600, zamenjenKljuc: Boolean = false, kid: String = KID) =
    napraviJwt(
      kid = kid,
      tajna = if (zamenjenKljuc) "potpuno-druga-tajna-32-bajta-WXYZ".toByteArray() else TAJNA,
      sub = accountId,
      sid = sid,
      exp = Date.from(java.time.Instant.now().plusSeconds(zaSekunde)),
      algZamenjen = zamenjenKljuc,
    )

  // ---- T1 ----

  /** T1: važeća sesija vraća {account_id, sid} pročitano iz kolona reda, a svaki poziv plaća tačno jedan PK upit (bez keša, odluka 27). */
  @Test
  fun `T1 verify_access na aktivnoj sesiji vraca par iz kolona i radi tacno jedan PK upit po pozivu`() {
    val n = nalog()
    val (sid, _) = sesija(n)
    val t = token(sid, n)

    brojac.reset()
    val prvi = auth.verifyAccess(t)
    assertThat(prvi.accountId).describedAs("account_id dolazi iz reda sesije, ne iz pejdlova").isEqualTo(n)
    assertThat(prvi.sid).isEqualTo(sid)
    assertThat(brojac.broj("auth.session")).describedAs("prvi poziv: 1 upit na sesiju").isEqualTo(1)
    assertThat(brojac.sqlovi("auth.session").first()).describedAs("PK provera (§7.1 korak 2)").contains("auth.session")

    brojac.reset()
    auth.verifyAccess(t)
    assertThat(brojac.broj("auth.session"))
      .describedAs("drugi poziv istog tokena TAKOĐE 1 upit — keš (odbijena alternativa odluke 27) bi ovde dao 0")
      .isEqualTo(1)
  }

  // ---- T2 ----

  /** T2: nečitljiv token, pogrešan potpis i nepoznat kid — sva tri daju TokenInvalid i ni jedan ne dira bazu (§7.1 korak 1: potpis pre upita sesije; dokaz: brojač upita). */
  @Test
  fun `T2 neispravan token odbija se pre upita sesije i tri ulaza daju istu gresku`() {
    val n = nalog()
    val (sid, _) = sesija(n)
    val ulazi = listOf(
      "ovo-uopste-nije-jwt",
      token(sid, n, zamenjenKljuc = true),
      token(sid, n, kid = "nepoznat-kid"),
    )
    for ((i, t) in ulazi.withIndex()) {
      brojac.reset()
      assertThatThrownBy { auth.verifyAccess(t) }
        .describedAs("ulaz #${i + 1} '$t'").isInstanceOf(TokenInvalid::class.java)
      assertThat(brojac.broj("auth.session"))
        .describedAs("ulaz #${i + 1}: 'token_invalid pre upita sesije' (§7.1 korak 1; brojač upita)")
        .isEqualTo(0)
    }
  }

  // ---- T3 ----

  /** T3: ispravno potpisan ali prošao `exp` daje TokenExpired — različito od T2 jer klijent sme da obnavlja samo na tu grešku. */
  @Test
  fun `T3 istekao a potpisan token daje TokenExpired, ne TokenInvalid ni TokenRevoked`() {
    val n = nalog()
    // sesija je namerno aktivna: TokenRevoked grana ne sme da se promeša sa TokenExpired
    val (sid, _) = sesija(n)
    val star = token(sid, n, zaSekunde = -60)

    assertThatThrownBy { auth.verifyAccess(star) }
      .describedAs("exp prošao, potpis važi, sesija živa — mora baš TokenExpired (§8.1)")
      .isInstanceOf(TokenExpired::class.java)
  }

  // ---- T4 ----

  /** T4: opozvana sesija (tiket: „već opozvana”) odbija se odmah po upisu `revoked_at`, iako token i dalje važi; red sesije ostaje u bazi (§6.3). */
  @Test
  fun `T4 opozvana sesija odbija se odmah, token je i dalje kriptografski ispravan`() {
    val n = nalog()
    val (sid, _) = sesija(n)
    val t = token(sid, n)

    assertThat(auth.verifyAccess(t)).describedAs("kontrola: pre opozivanja važi").isEqualTo(AccessContext(n, sid))

    jdbc.update("update auth.session set revoked_at = now() where id = ?", sid)

    assertThatThrownBy { auth.verifyAccess(t) }
      .describedAs("prvi poziv POSLE commit-a opoziva: bez spavanja, bez čekanja na session.revoked (odluka 42)")
      .isInstanceOf(TokenRevoked::class.java)
    assertThat(jdbc.queryForObject("select count(*) from auth.session where id = ?", Int::class.java, sid))
      .describedAs("red se ne briše — vidi se šta se desilo (§6.3)").isEqualTo(1)
  }

  // ---- T5 ----

  /** T5: SESIJA je istekla u bazi (expires_at u prošlosti), a token još važi → TokenRevoked, ne TokenExpired — dva odvojena časa (§7.1 korak 2, §9.3). */
  @Test
  fun `T5 istekla sesija u bazi uz svež token daje TokenRevoked`() {
    val n = nalog()
    val (sid, _) = sesija(n, expiresZa = -60) // revoked_at ostaje NULL
    val t = token(sid, n) // exp je +600s: korak 1 propušta token, odluku nosi red sesije

    assertThatThrownBy { auth.verifyAccess(t) }
      .describedAs("TokenExpired bi značio 'obnavljaj' — a sesija je mrtva; §9.3 spaja oba uslova u token_revoked")
      .isInstanceOf(TokenRevoked::class.java)
  }

  // ---- T6, T7 ----

  /** T6: check_session (§8.1 „bez zaključavanja”) ne drži bravu nad redom — konkurentni UPDATE ne čeka. */
  @Test
  fun `T6 check_session ne zakljucava red sesije`() {
    val n = nalog()
    val (sid, _) = sesija(n)

    transakcija.executeWithoutResult { status ->
      assertThatCode { auth.checkSession(n, sid) }.describedAs("aktivna sesija prolazi").doesNotThrowAnyException()
      // spoljna veza menja isti red dok je naša transakcija još otvorena: kad bi check_session
      // držao FOR UPDATE, ovaj UPDATE bi čekao bravu (tako to radi lock_session_for_write, T7)
      DriverManager.getConnection(postgres.jdbcUrl, postgres.username, postgres.password).use { conn ->
        conn.autoCommit = false
        conn.createStatement().use { st ->
          st.execute("set local lock_timeout = '1500ms'")
          val menjano = st.executeUpdate("update auth.session set expires_at = now() + interval '1 day' where id = '$sid'")
          assertThat(menjano).describedAs("UPDATE ne čeka: check_session ne drži FOR UPDATE (§8.1)").isEqualTo(1)
        }
        conn.rollback()
      }
      status.setRollbackOnly()
    }
  }

  /** T7: lock_session_for_write (§7.1, odluka 44) drži FOR UPDATE bravu do kraja transakcije pozivaoca. */
  @Test
  fun `T7 lock_session_for_write zakljucava red sesije do kraja transakcije`() {
    val n = nalog()
    val (sid, _) = sesija(n)

    var bravaDrzi = false
    transakcija.executeWithoutResult { status ->
      assertThatCode { auth.lockSessionForWrite(n, sid) }.doesNotThrowAnyException()
      DriverManager.getConnection(postgres.jdbcUrl, postgres.username, postgres.password).use { conn ->
        conn.autoCommit = false
        conn.createStatement().use { st ->
          st.execute("set local lock_timeout = '1000ms'")
          bravaDrzi = runCatching {
            st.executeUpdate("update auth.session set expires_at = now() + interval '1 day' where id = '$sid'")
          }.isFailure // PSQLException (canceling statement due to lock timeout) dok je brava držana
        }
        conn.rollback()
      }
      status.setRollbackOnly()
    }
    assertThat(bravaDrzi).describedAs("konkurentni upis mora da ČEKA lock_session_for_write (odluka 44)").isTrue()

    // posle vanjske transakcije brava je puštena — upis sada prolazi
    DriverManager.getConnection(postgres.jdbcUrl, postgres.username, postgres.password).use { conn ->
      conn.createStatement().use { st ->
        st.execute("set lock_timeout = '1500'")
        assertThat(st.executeUpdate("update auth.session set expires_at = now() + interval '1 day' where id = '$sid'"))
          .describedAs("brava traje samo koliko transakcija pozivaoca").isEqualTo(1)
      }
    }
  }

  // ---- T8 ----

  /** T8: revoke_sessions opoziva SVE sesije navedenog naloga, ništa tuđe, i objavljuje događaj session.revoked (§5.7, §7.1). */
  @Test
  fun `T8 revoke_sessions opoziva sve sesije naloga, ostale naloge miruje i objavljuje session revoked`() {
    val ana = nalog()
    val (ana1, _) = sesija(ana)
    val (ana2, _) = sesija(ana)
    val marko = nalog()
    val (marko1, _) = sesija(marko)

    val preAna1 = token(ana1, ana)
    val preAna2 = token(ana2, ana)
    val preMarko = token(marko1, marko)
    zaprezi.imena.clear()

    auth.revokeSessions(ana)

    assertThatThrownBy { auth.verifyAccess(preAna1) }.describedAs("ana-1").isInstanceOf(TokenRevoked::class.java)
    assertThatThrownBy { auth.verifyAccess(preAna2) }.describedAs("ana-2").isInstanceOf(TokenRevoked::class.java)
    assertThatCode { auth.verifyAccess(preMarko) }
      .describedAs("§7.1: opoziv pogađa samo navedeni nalog — markove sesije ostaju važeće")
      .doesNotThrowAnyException()
    assertThat(jdbc.queryForObject(
      "select revoked_at is not null from auth.session where id = ?", Boolean::class.java, ana1,
    )).isTrue()

    assertThat(zaprezi.imena)
      .describedAs("§5.7: Real-time modul zatvara WS konekcije na događaj session.revoked — opoziv ga mora objaviti")
      .contains("SessionRevoked")
  }
}
