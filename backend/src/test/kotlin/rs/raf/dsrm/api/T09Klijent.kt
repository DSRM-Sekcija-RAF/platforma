package rs.raf.dsrm.api

import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.springframework.jdbc.core.JdbcTemplate
import rs.raf.dsrm.RegistarDogadjaja
import rs.raf.dsrm.auth.Auth
import rs.raf.dsrm.auth.T06Pomocno
import rs.raf.dsrm.auth.T06Pomocno.Odgovor
import rs.raf.primeri.guild.PrijemClanstva
import tools.jackson.databind.JsonNode
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.OffsetDateTime
import java.util.UUID

/** Zajedničke pomoći HTTP testova T09 (#26), po uzoru na `GuildApiTest` iz T08. */
class T09Klijent(
  private val port: Int,
  private val jdbc: JdbcTemplate,
  private val auth: Auth,
  private val prijem: PrijemClanstva,
) {
  data class Sesija(val user: UUID, val sid: UUID, val header: String)

  fun prijava(ime: String = "Ana"): Sesija {
    val email = "${UUID.randomUUID()}@t09.test"
    val lozinka = UUID.randomUUID().toString()
    assertThat(T06Pomocno.register(port, email, lozinka, ime).status).isEqualTo(201)
    val token = T06Pomocno.login(port, email, lozinka).json.path("access_token").asString()
    val identitet = auth.verifyAccess(token)
    return Sesija(identitet.accountId, identitet.sid, "Bearer $token")
  }

  /** [putanja] je posle prefiksa `/api/v1`. */
  fun zahtev(metod: String, putanja: String, header: String?, telo: String? = null): Odgovor {
    val builder = HttpRequest.newBuilder(URI.create("http://localhost:$port/api/v1$putanja"))
      .timeout(Duration.ofSeconds(30))
    if (header != null) builder.header("Authorization", header)
    val sadrzaj = if (telo == null) {
      HttpRequest.BodyPublishers.noBody()
    } else {
      builder.header("Content-Type", "application/json")
      HttpRequest.BodyPublishers.ofString(telo)
    }
    val odgovor = klijent.send(builder.method(metod, sadrzaj).build(), HttpResponse.BodyHandlers.ofString())
    return Odgovor(odgovor.statusCode(), odgovor.body(), odgovor.headers().map())
  }

  /** Format greške iz §9.1, kao u T08. */
  fun problem(o: Odgovor, status: Int, kod: String) {
    assertThat(o.status).isEqualTo(status)
    assertThat(o.glava("content-type").single()).startsWith("application/problem+json")
    assertThat(o.glava("X-Request-Id").single()).isNotBlank()
    assertThat(o.kod).isEqualTo(kod)
    assertThat(o.json.path("status").asInt()).isEqualTo(status)
    assertThat(o.json.propertyNames()).containsExactlyInAnyOrder("status", "code", "title", "detail")
    assertThat(o.telo).doesNotContain("select ", "Bearer ", "jdbc:", "guild_id", "user_id")
  }

  /** Uspešan JSON odgovor sa tačno ovim telom. */
  fun uspeh(o: Odgovor, status: Int, vararg polja: Pair<String, Any?>) {
    assertThat(o.status).isEqualTo(status)
    assertThat(o.glava("content-type").single()).startsWith("application/json")
    assertThat(o.json).isEqualTo(telo(*polja))
  }

  fun telo(vararg polja: Pair<String, Any?>): JsonNode =
    T06Pomocno.JSON.readTree(json(*polja))

  fun json(vararg polja: Pair<String, Any?>): String =
    T06Pomocno.JSON.writeValueAsString(polja.associate { (k, v) -> k to v?.toString() })

  /** Zajednica napravljena rutom iz T08; [vlasnik] je u njoj Vlasnik. */
  fun zajednica(vlasnik: Sesija): UUID {
    val o = zahtev("POST", "/guilds", vlasnik.header, """{"name":"Sekcija"}""")
    assertThat(o.status).isEqualTo(201)
    return UUID.fromString(o.json.path("guild_id").asString())
  }

  /** Članstvo upisano direktno u bazu. Član u `left` nema ulogu (§7.2), pa je tada [uloga] `null`. */
  fun clan(guildId: UUID, userId: UUID, uloga: String?, status: String = "active", joinedAt: OffsetDateTime? = null) {
    jdbc.update(
      "insert into guild.member (guild_id, user_id, status, joined_at) values (?, ?, ?, coalesce(?, now()))",
      guildId, userId, status, joinedAt,
    )
    if (uloga != null) {
      val upisano = jdbc.update(
        """insert into guild.member_role (guild_id, user_id, role_id)
           select guild_id, ?, id from guild.role where guild_id = ? and name = ?""",
        userId, guildId, uloga,
      )
      check(upisano == 1) { "nema uloge $uloga" }
    }
  }

  fun uloge(guildId: UUID, userId: UUID): List<String?> =
    jdbc.queryForList(
      """select r.name from guild.member_role mr join guild.role r on r.guild_id = mr.guild_id and r.id = mr.role_id
         where mr.guild_id = ? and mr.user_id = ? order by r.name""",
      String::class.java, guildId, userId,
    )

  fun status(guildId: UUID, userId: UUID): String? =
    jdbc.queryForList(
      "select status from guild.member where guild_id = ? and user_id = ?", String::class.java, guildId, userId,
    ).singleOrNull()

  /** Poziv bez roka, izdat rutom. */
  fun poziv(header: String, guildId: UUID): String {
    val o = zahtev("POST", "/guilds/$guildId/invites", header, "{}")
    assertThat(o.status).isEqualTo(201)
    return o.json.path("code").asString()
  }

  /** Događaji jedne zajednice, pošto su svi slušaoci završili. */
  fun dogadjaji(guildId: UUID): List<Any> {
    RegistarDogadjaja.sacekajDaNestanu(jdbc)
    return prijem.zajednice(guildId)
  }

  /** Snimak tabela šeme `guild` i svih primljenih događaja. Tabela poziva postoji tek uz V12 (grupa P). */
  fun stanje(saPozivima: Boolean = false): List<Any> {
    RegistarDogadjaja.sacekajDaNestanu(jdbc)
    val tabele = listOf("guild", "role", "member", "member_role", "channel") + if (saPozivima) listOf("invite") else emptyList()
    return tabele.map { jdbc.queryForList("select * from guild.$it").toSet() } +
      listOf(prijem.usli.toList(), prijem.izasli.toList(), prijem.promenjeni.toList())
  }

  /** Jedina veza blokirana baš vezom [pid] u našoj test bazi (kao u T08). */
  fun cekaNa(pid: Int): Int {
    fun blokirani() = jdbc.queryForList(
      """select distinct pid from pg_locks
         where not granted and ? = any(pg_blocking_pids(pid))""",
      Int::class.java, pid,
    )
    return await().pollInSameThread().atMost(Duration.ofSeconds(10))
      .until({ blokirani() }, { it.size == 1 }).single()!!
  }

  fun mojaVeza(): Int = jdbc.queryForObject("select pg_backend_pid()", Int::class.java)!!

  private companion object {
    val klijent: HttpClient = HttpClient.newHttpClient()
  }
}
