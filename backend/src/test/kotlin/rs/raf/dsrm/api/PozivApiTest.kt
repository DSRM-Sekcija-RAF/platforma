package rs.raf.dsrm.api

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import rs.raf.dsrm.TestcontainersConfiguration
import rs.raf.dsrm.auth.Auth
import rs.raf.dsrm.auth.T06Pomocno.SVOJSTVO_KID
import rs.raf.dsrm.auth.T06Pomocno.SVOJSTVO_TAJNA
import rs.raf.dsrm.guild.MemberJoined
import rs.raf.primeri.guild.PrijemClanstva
import java.sql.Timestamp
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * Pozivi i ulazak (T09 #26, grupa P: traži `guild.invite` iz V12). Brojevi testova prate
 * spisak dogovoren uz #26; izvori su §7.2, §8.2, §9 i dopune ugovora iz odeljka T09 u `backend/README.md`.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = [SVOJSTVO_KID, SVOJSTVO_TAJNA])
@Import(TestcontainersConfiguration::class, PrijemClanstva::class)
class PozivApiTest @Autowired constructor(
  @Value("\${local.server.port}") port: Int,
  private val jdbc: JdbcTemplate,
  auth: Auth,
  prijem: PrijemClanstva,
) {
  private val k = T09Klijent(port, jdbc, auth, prijem)

  @Test
  fun t1AdministratorIzdajePozivSaRokomIAutoromIzSesije() {
    val vlasnik = k.prijava()
    val admin = k.prijava()
    val iva = k.prijava()
    val g = k.zajednica(vlasnik)
    k.clan(g, admin.user, "Administrator")
    val rok = Instant.now().plus(Duration.ofDays(7)).truncatedTo(ChronoUnit.SECONDS)

    val o = k.zahtev("POST", "/guilds/$g/invites", admin.header, k.json("expires_at" to rok, "created_by" to iva.user))

    assertThat(o.status).isEqualTo(201)
    assertThat(o.glava("content-type").single()).startsWith("application/json")
    assertThat(o.json.propertyNames()).containsExactlyInAnyOrder("code", "expires_at")
    val code = o.json.path("code").asString()
    assertThat(code).hasSizeGreaterThanOrEqualTo(8)
    val vracenRok = OffsetDateTime.parse(o.json.path("expires_at").asString())
    assertThat(vracenRok.offset).isEqualTo(ZoneOffset.UTC)
    assertThat(vracenRok.toInstant()).isEqualTo(rok)
    val red = jdbc.queryForList("select * from guild.invite where guild_id = ?", g).single()
    assertThat(red).containsEntry("code", code).containsEntry("created_by", admin.user)
    assertThat((red["expires_at"] as Timestamp).toInstant()).isEqualTo(rok)
    assertThat(red["revoked_at"]).isNull()
  }

  @Test
  fun t2OpozivDvaputPaUlazakOpozvanimKodom() {
    val vlasnik = k.prijava()
    val admin = k.prijava()
    val iva = k.prijava()
    val g = k.zajednica(vlasnik)
    k.clan(g, admin.user, "Administrator")
    val code = k.poziv(vlasnik.header, g)

    val prvi = k.zahtev("DELETE", "/invites/$code", admin.header)
    assertThat(prvi.status).isEqualTo(204)
    assertThat(prvi.telo).isEmpty()
    val opozvan = opozvan(code)
    assertThat(opozvan).isNotNull()

    val drugi = k.zahtev("DELETE", "/invites/$code", admin.header)
    assertThat(drugi.status).isEqualTo(204)
    assertThat(opozvan(code)).isEqualTo(opozvan)

    val pre = k.stanje(saPozivima = true)
    k.problem(k.zahtev("POST", "/invites/$code/join", iva.header), 410, "invite_invalid")
    assertThat(k.stanje(saPozivima = true)).isEqualTo(pre)
    assertThat(k.status(g, iva.user)).isNull()
  }

  @Test
  fun t3PrviIPonovljenUlazakIDrugiKorisnikIstimKodom() {
    val vlasnik = k.prijava()
    val iva = k.prijava()
    val marko = k.prijava()
    val g = k.zajednica(vlasnik)
    val izdat = k.zahtev("POST", "/guilds/$g/invites", vlasnik.header, "{}")
    assertThat(izdat.status).isEqualTo(201)
    assertThat(izdat.json.propertyNames()).containsExactlyInAnyOrder("code", "expires_at")
    assertThat(izdat.json.path("expires_at").isNull).isTrue()
    val code = izdat.json.path("code").asString()

    k.uspeh(k.zahtev("POST", "/invites/$code/join", iva.header), 201, "guild_id" to g, "role" to "Član")
    assertThat(k.status(g, iva.user)).isEqualTo("active")
    assertThat(k.uloge(g, iva.user)).containsExactly("Član")
    assertThat(k.dogadjaji(g)).containsExactly(MemberJoined(g, iva.user))

    val pre = k.stanje(saPozivima = true)
    k.uspeh(k.zahtev("POST", "/invites/$code/join", iva.header), 200, "guild_id" to g, "role" to "Član")
    assertThat(k.stanje(saPozivima = true)).isEqualTo(pre)

    k.uspeh(k.zahtev("POST", "/invites/$code/join", marko.header), 201, "guild_id" to g, "role" to "Član")
    assertThat(k.uloge(g, marko.user)).containsExactly("Član")
    assertThat(k.dogadjaji(g)).containsExactly(MemberJoined(g, iva.user), MemberJoined(g, marko.user))
    assertThat(opozvan(code)).isNull()
  }

  @Test
  fun t4AktivanAdministratorPonovoUlaziBezPromene() {
    val vlasnik = k.prijava()
    val admin = k.prijava()
    val g = k.zajednica(vlasnik)
    k.clan(g, admin.user, "Administrator")
    val code = k.poziv(vlasnik.header, g)

    val pre = k.stanje(saPozivima = true)
    k.uspeh(k.zahtev("POST", "/invites/$code/join", admin.header), 200, "guild_id" to g, "role" to "Administrator")
    assertThat(k.stanje(saPozivima = true)).isEqualTo(pre)
  }

  @Test
  fun t5PovratakIzLeftDajeUloguClan() {
    val vlasnik = k.prijava()
    val bivsi = k.prijava()
    val g = k.zajednica(vlasnik)
    val ranije = OffsetDateTime.parse("2026-01-01T00:00:00Z")
    // Bivši Administrator: izlazak je obrisao njegovu ulogu (§7.2).
    k.clan(g, bivsi.user, uloga = null, status = "left", joinedAt = ranije)
    val code = k.poziv(vlasnik.header, g)

    k.uspeh(k.zahtev("POST", "/invites/$code/join", bivsi.header), 201, "guild_id" to g, "role" to "Član")
    assertThat(k.status(g, bivsi.user)).isEqualTo("active")
    assertThat(k.uloge(g, bivsi.user)).containsExactly("Član")
    val joinedAt = jdbc.queryForObject(
      "select joined_at from guild.member where guild_id = ? and user_id = ?", OffsetDateTime::class.java, g, bivsi.user,
    )
    assertThat(joinedAt).isAfter(ranije)
    assertThat(k.dogadjaji(g)).containsExactly(MemberJoined(g, bivsi.user))
  }

  @Test
  fun t15IzdavanjeIOpozivTrazeDozvoluUZajedniciPoziva() {
    val vlasnik = k.prijava()
    val clan = k.prijava()
    val adminDruge = k.prijava()
    val g = k.zajednica(vlasnik)
    k.clan(g, clan.user, "Član")
    val druga = k.zajednica(k.prijava())
    k.clan(druga, adminDruge.user, "Administrator")
    val code = k.poziv(vlasnik.header, g)

    val pre = k.stanje(saPozivima = true)
    k.problem(k.zahtev("POST", "/guilds/$g/invites", clan.header, "{}"), 403, "forbidden")
    k.problem(k.zahtev("DELETE", "/invites/$code", clan.header), 403, "forbidden")
    k.problem(k.zahtev("DELETE", "/invites/$code", adminDruge.header), 403, "forbidden")
    assertThat(opozvan(code)).isNull()
    assertThat(k.stanje(saPozivima = true)).isEqualTo(pre)
  }

  @Test
  fun t16IstekaoPozivOdbijaINovogKorisnikaIAktivnogAdministratora() {
    val vlasnik = k.prijava()
    val admin = k.prijava()
    val nov = k.prijava()
    val g = k.zajednica(vlasnik)
    k.clan(g, admin.user, "Administrator")
    val code = k.poziv(vlasnik.header, g)
    jdbc.update("update guild.invite set expires_at = now() - interval '1 second' where code = ?", code)

    val pre = k.stanje(saPozivima = true)
    k.problem(k.zahtev("POST", "/invites/$code/join", nov.header), 410, "invite_invalid")
    // §9: 410 „i za već aktivnog člana”, pa poziv se proverava pre članstva.
    k.problem(k.zahtev("POST", "/invites/$code/join", admin.header), 410, "invite_invalid")
    assertThat(k.stanje(saPozivima = true)).isEqualTo(pre)
  }

  @Test
  fun t22RutePozivaTrazePrijavu() {
    val pre = k.stanje(saPozivima = true)
    val g = UUID.randomUUID()
    for ((metod, putanja, telo) in listOf(
      Triple("POST", "/guilds/$g/invites", "{}"),
      Triple("DELETE", "/invites/abcdefgh12", null),
      Triple("POST", "/invites/abcdefgh12/join", null),
    )) {
      k.problem(k.zahtev(metod, putanja, header = null, telo = telo), 401, "unauthenticated")
    }
    assertThat(k.stanje(saPozivima = true)).isEqualTo(pre)
  }

  private fun opozvan(code: String): Timestamp? =
    jdbc.queryForObject("select revoked_at from guild.invite where code = ?", Timestamp::class.java, code)
}
