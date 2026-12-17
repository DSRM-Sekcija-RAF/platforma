package rs.raf.dsrm.api

import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import rs.raf.dsrm.RegistarDogadjaja
import rs.raf.dsrm.TestcontainersConfiguration
import rs.raf.dsrm.auth.Auth
import rs.raf.dsrm.auth.T06Pomocno
import rs.raf.dsrm.auth.T06Pomocno.Odgovor
import rs.raf.dsrm.auth.T06Pomocno.SVOJSTVO_KID
import rs.raf.dsrm.auth.T06Pomocno.SVOJSTVO_TAJNA
import rs.raf.primeri.guild.PotvrdaKanala
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.Date
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = [SVOJSTVO_KID, SVOJSTVO_TAJNA])
@Import(TestcontainersConfiguration::class, PotvrdaKanala::class)
class GuildApiTest @Autowired constructor(
  @Value("\${local.server.port}") private val port: Int,
  private val jdbc: JdbcTemplate,
  private val tx: TransactionTemplate,
  private val auth: Auth,
  private val potvrda: PotvrdaKanala,
) {
  private data class Sesija(val user: UUID, val sid: UUID, val header: String)

  private fun prijava(): Sesija {
    val email = "${UUID.randomUUID()}@t08.test"
    val lozinka = UUID.randomUUID().toString()
    assertThat(T06Pomocno.register(port, email, lozinka, "Ana").status).isEqualTo(201)
    val token = T06Pomocno.login(port, email, lozinka).json.path("access_token").asString()
    val identitet = auth.verifyAccess(token)
    return Sesija(identitet.accountId, identitet.sid, "Bearer $token")
  }

  private fun zahtev(header: String?, telo: String? = null, upit: String = "", server: Int = port): Odgovor {
    val builder = HttpRequest.newBuilder(URI.create("http://localhost:$server/api/v1/guilds$upit"))
      .timeout(Duration.ofSeconds(30))
    if (header != null) builder.header("Authorization", header)
    if (telo != null) {
      builder.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(telo))
    }
    val odgovor = klijent.send(builder.build(), HttpResponse.BodyHandlers.ofString())
    return Odgovor(odgovor.statusCode(), odgovor.body(), odgovor.headers().map())
  }

  private fun problem(o: Odgovor, status: Int, kod: String) {
    assertThat(o.status).isEqualTo(status)
    assertThat(o.glava("content-type").single()).startsWith("application/problem+json")
    assertThat(o.glava("X-Request-Id").single()).isNotBlank()
    assertThat(o.kod).isEqualTo(kod)
    assertThat(o.json.path("status").asInt()).isEqualTo(status)
    assertThat(o.json.propertyNames()).containsExactlyInAnyOrder("status", "code", "title", "detail")
    assertThat(o.telo).doesNotContain("auth.session", "select ", "Bearer ", "jdbc:", "guild_id", "channel_id")
  }

  private fun stanje(): List<Any> {
    RegistarDogadjaja.sacekajDaNestanu(jdbc)
    val tabele = listOf("guild", "role", "member", "member_role", "channel")
    return tabele.map { jdbc.queryForList("select * from guild.$it").toSet() } + listOf(potvrda.kanali.toList())
  }

  @Test
  fun s10VlasnikJeIzSesije() {
    val s = prijava()
    val odgovor = zahtev(s.header, """{"name":"  Sekcija  ","owner_id":"${UUID.randomUUID()}"}""")
    assertThat(odgovor.status).isEqualTo(201)
    assertThat(odgovor.json.propertyNames()).containsExactlyInAnyOrder("guild_id", "name", "channel_id")
    assertThat(odgovor.json.path("name").asString()).isEqualTo("Sekcija")
    val id = UUID.fromString(odgovor.json.path("guild_id").asString())
    val kanal = UUID.fromString(odgovor.json.path("channel_id").asString())
    assertThat(jdbc.queryForMap("select * from guild.guild where id = ?", id))
      .containsEntry("name", "Sekcija").containsEntry("owner_id", s.user)
    assertThat(jdbc.queryForMap("select * from guild.channel where guild_id = ?", id))
      .containsEntry("id", kanal).containsEntry("name", "opšte")
    RegistarDogadjaja.sacekajDaNestanu(jdbc)
    assertThat(potvrda.kanali).containsOnlyOnce(kanal)
    val lista = zahtev(s.header)
    assertThat(lista.status).isEqualTo(200)
    assertThat(lista.json.path("items").single().path("guild_id").asString()).isEqualTo(id.toString())
  }

  @Test
  fun nazivSeCuvaIVracaUOblikuNfcSaNajvise80KodnihTacaka() {
    val s = prijava()
    // Posle NFC normalizacije ostaje tačno 80 kodnih tačaka, a više od 80 UTF-16 jedinica.
    val unos = "  C\u030C" + "😀".repeat(79) + "  "
    val obradjen = "Č" + "😀".repeat(79)
    for ((ulaz, ime) in listOf(unos to obradjen, " 😀 " to "😀", " Ћирилица  👩‍💻 " to "Ћирилица  👩‍💻")) {
      val odgovor = zahtev(s.header, T06Pomocno.JSON.writeValueAsString(mapOf("name" to ulaz)))
      assertThat(odgovor.status).isEqualTo(201)
      assertThat(odgovor.json.path("name").asString()).isEqualTo(ime)
      val id = odgovor.json.path("guild_id").asString()
      val upis = jdbc.queryForObject("select name from guild.guild where id = ?", String::class.java, UUID.fromString(id))
      assertThat(upis).isEqualTo(ime)
      val stavka = zahtev(s.header).json.path("items").single { it.path("guild_id").asString() == id }
      assertThat(stavka.path("name").asString()).isEqualTo(ime)
    }
  }

  @Test
  fun nazivSa81KodnomTackomNemaUpisNiObjavu() {
    val s = prijava()
    val pre = stanje()
    val telo = T06Pomocno.JSON.writeValueAsString(mapOf("name" to "a".repeat(80) + "😀"))
    problem(zahtev(s.header, telo), 400, "invalid_request")
    assertThat(stanje()).isEqualTo(pre)
  }

  @Test
  fun nazivOdbijaKontrolePreUklanjanjaRazmakaBezUpisaIObjave() {
    val s = prijava()
    val pre = stanje()
    val kontrole = listOf("\nNaziv", "Naziv\r", "\tNaziv", "A\u0007B", "A\u0085B", "\u2028Naziv", "Naziv\u2029")
    val smer = "\u061C\u200E\u200F\u202A\u202B\u202C\u202D\u202E\u2066\u2067\u2068\u2069"
    for (ulaz in kontrole + smer.map { "A${it}B" }) {
      val telo = T06Pomocno.JSON.writeValueAsString(mapOf("name" to ulaz))
      problem(zahtev(s.header, telo), 400, "invalid_request")
    }
    assertThat(stanje()).isEqualTo(pre)
  }

  @Test
  fun s10ObeRuteTrazeVazecuSesiju() {
    val s = prijava()
    val istekao = T06Pomocno.napraviJwt(T06Pomocno.KID, T06Pomocno.TAJNA, s.user, s.sid, Date(0))
    jdbc.update("update auth.session set revoked_at = now() where id = ?", s.sid)
    val pre = stanje()
    for (telo in listOf(null, zahtevZaKreiranje)) {
      problem(zahtev(null, telo), 401, "unauthenticated")
      problem(zahtev("Bearer neispravan", telo), 401, "token_invalid")
      problem(zahtev(s.header.replaceFirst("Bearer", "Basic"), telo), 401, "token_invalid")
      problem(zahtev("Bearer $istekao", telo), 401, "token_expired")
      problem(zahtev(s.header, telo), 401, "token_revoked")
    }
    assertThat(stanje()).isEqualTo(pre)
  }

  @Test
  fun s11ListaSamoAktivnihClanstavaBezPreskakanjaIliPonavljanja() {
    val s = prijava()
    val druga = prijava()
    val prazan = zahtev(s.header)
    assertThat(prazan.status).isEqualTo(200)
    assertThat(prazan.json).isEqualTo(T06Pomocno.JSON.readTree("""{"items":[],"next_before":null}"""))

    // Pozivi dolaze u T09. Ovde se članstva pripremaju u bazi.
    val ids = (1..24).map { n ->
      val id = UUID.fromString("01900000-0000-7000-8000-${n.toString().padStart(12, '0')}")
      jdbc.update("insert into guild.guild (id, name, owner_id) values (?, ?, ?)", id, "G$n", druga.user)
      if (n != 7) {
        jdbc.update(
          "insert into guild.member (guild_id, user_id, status, joined_at) values (?, ?, ?, now())",
          id, s.user, if (n == 19) "left" else "active",
        )
      }
      jdbc.update("insert into guild.member (guild_id,user_id,status,joined_at) values (?,?,'active',now())", id, druga.user)
      id
    }
    val pre = stanje()
    val brojevi = (24 downTo 1).filterNot { it == 7 || it == 19 }
    fun stranica(upit: String, ocekivani: List<Int>, imaJos: Boolean) {
      val o = zahtev(s.header, upit = upit)
      assertThat(o.status).isEqualTo(200)
      val stavke = ocekivani.map { mapOf("guild_id" to ids[it - 1].toString(), "name" to "G$it") }
      val kursor = if (imaJos) ids[ocekivani.last() - 1].toString() else null
      val json = T06Pomocno.JSON.writeValueAsString(mapOf("items" to stavke, "next_before" to kursor))
      assertThat(o.json).isEqualTo(T06Pomocno.JSON.readTree(json))
    }
    stranica("", brojevi.take(20), true)
    stranica("?limit=11", brojevi.take(11), true)
    stranica("?limit=11&before=${ids[brojevi[10] - 1]}", brojevi.drop(11), false)
    stranica("?limit=1&before=${ids.first()}", emptyList(), false)
    stranica("?limit=100", brojevi, false)
    assertThat(stanje()).isEqualTo(pre)
  }

  @Test
  fun s12LosUnosNeMenjaStanje() {
    val s = prijava()
    val pre = stanje()
    for (telo in listOf(
      "", "{", "null", "[]", "{}", """{"name":null}""", """{"name":1}""", """{"name":"  "}""",
      """{"name":"X"}{}""", """{"name":"a\u0000b"}""",
    )) {
      problem(zahtev(s.header, telo), 400, "invalid_request")
    }
    for (kursor in listOf("", "abc", "1-2-3-4-5")) {
      problem(zahtev(s.header, upit = "?before=$kursor"), 400, "invalid_id")
    }
    for (limit in listOf("", "0", "-1", "101", "2.5", "n", "9999999999999")) {
      problem(zahtev(s.header, upit = "?limit=$limit"), 400, "invalid_request")
    }
    assertThat(stanje()).isEqualTo(pre)
  }

  @Test
  fun s12ObeRuteBezBaze() {
    TestcontainersConfiguration().postgresContainer().use { pg ->
      pg.start()
      RegistarDogadjaja.pokreni(
        pg,
        argumenti = listOf("--$SVOJSTVO_KID", "--$SVOJSTVO_TAJNA", "--spring.datasource.hikari.connection-timeout=1000"),
      ).use { app ->
        val server = app.environment.getRequiredProperty("local.server.port").toInt()
        val email = "baza@t08.test"
        val lozinka = UUID.randomUUID().toString()
        assertThat(T06Pomocno.register(server, email, lozinka, "Ana").status).isEqualTo(201)
        val token = T06Pomocno.login(server, email, lozinka).json.path("access_token").asString()
        val header = "Bearer $token"
        assertThat(zahtev(header, server = server).status).isEqualTo(200)
        pg.stop()
        for (telo in listOf(null, zahtevZaKreiranje)) {
          val odgovor = zahtev(header, telo, server = server)
          problem(odgovor, 503, "database_unavailable")
          assertThat(odgovor.telo).doesNotContain(token)
        }
      }
    }
  }

  /** Samo veza blokirana baš datom transakcijom u našoj test bazi. */
  private fun cekaNa(pid: Int): Int {
    fun blokirani() = jdbc.queryForList(
      """select distinct pid from pg_locks
         where not granted and ? = any(pg_blocking_pids(pid))""",
      Int::class.java, pid,
    )
    return await().pollInSameThread().atMost(Duration.ofSeconds(10))
      .until({ blokirani() }, { it.size == 1 }).single()!!
  }

  private fun mojaVeza() = jdbc.queryForObject("select pg_backend_pid()", Int::class.java)!!

  private fun opozovi(s: Sesija): Int {
    jdbc.execute("set local lock_timeout = '20s'")
    val promenjeno = jdbc.update("update auth.session set revoked_at = now() where id = ?", s.sid)
    check(promenjeno == 1)
    return mojaVeza()
  }

  @Test
  fun s13OpozivPreKreiranja() {
    val s = prijava()
    val pre = stanje()
    Executors.newSingleThreadExecutor().use { pool ->
      val post = tx.execute {
        val opoziv = opozovi(s)
        val posao = pool.submit<Odgovor> { zahtev(s.header, zahtevZaKreiranje) }
        // Nepotvrđen opoziv nije vidljiv običnoj proveri tokena. Upis mora čekati red sesije.
        cekaNa(opoziv)
        assertThat(posao.isDone).isFalse()
        posao
      }
      problem(post.get(15, TimeUnit.SECONDS), 401, "token_revoked")
    }
    assertThat(stanje()).isEqualTo(pre)
  }

  @Test
  fun s13KreiranjePreOpoziva() {
    val s = prijava()
    Executors.newFixedThreadPool(2).use { pool ->
      val (post, opoziv, blokiranaVeza) = tx.execute {
        // Zaustavi INSERT posle zaključavanja sesije. Opoziv mora čekati HTTP transakciju.
        jdbc.execute("lock table guild.guild in share mode")
        val posao = pool.submit<Odgovor> { zahtev(s.header, zahtevZaKreiranje) }
        val http = cekaNa(mojaVeza())
        val promena = pool.submit<Int> { tx.execute { opozovi(s) } }
        val blokiran = cekaNa(http)
        Triple(posao, promena, blokiran)
      }
      val odgovor = post.get(15, TimeUnit.SECONDS)
      assertThat(odgovor.status).isEqualTo(201)
      assertThat(opoziv.get(15, TimeUnit.SECONDS)).isEqualTo(blokiranaVeza)
      val id = UUID.fromString(odgovor.json.path("guild_id").asString())
      val kanal = UUID.fromString(odgovor.json.path("channel_id").asString())
      assertThat(jdbc.queryForMap("select * from guild.guild where owner_id = ?", s.user)).containsEntry("id", id)
      assertThat(jdbc.queryForList("select * from guild.role where guild_id = ?", id)).hasSize(3)
      assertThat(jdbc.queryForMap("select * from guild.member where guild_id = ?", id)).containsEntry("user_id", s.user)
      assertThat(jdbc.queryForMap("select * from guild.member_role where guild_id = ?", id)).containsEntry("user_id", s.user)
      assertThat(jdbc.queryForMap("select * from guild.channel where guild_id = ?", id)).containsEntry("id", kanal)
      RegistarDogadjaja.sacekajDaNestanu(jdbc)
      assertThat(potvrda.kanali).containsOnlyOnce(kanal)
      problem(zahtev(s.header), 401, "token_revoked")
    }
  }

  @Test
  fun s10UspehImaJsonOdgovorIPoslePotvrdeUpisa() {
    val s = prijava()
    val odgovor = T06Pomocno.post(
      port, "/api/v1/guilds", zahtevZaKreiranje, "Authorization" to s.header, "Accept" to "text/plain",
    )
    val upis = jdbc.queryForMap("select id from guild.guild where owner_id = ?", s.user)
    assertThat(odgovor.status).isEqualTo(201)
    assertThat(odgovor.glava("content-type").single()).startsWith("application/json")
    assertThat(odgovor.json.path("guild_id").asString()).isEqualTo(upis["id"].toString())
    RegistarDogadjaja.sacekajDaNestanu(jdbc)
    assertThat(potvrda.kanali).containsOnlyOnce(UUID.fromString(odgovor.json.path("channel_id").asString()))
  }

  @Test
  fun s12NeispravanUtf8NemaUpisNiObjavu() {
    val s = prijava()
    val pre = stanje()
    val telo = "{\"name\":\"".toByteArray() + 0xff.toByte() + "\"}".toByteArray()
    val zahtev = HttpRequest.newBuilder(URI.create("http://localhost:$port/api/v1/guilds"))
      .timeout(Duration.ofSeconds(30))
      .header("Authorization", s.header)
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofByteArray(telo)).build()
    val o = klijent.send(zahtev, HttpResponse.BodyHandlers.ofString())
    problem(Odgovor(o.statusCode(), o.body(), o.headers().map()), 400, "invalid_request")
    assertThat(stanje()).isEqualTo(pre)
  }

  private companion object {
    val klijent: HttpClient = HttpClient.newHttpClient()
    const val zahtevZaKreiranje = """{"name":"Sekcija"}"""
  }
}
