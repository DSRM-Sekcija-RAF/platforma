package rs.raf.dsrm.file

import org.springframework.jdbc.core.JdbcTemplate
import rs.raf.dsrm.auth.T06Pomocno
import rs.raf.dsrm.auth.T06Pomocno.JSON
import rs.raf.dsrm.auth.T06Pomocno.Odgovor
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.UUID

/**
 * Zajedničke pomoći testova za T17 (issue: folderi zajednice). HTTP pozivi idu pravim klijentom
 * na RANDOM_PORT; korisnici se registruju i prijavljuju preko Auth ruta iz T06.
 *
 * Guild tabele se prave programski jer migracija za guild šemu (T08) još ne postoji na ovoj grani;
 * `CREATE TABLE IF NOT EXISTS` je bezopasna kad T08 stigne.
 */
object T17Pomocno {

  private val klijent = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()

  // ---- HTTP pomoći ----

  fun get(port: Int, putanja: String, token: String): Odgovor {
    val zahtev = HttpRequest.newBuilder(URI.create("http://localhost:$port$putanja"))
      .timeout(Duration.ofSeconds(30))
      .header("Authorization", "Bearer $token")
      .GET()
      .build()
    val odgovor = klijent.send(zahtev, HttpResponse.BodyHandlers.ofString())
    return Odgovor(odgovor.statusCode(), odgovor.body(), odgovor.headers().map())
  }

  fun post(port: Int, putanja: String, telo: Map<String, Any?>, token: String): Odgovor {
    val zahtev = HttpRequest.newBuilder(URI.create("http://localhost:$port$putanja"))
      .timeout(Duration.ofSeconds(30))
      .header("Content-Type", "application/json")
      .header("Authorization", "Bearer $token")
      .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(telo)))
      .build()
    val odgovor = klijent.send(zahtev, HttpResponse.BodyHandlers.ofString())
    return Odgovor(odgovor.statusCode(), odgovor.body(), odgovor.headers().map())
  }

  fun patch(port: Int, putanja: String, telo: Map<String, Any?>, token: String): Odgovor {
    val zahtev = HttpRequest.newBuilder(URI.create("http://localhost:$port$putanja"))
      .timeout(Duration.ofSeconds(30))
      .header("Content-Type", "application/json")
      .header("Authorization", "Bearer $token")
      .method("PATCH", HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(telo)))
      .build()
    val odgovor = klijent.send(zahtev, HttpResponse.BodyHandlers.ofString())
    return Odgovor(odgovor.statusCode(), odgovor.body(), odgovor.headers().map())
  }

  fun delete(port: Int, putanja: String, token: String): Odgovor {
    val zahtev = HttpRequest.newBuilder(URI.create("http://localhost:$port$putanja"))
      .timeout(Duration.ofSeconds(30))
      .header("Authorization", "Bearer $token")
      .DELETE()
      .build()
    val odgovor = klijent.send(zahtev, HttpResponse.BodyHandlers.ofString())
    return Odgovor(odgovor.statusCode(), odgovor.body(), odgovor.headers().map())
  }

  // ---- Registracija i prijava ----

  /** Registruje korisnika, prijavi ga i vrati (account_id, access_token). */
  fun registrujIUloguj(port: Int, jdbc: JdbcTemplate, oznaka: String): Korisnik {
    val email = "t17-$oznaka-${System.nanoTime()}@test.test"
    val lozinka = "TestLozinka123456"
    val reg = T06Pomocno.register(port, email, lozinka, "T17 $oznaka")
    check(reg.status == 201) { "fixture registracija za $oznaka: ${reg.telo}" }

    val login = T06Pomocno.login(port, email, lozinka)
    check(login.status == 200) { "fixture prijava za $oznaka: ${login.telo}" }

    val token = login.json.path("access_token").asString()
    val id = jdbc.queryForObject(
      "select id from auth.account where lower(email) = ?", UUID::class.java, email.lowercase(),
    )!!
    return Korisnik(id, token)
  }

  data class Korisnik(val id: UUID, val token: String)

  // ---- Guild infrastruktura ----

  /**
   * Pravi guild tabele ako ih Flyway migracija (T08) još nije napravila. `IF NOT EXISTS` čini poziv
   * bezopasnim i kad T08 stigne. Poziva se jednom iz `@BeforeAll` test klase.
   */
  fun napraviGuildTabeleAkoTreba(jdbc: JdbcTemplate) {
    jdbc.execute(
      """
      CREATE TABLE IF NOT EXISTS guild.guild (
        id uuid PRIMARY KEY,
        name text NOT NULL,
        owner_id uuid NOT NULL
      )
      """,
    )
    jdbc.execute(
      """
      CREATE TABLE IF NOT EXISTS guild.role (
        id uuid PRIMARY KEY,
        guild_id uuid NOT NULL REFERENCES guild.guild(id),
        name text NOT NULL,
        permissions bigint NOT NULL,
        is_default boolean NOT NULL DEFAULT false,
        UNIQUE (guild_id, name),
        UNIQUE (guild_id, id)
      )
      """,
    )
    jdbc.execute(
      """
      CREATE TABLE IF NOT EXISTS guild.member (
        guild_id uuid NOT NULL REFERENCES guild.guild(id),
        user_id uuid NOT NULL,
        status text NOT NULL DEFAULT 'active',
        joined_at timestamptz NOT NULL DEFAULT now(),
        PRIMARY KEY (guild_id, user_id)
      )
      """,
    )
    jdbc.execute(
      """
      CREATE INDEX IF NOT EXISTS member_user_id_idx ON guild.member (user_id)
      """,
    )
    jdbc.execute(
      """
      CREATE TABLE IF NOT EXISTS guild.member_role (
        guild_id uuid NOT NULL,
        user_id uuid NOT NULL,
        role_id uuid NOT NULL,
        PRIMARY KEY (guild_id, user_id, role_id),
        FOREIGN KEY (guild_id, user_id) REFERENCES guild.member(guild_id, user_id),
        FOREIGN KEY (guild_id, role_id) REFERENCES guild.role(guild_id, id)
      )
      """,
    )
  }

  /**
   * Pravi zajednicu sa tri uloge (Vlasnik, Administrator, Član) i upisuje vlasnika kao aktivnog člana.
   * Dozvole prate MVP_arhitektura §7.2: Vlasnik i Administrator imaju sve, Član ima read+write+files.read+files.write.
   */
  fun napraviZajednicu(jdbc: JdbcTemplate, vlasnikId: UUID, naziv: String = "Test zajednica"): Zajednica {
    val guildId = UUID.randomUUID()
    val vlasnikRoleId = UUID.randomUUID()
    val adminRoleId = UUID.randomUUID()
    val clanRoleId = UUID.randomUUID()

    val sveDozvole = (0..9).fold(0L) { bits, i -> bits or (1L shl i) }
    // Član: READ(0), WRITE(1), FILES_READ(7), FILES_WRITE(8)
    val clanDozvole = (1L shl 0) or (1L shl 1) or (1L shl 7) or (1L shl 8)

    jdbc.update("INSERT INTO guild.guild (id, name, owner_id) VALUES (?, ?, ?)", guildId, naziv, vlasnikId)
    jdbc.update(
      "INSERT INTO guild.role (id, guild_id, name, permissions, is_default) VALUES (?, ?, 'Vlasnik', ?, false)",
      vlasnikRoleId, guildId, sveDozvole,
    )
    jdbc.update(
      "INSERT INTO guild.role (id, guild_id, name, permissions, is_default) VALUES (?, ?, 'Administrator', ?, false)",
      adminRoleId, guildId, sveDozvole,
    )
    jdbc.update(
      "INSERT INTO guild.role (id, guild_id, name, permissions, is_default) VALUES (?, ?, 'Član', ?, true)",
      clanRoleId, guildId, clanDozvole,
    )

    dodajClana(jdbc, guildId, vlasnikId, vlasnikRoleId)
    return Zajednica(guildId, vlasnikRoleId, adminRoleId, clanRoleId)
  }

  fun dodajClana(jdbc: JdbcTemplate, guildId: UUID, userId: UUID, roleId: UUID) {
    jdbc.update(
      "INSERT INTO guild.member (guild_id, user_id, status, joined_at) VALUES (?, ?, 'active', now())",
      guildId, userId,
    )
    jdbc.update(
      "INSERT INTO guild.member_role (guild_id, user_id, role_id) VALUES (?, ?, ?)",
      guildId, userId, roleId,
    )
  }

  /** Menja status članstva na 'left' i briše member_role (obrazac napuštanja iz §7.2). */
  fun napustiZajednicu(jdbc: JdbcTemplate, guildId: UUID, userId: UUID) {
    jdbc.update("DELETE FROM guild.member_role WHERE guild_id = ? AND user_id = ?", guildId, userId)
    jdbc.update("UPDATE guild.member SET status = 'left' WHERE guild_id = ? AND user_id = ?", guildId, userId)
  }

  /**
   * Pravi ulogu koja ima samo zadatu dozvolu; za testove gde se proverava tačno jedna dozvola.
   * FILES_READ = bit 7, FILES_WRITE = bit 8, FILES_MANAGE = bit 9.
   */
  fun napraviUloguSaDozvoljom(jdbc: JdbcTemplate, guildId: UUID, naziv: String, vararg bitovi: Int): UUID {
    val roleId = UUID.randomUUID()
    val maska = bitovi.fold(0L) { bits, b -> bits or (1L shl b) }
    jdbc.update(
      "INSERT INTO guild.role (id, guild_id, name, permissions, is_default) VALUES (?, ?, ?, ?, false)",
      roleId, guildId, naziv, maska,
    )
    return roleId
  }

  data class Zajednica(val guildId: UUID, val vlasnikRoleId: UUID, val adminRoleId: UUID, val clanRoleId: UUID)

  // ---- API putanje ----

  fun koreni(guildId: UUID) = "/api/v1/guilds/$guildId/folders"
  fun sadrzaj(guildId: UUID, folderId: UUID) = "/api/v1/guilds/$guildId/folders/$folderId"
  fun folder(folderId: UUID) = "/api/v1/folders/$folderId"
}
