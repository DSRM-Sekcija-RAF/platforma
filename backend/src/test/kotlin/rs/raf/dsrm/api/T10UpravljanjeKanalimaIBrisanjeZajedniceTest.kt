package rs.raf.dsrm.api

import org.aopalliance.intercept.MethodInterceptor
import org.assertj.core.api.Assertions.assertThat
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Test
import org.springframework.aop.framework.Advised
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestComponent
import org.springframework.context.annotation.Import
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DriverManagerDataSource
import org.springframework.jdbc.datasource.SingleConnectionDataSource
import org.springframework.modulith.events.ApplicationModuleListener
import org.springframework.transaction.IllegalTransactionStateException
import org.springframework.transaction.support.TransactionTemplate
import org.testcontainers.postgresql.PostgreSQLContainer
import rs.raf.dsrm.RegistarDogadjaja
import rs.raf.dsrm.TestcontainersConfiguration
import rs.raf.dsrm.auth.Auth
import rs.raf.dsrm.auth.T06Pomocno
import rs.raf.dsrm.guild.ChannelCreated
import rs.raf.dsrm.guild.ChannelDeleted
import rs.raf.dsrm.guild.ChannelInfo
import rs.raf.dsrm.guild.ChannelResult
import rs.raf.dsrm.guild.ChannelUpdated
import rs.raf.dsrm.guild.Guild
import rs.raf.dsrm.guild.GuildDeleted
import rs.raf.primeri.guild.PrijemClanstva
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.sql.SQLException
import java.time.Duration
import java.util.Date
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertFailsWith

/** Beleži samo potvrđene događaje. Učitava se samo u ovom testnom kontekstu. */
@TestComponent
class PrijemT10 {
  val primljeni = CopyOnWriteArrayList<Pair<UUID, Any>>()

  @Volatile
  var zadrzi: CountDownLatch? = null

  /** Čeka dok test ne proveri red registra pre završetka obrade. */
  private fun zabelezi(g: UUID, dogadjaj: Any) {
    primljeni.add(g to dogadjaj)
    zadrzi?.let { check(it.await(30, TimeUnit.SECONDS)) }
  }

  @ApplicationModuleListener
  fun izmenjen(e: ChannelUpdated) { zabelezi(e.guildId, e) }

  @ApplicationModuleListener
  fun obrisan(e: ChannelDeleted) { zabelezi(e.guildId, e) }

  @ApplicationModuleListener
  fun obrisana(e: GuildDeleted) { zabelezi(e.guildId, e) }

  @ApplicationModuleListener
  fun kreiran(e: ChannelCreated) { zabelezi(e.guildId, e) }
}

/** T10 (#28). Provere nad stvarnim PostgreSQL-om, uključujući prelazak sa V12. */
@SpringBootTest(
  webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
  properties = [T06Pomocno.SVOJSTVO_KID, T06Pomocno.SVOJSTVO_TAJNA],
)
@Import(TestcontainersConfiguration::class, PrijemClanstva::class, PrijemT10::class)
class T10UpravljanjeKanalimaIBrisanjeZajedniceTest @Autowired constructor(
  @Value("\${local.server.port}") private val port: Int,
  private val jdbc: JdbcTemplate,
  private val tx: TransactionTemplate,
  private val guild: Guild,
  private val auth: Auth,
  private val prijem: PrijemClanstva,
  private val objave: PrijemT10,
  private val pg: PostgreSQLContainer,
  private val json: JsonMapper,
) {
  // Delimo prijavu, HTTP klijent i proveru formata grešaka sa T09.
  private val k = T09Klijent(port, jdbc, auth, prijem)

  @Test
  fun m04NegativnaPozicija() {
    // M01, M04: Spring pokreće Flyway nad praznom bazom. Ograničenje važi i za direktan upis.
    val g = UUID.randomUUID()
    jdbc.update("insert into guild.guild(id, name, owner_id) values (?, 'A', ?)", g, UUID.randomUUID())
    val greska = assertFailsWith<DataIntegrityViolationException> {
      jdbc.update(
        "insert into guild.channel(id, guild_id, type, name, position) values (?, ?, 'text', 'a', -1)", UUID.randomUUID(), g,
      )
    }
    assertThat((greska.mostSpecificCause as SQLException).sqlState).isEqualTo("23514")
  }

  // M02–M03, M05–M07: prelazak sa V12 čuva kanale, a konačni poredak se proverava na commit-u.
  @Test
  fun m05PozicijePoZajednici() {
    TestcontainersConfiguration().postgresContainer().use { pg ->
      pg.start()
      val source = DriverManagerDataSource(pg.jdbcUrl, pg.username, pg.password)
      Flyway.configure().dataSource(source).target("12").load().migrate()
      val db = JdbcTemplate(source)
      val a = UUID.randomUUID()
      val b = UUID.randomUUID()
      val prvi = UUID.randomUUID()
      val drugi = UUID.randomUUID()
      for (g in listOf(a, b)) {
        db.update("insert into guild.guild(id, name, owner_id) values (?, 'A', ?)", g, UUID.randomUUID())
      }
      val unos = "insert into guild.channel(id, guild_id, type, name, position) values (?, ?, 'text', 'opšte', ?)"
      db.update(unos, prvi, a, 0)
      val pre = db.queryForMap("select * from guild.channel")
      val flyway = Flyway.configure().dataSource(source).load()
      flyway.migrate()
      assertThat(flyway.migrate().migrationsExecuted).isZero()
      assertThat(db.queryForMap("select * from guild.channel")).isEqualTo(pre)
      db.update(unos, UUID.randomUUID(), b, 0)
      db.update(unos, drugi, a, 1)
      source.connection.use { veza ->
        veza.autoCommit = false
        // Privremeni duplikat je dozvoljen, trajni nije.
        fun postavi(id: UUID, pozicija: Int) {
          veza.prepareStatement("update guild.channel set position = ? where id = ?").use {
            it.setInt(1, pozicija)
            it.setObject(2, id)
            assertThat(it.executeUpdate()).isOne()
          }
        }
        postavi(prvi, 1)
        // Odloženi EXCLUDE prijavljuje preklapanje pozicija tek pri potvrdi.
        assertThat(assertFailsWith<SQLException> { veza.commit() }.sqlState).isEqualTo("23P01")
        veza.rollback()
        postavi(prvi, 1)
        postavi(drugi, 0)
        veza.commit()
      }
      assertThat(db.queryForList("select id from guild.channel where guild_id = ? order by position", UUID::class.java, a))
        .containsExactly(drugi, prvi)
    }
  }

  // S31–S33, S59: čitanje ne zaključava kanal, a brava koristi transakciju pozivaoca.
  @Test
  fun s31CitanjeIBravaKanala() {
    val g = tx.execute { guild.create(UUID.randomUUID(), "A") }
    val c = g.channelId
    tx.executeWithoutResult {
      assertThat(guild.getChannel(c)).isEqualTo(ChannelResult.Found(ChannelInfo(c, g.guildId, "text", "opšte")))
      jdbc.dataSource!!.connection.use { veza ->
        JdbcTemplate(SingleConnectionDataSource(veza, true))
          .queryForMap("select id from guild.channel where id = ? for update nowait", c)
      }
      assertThat(guild.lockChannelForWrite(c)).isEqualTo(ChannelResult.Found(g.guildId))
    }
    assertFailsWith<IllegalTransactionStateException> { guild.lockChannelForWrite(c) }
    jdbc.update("delete from guild.channel where id = ?", c)
    assertThat(guild.getChannel(c)).isEqualTo(ChannelResult.NotFound)
    tx.executeWithoutResult {
      assertThat(guild.lockChannelForWrite(c)).isEqualTo(ChannelResult.NotFound)
      // Zakasneli slušalac mora moći da potvrdi svoju transakciju.
      jdbc.update("update guild.guild set name = 'potvrđeno' where id = ?", g.guildId)
    }
    assertThat(jdbc.queryForMap("select name from guild.guild where id = ?", g.guildId)["name"]).isEqualTo("potvrđeno")
  }

  /** Čita redosled direktno iz baze, nezavisno od testirane HTTP rute. */
  private fun kanali(g: UUID) = jdbc.queryForList(
    "select id as channel_id, guild_id, type, name, position from guild.channel where guild_id = ? order by position", g,
  )

  /** Dodaje kanale bez HTTP upisa, tako da listu i izmene proveravamo odvojeno. */
  private fun dodaj(g: UUID, vararg imena: String) {
    val pocetak = kanali(g).size
    imena.forEachIndexed { i, ime ->
      jdbc.update("insert into guild.channel(id,guild_id,type,name,position) values (?,?,'text',?,?)",
        UUID.randomUUID(), g, ime, pocetak + i)
    }
  }

  // S01–S05, S46–S49: sve uloge vide samo svoju zajednicu, kursor izostavlja granicu.
  @Test
  fun s01ListaPravaIStranice() {
    val vlasnik = k.prijava()
    val marko = k.prijava()
    val ana = k.prijava()
    val g = k.zajednica(vlasnik)
    val b = k.zajednica(marko)
    val put = "/guilds/$g/channels"
    fun stranica(header: String, upit: String, redovi: List<Any>, sledeci: Int?) {
      val o = k.zahtev("GET", put + upit, header)
      assertThat(o.status).isEqualTo(200)
      val telo = mapOf("items" to redovi, "next_before" to sledeci)
      assertThat(o.json).isEqualTo(T06Pomocno.JSON.readTree(T06Pomocno.JSON.writeValueAsString(telo)))
    }
    val pocetni = kanali(g)
    assertThat(pocetni.single()).containsEntry("name", "opšte").containsEntry("type", "text").containsEntry("position", 0)
    stranica(vlasnik.header, "", pocetni, null)
    k.problem(k.zahtev("GET", put, marko.header), 403, "forbidden")
    k.clan(g, marko.user, "Administrator")
    k.clan(g, ana.user, "Član")
    k.clan(b, ana.user, null, "left")
    dodaj(g, "obaveštenja", "projekti", "domaći", "zabava")
    val pre = stanje()
    val lista = kanali(g)
    for (s in listOf(vlasnik, marko, ana)) stranica(s.header, "", lista, null)
    stranica(ana.header, "?limit=2", lista.take(2), 1)
    stranica(ana.header, "?limit=2&before=1", lista.drop(2).take(2), 3)
    stranica(ana.header, "?limit=2&before=3", lista.drop(4), null)
    stranica(ana.header, "?limit=2&before=4", emptyList(), null)
    stranica(ana.header, "?limit=1&before=0", lista.drop(1).take(1), 1)
    stranica(ana.header, "?limit=100", lista, null)
    stranica(ana.header, "?limit=2&before=2", lista.takeLast(2), null)
    k.problem(k.zahtev("GET", "/guilds/$b/channels", ana.header), 403, "forbidden")
    k.problem(k.zahtev("GET", "/guilds/${UUID.randomUUID()}/channels", ana.header), 404, "guild_not_found")
    for (upit in listOf("limit=0", "limit=-1", "limit=101", "limit=abc", "limit=1.5", "before=-1", "before=abc", "before=1.5")) {
      k.problem(k.zahtev("GET", "$put?$upit", ana.header), 400, "invalid_request")
    }
    assertThat(stanje()).isEqualTo(pre)
    dodaj(g, *(1..20).map { "k$it" }.toTypedArray())
    stranica(ana.header, "", kanali(g).take(20), 19)
    jdbc.update("delete from guild.channel where guild_id = ?", g)
    stranica(ana.header, "", emptyList(), null)

    // P3, O4: posle promene rasporeda klijent odbacuje stari kursor i čita od početka.
    dodaj(g, "A", "B")
    val (aKanal, bKanal) = kanali(g)
    stranica(ana.header, "?limit=1", listOf(aKanal), 0)
    assertThat(izmeni(vlasnik, bKanal["channel_id"] as UUID, """{"position":0}""").status).isEqualTo(200)
    val prvi = bKanal + ("position" to 0)
    val drugi = aKanal + ("position" to 1)
    stranica(ana.header, "?limit=1", listOf(prvi), 0)
    stranica(ana.header, "?limit=1&before=0", listOf(drugi), null)
    assertThat(k.zahtev("DELETE", "/channels/${prvi["channel_id"]}", vlasnik.header).status).isEqualTo(204)
    stranica(ana.header, "?limit=1", listOf(aKanal), null)
  }

  // S01, P1: započeti GET ne sme otkriti kanal nastao posle uklanjanja člana.
  @Test
  fun s01UklanjanjeTokomCitanjaKanala() {
    val vlasnik = k.prijava()
    val clan = k.prijava()
    val g = zajednica(vlasnik)
    k.clan(g, clan.user, "Član")
    val put = "/guilds/$g/channels"
    val pre = k.zahtev("GET", put, clan.header)
    assertThat(pre.status).isEqualTo(200)
    Executors.newSingleThreadExecutor().use { pool ->
      val citanje = tx.execute {
        // Zaustavljamo samo čitanje kanala. Uklanjanje na drugoj vezi može da se potvrdi.
        jdbc.execute("lock table guild.channel in access exclusive mode")
        val zahtev = pool.submit<T06Pomocno.Odgovor> { k.zahtev("GET", put, clan.header) }
        k.cekaNa(k.mojaVeza())
        assertThat(k.zahtev("DELETE", "/guilds/$g/members/${clan.user}", vlasnik.header).status).isEqualTo(204)
        assertThat(k.status(g, clan.user)).isEqualTo("left")
        // Ista veza sme da upiše novi kanal. Commit ga čini vidljivim i otpušta bravu.
        auth.lockSessionForWrite(vlasnik.user, vlasnik.sid)
        guild.createChannel(vlasnik.user, g, "NEW")
        zahtev
      }
      val odgovor = citanje.get(15, TimeUnit.SECONDS)
      assertThat(kanali(g).last()["name"]).isEqualTo("NEW")
      // Dopušten je samo snimak iz vremena članstva ili odbijanje pristupa.
      if (odgovor.status == 200) assertThat(odgovor.json).isEqualTo(pre.json)
      else k.problem(odgovor, 403, "forbidden")
      k.problem(k.zahtev("GET", put, clan.header), 403, "forbidden")
    }
  }

  /** Sačeka obradu početnog kanala i izdvaja događaje koje izazove test. */
  private fun zajednica(s: T09Klijent.Sesija): UUID {
    val g = k.zajednica(s)
    RegistarDogadjaja.sacekajDaNestanu(jdbc)
    objave.primljeni.removeIf { it.first == g }
    return g
  }

  /** Vraća samo potvrđene objave za traženu zajednicu. */
  private fun dogadjaji(g: UUID): List<Any> {
    RegistarDogadjaja.sacekajDaNestanu(jdbc)
    return objave.primljeni.filter { it.first == g }.map { it.second }
  }

  /** Snimak svih šest tabela, članstva i objava za proveru da odbijanje nema sporedne efekte. */
  private fun stanje() = k.stanje(saPozivima = true) + objave.primljeni.toList()

  /** Proverava svih pet polja, uključujući numeričku poziciju i tip. */
  private fun odgovorKanala(o: T06Pomocno.Odgovor, status: Int, g: UUID, ime: String, pozicija: Int): UUID {
    assertThat(o.status).isEqualTo(status)
    val id = UUID.fromString(o.json.path("channel_id").asString())
    val red = kanali(g)[pozicija]
    assertThat(red).containsEntry("channel_id", id).containsEntry("name", ime).containsEntry("type", "text")
      .containsEntry("position", pozicija)
    assertThat(o.json).isEqualTo(T06Pomocno.JSON.readTree(T06Pomocno.JSON.writeValueAsString(red)))
    return id
  }

  // S06–S10, S50–S53: dozvole iz ciljne zajednice, Unicode i duplikati naziva.
  @Test
  fun s06KreiranjeKanala() {
    val vlasnik = k.prijava()
    val admin = k.prijava()
    val g = zajednica(vlasnik)
    val b = zajednica(vlasnik)
    k.clan(g, admin.user, "Administrator")
    fun post(id: UUID, telo: String, header: String = admin.header) =
      k.zahtev("POST", "/guilds/$id/channels", header, telo)
    val unos = k.json("name" to "projekti")
    val prvi = odgovorKanala(post(g, unos), 201, g, "projekti", 1)
    val noviRed = jdbc.queryForMap("select created_at, updated_at from guild.channel where id = ?", prvi)
    assertThat(noviRed.values).doesNotContainNull()
    val drugi = odgovorKanala(post(g, unos, vlasnik.header), 201, g, "projekti", 2)
    assertThat(prvi.version()).isEqualTo(7)
    assertThat(drugi).isNotEqualTo(prvi)
    assertThat(dogadjaji(g)).containsExactlyInAnyOrder(
      ChannelCreated(g, prvi, "projekti", 1), ChannelCreated(g, drugi, "projekti", 2),
    )
    val pre = stanje()
    for (telo in losaTela + listOf("""{"name":"x","position":1}""", """{"name":"x","type":"text"}""")) {
      k.problem(post(g, telo), 400, "invalid_request")
    }
    neispravanUtf8("POST", "/guilds/$g/channels", admin.header)
    k.problem(post(UUID.randomUUID(), unos), 404, "guild_not_found")
    k.problem(post(b, unos), 403, "forbidden")
    assertThat(stanje()).isEqualTo(pre)
    for ((uloga, status) in listOf(null to "left", "Član" to "active")) {
      val druga = zajednica(vlasnik)
      k.clan(druga, admin.user, uloga, status)
      val preOdbijanja = stanje()
      k.problem(post(druga, unos), 403, "forbidden")
      assertThat(stanje()).isEqualTo(preOdbijanja)
    }
    jdbc.update("delete from guild.channel where guild_id = ?", g)
    val ime = "📚".repeat(80)
    listOf("  c\u030C  Домаћи  " to "č  Домаћи", ime to ime).forEachIndexed { i, (ulaz, ocekuje) ->
      val c = odgovorKanala(post(g, k.json("name" to ulaz)), 201, g, ocekuje, i)
      assertThat(dogadjaji(g)).containsOnlyOnce(ChannelCreated(g, c, ocekuje, i))
    }
  }

  private val losaTela = listOf(
    "", "{", "[]", "{}", """{"name":null}""", """{"name":1}""", """{"name":"x","foo":1}""",
    k.json("name" to ""), k.json("name" to "  "), k.json("name" to "x\n"), k.json("name" to "\u0000x"),
    k.json("name" to "x\u202E"), k.json("name" to "📚".repeat(81)),
  )

  // S11: dva upisa u istu zajednicu dobijaju različite uzastopne pozicije.
  @Test
  fun s11DvaKreiranja() {
    val a = k.prijava()
    val b = k.prijava()
    val g = zajednica(a)
    k.clan(g, b.user, "Administrator")
    val odgovori = istovremeno(a, b) { s ->
      k.zahtev("POST", "/guilds/$g/channels", s.header, k.json("name" to "novi"))
    }
    assertThat(odgovori.map { it.status }).containsExactly(201, 201)
    assertThat(odgovori.map { it.json.path("position").asInt() }).containsExactlyInAnyOrder(1, 2)
    assertThat(kanali(g).map { it["channel_id"] }).hasSize(3).doesNotHaveDuplicates()
    assertThat(dogadjaji(g)).hasSize(2)
  }

  /** Startuje dva nezavisna HTTP zahteva sa iste tačke. */
  private fun istovremeno(a: T09Klijent.Sesija, b: T09Klijent.Sesija, posao: (T09Klijent.Sesija) -> T06Pomocno.Odgovor) =
    Executors.newFixedThreadPool(2).use { pool ->
      val start = CyclicBarrier(2)
      listOf(a, b).map { s ->
        pool.submit<T06Pomocno.Odgovor> { start.await(10, TimeUnit.SECONDS); posao(s) }
      }.map { it.get(30, TimeUnit.SECONDS) }
    }

  private fun izmeni(s: T09Klijent.Sesija, c: UUID, telo: String) =
    k.zahtev("PATCH", "/channels/$c", s.header, telo)

  // S12, S15–S18, S56–S57: izmena istog naziva ne menja ni vreme ni broj događaja.
  @Test
  fun s12PreimenovanjeIGranice() {
    val a = k.prijava()
    val b = k.prijava()
    val g = zajednica(a)
    k.clan(g, b.user, "Administrator")
    dodaj(g, "obaveštenja", "projekti", "domaći", "zabava")
    val c = kanali(g)[2]["channel_id"] as UUID
    val ime = k.json("name" to "  domac\u0301i ")
    assertThat(odgovorKanala(izmeni(b, c, ime), 200, g, "domaći", 2)).isEqualTo(c)
    assertThat(dogadjaji(g)).containsExactly(ChannelUpdated(g, c, "domaći", 2))
    val pre = stanje()
    odgovorKanala(izmeni(a, c, ime), 200, g, "domaći", 2)
    neispravanUtf8("PATCH", "/channels/$c", b.header)
    k.problem(izmeni(b, UUID.randomUUID(), ime), 404, "channel_not_found")
    for (telo in losaTela + listOf("""{"guild_id":"$g"}""", """{"type":"voice"}""")) {
      k.problem(izmeni(b, c, telo), 400, "invalid_request")
    }
    assertThat(stanje()).isEqualTo(pre)
    for (status in listOf("active", "left", null)) {
      val druga = zajednica(a)
      if (status != null) k.clan(druga, b.user, if (status == "active") "Član" else null, status)
      val drugi = kanali(druga).single()["channel_id"] as UUID
      val preOdbijanja = stanje()
      k.problem(izmeni(b, drugi, ime), 403, "forbidden")
      assertThat(stanje()).isEqualTo(preOdbijanja)
    }
  }

  /** Upoređuje kompletan poredak i sadržaj svake objave, bez pretpostavke o redosledu isporuke. */
  private fun proveriRaspored(g: UUID, pre: List<Map<String, Any?>>, imena: List<String>) {
    val posle = kanali(g)
    assertThat(posle.map { it["name"] }).isEqualTo(imena)
    assertThat(posle.map { it["position"] }).isEqualTo(imena.indices.toList())
    val promene = posle.filterNot { it in pre }.map {
      ChannelUpdated(g, it["channel_id"] as UUID, it["name"] as String, it["position"] as Int)
    }
    val obrisani = pre.map { it["channel_id"] as UUID }.minus(posle.map { it["channel_id"] as UUID }.toSet())
    val ocekivano = promene + obrisani.map { ChannelDeleted(g, it) }
    assertThat(dogadjaji(g)).containsExactlyInAnyOrderElementsOf(ocekivano)
  }

  // S13–S15, S18, S54–S55: pomeranje u oba smera i promena imena u istom zahtevu.
  @Test
  fun s13PomeranjeIKombinovanaIzmena() {
    val a = k.prijava()
    val b = k.prijava()
    val imena = listOf("opšte", "obaveštenja", "projekti", "domaći", "zabava")
    for ((od, doPozicije, ime) in listOf(
      Triple(4, 1, null), Triple(1, 4, null), Triple(2, 0, "studentski projekti"), Triple(0, 4, "prvi"),
    )) {
      val g = zajednica(a)
      k.clan(g, b.user, "Administrator")
      dodaj(g, *imena.drop(1).toTypedArray())
      val pre = kanali(g)
      val id = pre[od]["channel_id"] as UUID
      val podaci = if (ime == null) """{"position":$doPozicije}""" else """{"position":$doPozicije,"name":"$ime"}"""
      val novoIme = ime ?: imena[od]
      val akter = if (ime == null) b else a
      assertThat(odgovorKanala(izmeni(akter, id, podaci), 200, g, novoIme, doPozicije)).isEqualTo(id)
      val ocekivano = imena.toMutableList()
      ocekivano.removeAt(od)
      ocekivano.add(doPozicije, novoIme)
      proveriRaspored(g, pre, ocekivano)
      val snimak = stanje()
      assertThat(izmeni(akter, id, podaci).status).isEqualTo(200)
      for (p in listOf("null", "-1", "5", "1.5", "\"1\"", "99999999999999999999")) {
        k.problem(izmeni(a, id, """{"name":"novo","position":$p}"""), 400, "invalid_request")
      }
      assertThat(stanje()).isEqualTo(snimak)
    }
  }

  // S60: rezultat mora biti jedan od dva moguća redosleda zaključavanja.
  @Test
  fun s60DvaPomeranja() {
    val a = k.prijava()
    val b = k.prijava()
    val g = zajednica(a)
    val druga = zajednica(b)
    val drugaPre = kanali(druga)
    k.clan(g, b.user, "Administrator")
    dodaj(g, "B", "C", "D", "E")
    val pre = kanali(g)
    val odgovori = istovremeno(a, b) { s ->
      izmeni(s, pre[if (s == a) 4 else 2]["channel_id"] as UUID, """{"position":0}""")
    }
    assertThat(odgovori.map { it.status }).containsExactly(200, 200)
    val posle = kanali(g)
    assertThat(posle.map { it["position"] }).containsExactly(0, 1, 2, 3, 4)
    assertThat(posle.map { it["name"] }.joinToString()).isIn("C, E, opšte, B, D", "E, C, opšte, B, D")
    assertThat(kanali(druga)).isEqualTo(drugaPre)
  }

  // S19–S23, S58: proveravaju se početak, sredina, kraj i prazna zajednica posle brisanja.
  @Test
  fun s19BrisanjeKanala() {
    val a = k.prijava()
    val b = k.prijava()
    val prva = zajednica(a)
    k.clan(prva, b.user, "Administrator")
    val druga = zajednica(a)
    val tudji = kanali(druga).single()["channel_id"] as UUID
    val put = "/channels/$tudji"
    for (status in listOf(null, "active", "left")) {
      if (status == "active") k.clan(druga, b.user, "Član")
      if (status == "left") tx.executeWithoutResult { guild.leave(b.user, druga) }
      val pre = stanje()
      k.problem(k.zahtev("DELETE", put, b.header), 403, "forbidden")
      assertThat(stanje()).isEqualTo(pre)
    }
    val bPre = snimak(druga)
    for ((broj, pozicija) in listOf(5 to 2, 5 to 0, 5 to 4, 1 to 0)) {
      val g = zajednica(a)
      k.clan(g, b.user, "Administrator")
      k.poziv(a.header, g)
      dodaj(g, *(1 until broj).map { "k$it" }.toTypedArray())
      val pre = kanali(g)
      val ostalo = snimak(g) - "channel"
      val id = pre[pozicija]["channel_id"] as UUID
      val odgovor = k.zahtev("DELETE", "/channels/$id", if (broj == 1) a.header else b.header)
      assertThat(odgovor.status).isEqualTo(204)
      assertThat(odgovor.telo).isEmpty()
      assertThat(kanali(g).map { it["channel_id"] }).isEqualTo(pre.map { it["channel_id"] } - id)
      assertThat(snimak(g) - "channel").isEqualTo(ostalo)
      assertThat(snimak(druga)).isEqualTo(bPre)
      proveriRaspored(g, pre, pre.filter { it["channel_id"] != id }.map { it["name"] as String })
      val posle = stanje()
      k.problem(k.zahtev("DELETE", "/channels/$id", a.header), 404, "channel_not_found")
      assertThat(stanje()).isEqualTo(posle)
    }
  }

  /** Uključuje i bivše članove, opozvane pozive i vremenske oznake. */
  private fun snimak(g: UUID, db: JdbcTemplate = jdbc) =
    listOf("guild", "role", "member", "member_role", "channel", "invite").associateWith { tabela ->
      val kljuc = if (tabela == "guild") "id" else "guild_id"
      db.queryForList("select * from guild.$tabela where $kljuc = ?", g).toSet()
    }

  // S34: brisanje čeka i potvrdu i poništavanje transakcije koja drži FOR KEY SHARE.
  @Test
  fun s34BrisanjeCekaKanal() {
    val a = k.prijava()
    for (ponisti in listOf(false, true)) {
      val g = zajednica(a)
      val id = kanali(g).single()["channel_id"] as UUID
      Executors.newSingleThreadExecutor().use { pool ->
        val posao = tx.execute { status ->
          assertThat(guild.lockChannelForWrite(id)).isEqualTo(ChannelResult.Found(g))
          val zahtev = pool.submit<T06Pomocno.Odgovor> { k.zahtev("DELETE", "/channels/$id", a.header) }
          k.cekaNa(k.mojaVeza())
          if (ponisti) status.setRollbackOnly()
          zahtev
        }
        assertThat(posao.get(15, TimeUnit.SECONDS).status).isEqualTo(204)
      }
      assertThat(guild.getChannel(id)).isEqualTo(ChannelResult.NotFound)
    }
  }

  // S35: brava zatražena tokom brisanja po završetku vidi stvarni ishod transakcije.
  @Test
  fun s35BravaCekaBrisanje() {
    val a = k.prijava()
    for (ponisti in listOf(false, true)) {
      val g = zajednica(a)
      val id = kanali(g).single()["channel_id"] as UUID
      Executors.newSingleThreadExecutor().use { pool ->
        val posao = tx.execute { status ->
          auth.lockSessionForWrite(a.user, a.sid)
          guild.deleteChannel(a.user, id)
          val brava = pool.submit<ChannelResult<UUID>> { tx.execute { guild.lockChannelForWrite(id) } }
          k.cekaNa(k.mojaVeza())
          if (ponisti) status.setRollbackOnly()
          brava
        }
        val ocekivano = if (ponisti) ChannelResult.Found(g) else ChannelResult.NotFound
        assertThat(posao.get(15, TimeUnit.SECONDS)).isEqualTo(ocekivano)
      }
    }
  }

  // S36: druga deljena brava, preimenovanje i pomeranje ne čekaju čitaoca sa KEY SHARE.
  @Test
  fun s36DeljenaBravaNeBlokiraIzmene() {
    val a = k.prijava()
    val g = zajednica(a)
    dodaj(g, "drugi")
    val id = kanali(g).first()["channel_id"] as UUID
    Executors.newSingleThreadExecutor().use { pool ->
      tx.executeWithoutResult {
        assertThat(guild.lockChannelForWrite(id)).isEqualTo(ChannelResult.Found(g))
        pool.submit {
          tx.executeWithoutResult {
            jdbc.execute("set local lock_timeout = '3s'")
            auth.lockSessionForWrite(a.user, a.sid)
            assertThat(guild.lockChannelForWrite(id)).isEqualTo(ChannelResult.Found(g))
            assertThat(guild.updateChannel(a.user, id, "novo", 1).position).isEqualTo(1)
          }
        }.get(10, TimeUnit.SECONDS)
      }
    }
  }

  // S37: upis koji je čekao na oduzimanje uloge mora ponovo proveriti prava.
  @Test
  fun s37OduzimanjeUlogePreIPosleUpisa() {
    val a = k.prijava()
    val b = k.prijava()
    Executors.newSingleThreadExecutor().use { pool ->
      for (metod in listOf("POST", "PATCH", "DELETE")) {
        val g = zajednica(a)
        k.clan(g, b.user, "Administrator")
        val pre = kanali(g)
        val id = pre.single()["channel_id"] as UUID
        val put = if (metod == "POST") "/guilds/$g/channels" else "/channels/$id"
        val telo = if (metod == "DELETE") null else k.json("name" to "novi")
        val posao = tx.execute {
          auth.lockSessionForWrite(a.user, a.sid)
          guild.changeRole(a.user, g, b.user, "Član")
          val zahtev = pool.submit<T06Pomocno.Odgovor> { k.zahtev(metod, put, b.header, telo) }
          k.cekaNa(k.mojaVeza())
          zahtev
        }
        k.problem(posao.get(15, TimeUnit.SECONDS), 403, "forbidden")
        assertThat(kanali(g)).isEqualTo(pre)
        assertThat(dogadjaji(g)).isEmpty()

        // Obrnut redosled: promena uloge mora čekati da ovlašćeni upis završi.
        tx.executeWithoutResult { guild.changeRole(a.user, g, b.user, "Administrator") }
        val promena = tx.execute {
          auth.lockSessionForWrite(b.user, b.sid)
          when (metod) {
            "POST" -> guild.createChannel(b.user, g, "novi")
            "PATCH" -> guild.updateChannel(b.user, id, "novi", null)
            else -> guild.deleteChannel(b.user, id)
          }
          val uloga = pool.submit<String> { tx.execute { guild.changeRole(a.user, g, b.user, "Član") } }
          k.cekaNa(k.mojaVeza())
          uloga
        }
        assertThat(promena.get(15, TimeUnit.SECONDS)).isEqualTo("Član")
        assertThat(dogadjaji(g)).hasSize(1)
        k.problem(k.zahtev("POST", "/guilds/$g/channels", b.header, k.json("name" to "x")), 403, "forbidden")
      }
    }
  }

  /** Snimak naloga, profila i sesija pre i posle brisanja zajednice. */
  private fun identiteti() = listOf("auth.account", "users.profile", "auth.session")
    .associateWith { jdbc.queryForList("select to_jsonb(t)::text from $it t", String::class.java).toSet() }

  // S24–S29: isključivo aktivni vlasnik uz doslovnu potvrdu briše samo svoju zajednicu.
  @Test
  fun s24VlasnikPotvrdaIIzolacija() {
    val vlasnik = k.prijava()
    val admin = k.prijava()
    val clan = k.prijava()
    val bivsi = k.prijava()
    val stranac = k.prijava()
    val g = zajednica(vlasnik)
    val b = zajednica(clan)
    k.clan(b, vlasnik.user, "Administrator")
    k.clan(g, admin.user, "Administrator")
    k.clan(g, clan.user, "Član")
    k.clan(g, bivsi.user, null, "left")
    dodaj(g, "a", "b", "c", "d")
    k.poziv(clan.header, b)
    val kod = k.poziv(vlasnik.header, g)
    val opozvan = k.poziv(vlasnik.header, g)
    assertThat(k.zahtev("DELETE", "/invites/$opozvan", vlasnik.header).status).isEqualTo(204)
    val pre = stanje()
    val potvrda = "?confirm=true"
    val put = "/guilds/$g"
    for (upit in listOf("", "?confirm=", "?confirm=false", "?confirm=TRUE", "?confirm=1", "?confirm=yes",
      "?confirm=true&confirm=false", "?confirm=true&confirm=true")) {
      k.problem(k.zahtev("DELETE", put + upit, vlasnik.header), 400, "invalid_request")
    }
    // P2: obrazac ne sme da zameni potvrdu u URL-u niti da doda drugu potvrdu.
    for (upit in listOf("", "?drugo=true", "?confirm=true")) {
      odbijTelo("DELETE", put + upit, vlasnik.header, "application/x-www-form-urlencoded", "confirm=true".toByteArray())
      assertThat(stanje()).isEqualTo(pre)
      assertThat(dogadjaji(g)).isEmpty()
    }
    for (s in listOf(admin, clan, bivsi, stranac)) {
      k.problem(k.zahtev("DELETE", put + potvrda, s.header), 403, "forbidden")
    }
    k.problem(k.zahtev("DELETE", "/guilds/$b$potvrda", vlasnik.header), 403, "forbidden")
    assertThat(stanje()).isEqualTo(pre)

    // Ni owner_id ni uloga Vlasnika sami po sebi ne zamenjuju aktivno članstvo.
    val neaktivna = zajednica(vlasnik)
    jdbc.update("update guild.member set status = 'left' where guild_id = ?", neaktivna)
    val bezClanstva = stanje()
    k.problem(k.zahtev("DELETE", "/guilds/$neaktivna$potvrda", vlasnik.header), 403, "forbidden")
    assertThat(stanje()).isEqualTo(bezClanstva)

    val nalozi = identiteti()
    val druga = snimak(b)
    assertThat(snimak(g).values.map { it.size }).containsExactly(1, 3, 4, 3, 5, 2)
    val odgovor = k.zahtev("DELETE", put + potvrda, vlasnik.header)
    assertThat(odgovor.status).isEqualTo(204)
    assertThat(odgovor.telo).isEmpty()
    assertThat(snimak(g).values.all { it.isEmpty() }).isTrue()
    assertThat(snimak(b)).isEqualTo(druga)
    assertThat(identiteti()).isEqualTo(nalozi)
    assertThat(k.zahtev("GET", "/guilds", vlasnik.header).telo).contains(b.toString()).doesNotContain(g.toString())
    k.problem(k.zahtev("POST", "/invites/$kod/join", stranac.header), 410, "invite_invalid")
    k.problem(k.zahtev("DELETE", put + potvrda, vlasnik.header), 404, "guild_not_found")
    assertThat(k.dogadjaji(g)).isEmpty()
    assertThat(dogadjaji(g)).containsExactly(GuildDeleted(g))
  }

  // S38: isti vlasnik dvaput briše zajednicu. Drugi zahtev pod bravom vidi da je već nema.
  @Test
  fun s38DvostrukoBrisanjeZajednice() {
    val a = k.prijava()
    val g = zajednica(a)
    val odgovori = istovremeno(a, a) { k.zahtev("DELETE", "/guilds/$g?confirm=true", a.header) }
    assertThat(odgovori.map { it.status }).containsExactlyInAnyOrder(204, 404)
    k.problem(odgovori.single { it.status == 404 }, 404, "guild_not_found")
    assertThat(dogadjaji(g)).containsExactly(GuildDeleted(g))
    assertThat(snimak(g).values.all { it.isEmpty() }).isTrue()
  }

  /** Iste zahteve koristimo za greške svih ruta i oba redosleda opoziva. */
  private data class Ruta(val metod: String, val put: String, val uspeh: Int, val telo: String? = null) {
    fun posalji(klijent: T09Klijent, header: String?) = klijent.zahtev(metod, put, header, telo)
  }

  /** Jedan ispravan zahtev za svaku rutu, sa očekivanim statusom uspeha. */
  private fun rute(g: String, c: String) = listOf(
    Ruta("GET", "/guilds/$g/channels", 200),
    Ruta("POST", "/guilds/$g/channels", 201, k.json("name" to "novi")),
    Ruta("PATCH", "/channels/$c", 200, k.json("name" to "novo")),
    Ruta("DELETE", "/channels/$c", 204),
    Ruta("DELETE", "/guilds/$g?confirm=true", 204),
  )

  // S39–S40: provera identiteta prethodi proveri UUID-a, a odbijanje ne menja podatke.
  @Test
  fun s39PrijavaIFormatId() {
    val s = k.prijava()
    val g = zajednica(s)
    val id = kanali(g).single()["channel_id"].toString()
    val istekao = T06Pomocno.napraviJwt(T06Pomocno.KID, T06Pomocno.TAJNA, s.user, s.sid, Date(0))
    val pre = stanje()
    for (ruta in rute("1-2-3-4-5", "abc")) {
      k.problem(ruta.posalji(k, s.header), 400, "invalid_id")
    }
    opozovi(s)
    for (ruta in rute(g.toString(), id)) {
      for ((header, kod) in listOf(
        null to "unauthenticated", "Basic abc" to "token_invalid", "Bearer abc" to "token_invalid",
        "Bearer $istekao" to "token_expired", s.header to "token_revoked",
      )) {
        k.problem(ruta.posalji(k, header), 401, kod)
      }
    }
    assertThat(stanje()).isEqualTo(pre)
  }

  // S41: gasimo samo zaseban testni PostgreSQL. Nijedna ruta ne sme vratiti zaštićene podatke.
  @Test
  fun s41NedostupnaBaza() {
    TestcontainersConfiguration().postgresContainer().use { pg ->
      pg.start()
      val postavke = listOf("--${T06Pomocno.SVOJSTVO_KID}", "--${T06Pomocno.SVOJSTVO_TAJNA}",
        "--spring.datasource.hikari.connection-timeout=1000")
      RegistarDogadjaja.pokreni(pg, argumenti = postavke).use { app ->
        val server = app.environment.getRequiredProperty("local.server.port").toInt()
        val klijent = T09Klijent(server, app.getBean(JdbcTemplate::class.java), app.getBean(Auth::class.java), prijem)
        val s = klijent.prijava()
        val g = klijent.zajednica(s)
        val lista = klijent.zahtev("GET", "/guilds/$g/channels", s.header)
        assertThat(lista.status).isEqualTo(200)
        val id = lista.json.path("items").path(0).path("channel_id").asString()
        pg.stop()
        // Format, potpis i istek proveravaju se pre pristupa bazi, čak i kad je ona nedostupna.
        val put = "/guilds/$g/channels"
        val istekao = T06Pomocno.napraviJwt(T06Pomocno.KID, T06Pomocno.TAJNA, s.user, s.sid, Date(0))
        k.problem(klijent.zahtev("GET", put, null), 401, "unauthenticated")
        k.problem(klijent.zahtev("GET", put, "Bearer abc"), 401, "token_invalid")
        k.problem(klijent.zahtev("GET", put, "Bearer $istekao"), 401, "token_expired")
        for (ruta in rute(g.toString(), id)) {
          val o = ruta.posalji(klijent, s.header)
          k.problem(o, 503, "database_unavailable")
          assertThat(o.telo).doesNotContain(id, "opšte", s.header)
        }
      }
    }
  }

  /** Opoziv je vidljiv drugoj vezi tek posle potvrde transakcije. */
  private fun opozovi(s: T09Klijent.Sesija) {
    assertThat(jdbc.update("update auth.session set revoked_at = now() where id = ?", s.sid)).isOne()
  }

  // S01, S45: sesija A nikada nije važila u trenutku kada je nalog bio član zajednice.
  @Test
  fun s45OpozivTokomCitanjaPreUlaskaDrugeSesije() {
    val vlasnik = k.prijava()
    val g = zajednica(vlasnik)
    val put = "/guilds/$g/channels"
    val kod = k.poziv(vlasnik.header, g)
    val email = "${UUID.randomUUID()}@t10.test"
    val lozinka = UUID.randomUUID().toString()
    assertThat(T06Pomocno.register(port, email, lozinka, "Ana").status).isEqualTo(201)

    // Dve prave prijave istog naloga omogućavaju opoziv samo jednog uređaja.
    fun prijaviUredjaj(): T09Klijent.Sesija {
      val token = T06Pomocno.login(port, email, lozinka).json.path("access_token").asString()
      val identitet = auth.verifyAccess(token)
      return T09Klijent.Sesija(identitet.accountId, identitet.sid, "Bearer $token")
    }
    val a = prijaviUredjaj()
    val b = prijaviUredjaj()
    assertThat(a.user).isEqualTo(b.user)
    assertThat(a.sid).isNotEqualTo(b.sid)
    k.problem(k.zahtev("GET", put, a.header), 403, "forbidden")

    // Pauza je na ulazu u Guild, posle provere sesije, pre početka transakcije samog servisa.
    val proverena = CountDownLatch(1)
    val nastavi = CountDownLatch(1)
    val pauza = MethodInterceptor { poziv ->
      if (poziv.method.name == "listChannels" && poziv.arguments[0] == a.user && poziv.arguments[1] == g) {
        proverena.countDown()
        check(nastavi.await(20, TimeUnit.SECONDS))
      }
      poziv.proceed()
    }
    val proxy = guild as Advised
    Executors.newSingleThreadExecutor().use { pool ->
      proxy.addAdvice(0, pauza)
      val zahtev = try {
        val citanje = pool.submit<T06Pomocno.Odgovor> { k.zahtev("GET", put, a.header) }
        check(proverena.await(10, TimeUnit.SECONDS))
        opozovi(a)
        k.problem(k.zahtev("GET", put, a.header), 401, "token_revoked")
        assertThat(k.zahtev("POST", "/invites/$kod/join", b.header).status).isEqualTo(201)
        val novi = k.zahtev("POST", put, vlasnik.header, k.json("name" to "after-revoke"))
        assertThat(novi.status).isEqualTo(201)
        citanje
      } finally {
        nastavi.countDown()
        proxy.removeAdvice(pauza)
      }
      val odgovor = zahtev.get(10, TimeUnit.SECONDS)
      assertThat(odgovor.telo).doesNotContain("after-revoke", "opšte")
      k.problem(odgovor, 403, "forbidden")
      k.problem(k.zahtev("GET", put, a.header), 401, "token_revoked")
      val aktivna = k.zahtev("GET", put, b.header)
      assertThat(aktivna.status).isEqualTo(200)
      assertThat(aktivna.telo).contains("after-revoke")
    }
  }

  // S45: pod bravom sesije opoziv i svaka od četiri izmene imaju određen redosled.
  @Test
  fun s45OpozivSesijeIUpis() {
    Executors.newFixedThreadPool(2).use { pool ->
      for (i in 1..4) {
        for (opozivPrvi in listOf(true, false)) {
          val s = k.prijava()
          val g = zajednica(s)
          val c = kanali(g).single()["channel_id"] as UUID
          val ruta = rute(g.toString(), c.toString())[i]
          val pre = snimak(g)
          val (zahtev, opoziv) = tx.execute {
            if (opozivPrvi) {
              opozovi(s)
            } else {
              // HTTP zahtev čeka zajednicu dok već drži sesiju. Opoziv mora čekati baš njega.
              jdbc.queryForMap("select id from guild.guild where id = ? for update", g)
            }
            val posao = pool.submit<T06Pomocno.Odgovor> { ruta.posalji(k, s.header) }
            val http = k.cekaNa(k.mojaVeza())
            val drugi = if (opozivPrvi) null else pool.submit { opozovi(s) }
            if (drugi != null) k.cekaNa(http)
            posao to drugi
          }
          val odgovor = zahtev.get(15, TimeUnit.SECONDS)
          opoziv?.get(15, TimeUnit.SECONDS)
          if (opozivPrvi) {
            k.problem(odgovor, 401, "token_revoked")
            assertThat(snimak(g)).isEqualTo(pre)
            assertThat(dogadjaji(g)).isEmpty()
          } else {
            assertThat(odgovor.status).isEqualTo(ruta.uspeh)
            assertThat(snimak(g)).isNotEqualTo(pre)
            val dogadjaj = when (ruta.metod) {
              "POST" -> ChannelCreated(g, UUID.fromString(odgovor.json.path("channel_id").asString()), "novi", 1)
              "PATCH" -> ChannelUpdated(g, c, "novo", 0)
              else -> if (ruta.put.startsWith("/channels/")) ChannelDeleted(g, c) else GuildDeleted(g)
            }
            assertThat(dogadjaji(g)).containsExactly(dogadjaj)
            k.problem(ruta.posalji(k, s.header), 401, "token_revoked")
          }
        }
      }
    }
  }

  // S30, S42–S43: svaka operacija i sve njene objave moraju biti deo iste transakcije.
  @Test
  fun s42AtomarnostSvihPromena() {
    val s = k.prijava()
    for (ponisti in listOf(true, false)) {
      for (tok in listOf("kreiranje", "naziv", "pozicija", "kanal", "zajednica")) {
        val g = zajednica(s)
        dodaj(g, "drugi")
        k.clan(g, UUID.randomUUID(), "Član")
        k.clan(g, UUID.randomUUID(), null, "left")
        k.poziv(s.header, g)
        val prvi = kanali(g).first()["channel_id"] as UUID
        val drugi = kanali(g).last()["channel_id"] as UUID
        val pre = snimak(g)
        val zadrzi = CountDownLatch(1)
        objave.zadrzi = zadrzi
        try {
          val ocekivano = tx.execute { status ->
            auth.lockSessionForWrite(s.user, s.sid)
            val dogadjaji = when (tok) {
              "kreiranje" -> {
                val novi = guild.createChannel(s.user, g, "treći")
                listOf(ChannelCreated(g, novi.channelId, "treći", 2))
              }
              "naziv" -> {
                guild.updateChannel(s.user, prvi, "novo", null)
                listOf(ChannelUpdated(g, prvi, "novo", 0))
              }
              "pozicija" -> {
                guild.updateChannel(s.user, drugi, null, 0)
                listOf(ChannelUpdated(g, drugi, "drugi", 0), ChannelUpdated(g, prvi, "opšte", 1))
              }
              "kanal" -> {
                guild.deleteChannel(s.user, prvi)
                listOf(ChannelDeleted(g, prvi), ChannelUpdated(g, drugi, "drugi", 0))
              }
              else -> {
                guild.deleteGuild(s.user, g)
                listOf(GuildDeleted(g))
              }
            }
            assertThat(snimak(g)).isNotEqualTo(pre)
            assertThat(zapisi(g)).containsExactlyInAnyOrderElementsOf(dogadjaji)
            // Nezavisna veza pre potvrde ne vidi ni izmenu ni objave.
            jdbc.dataSource!!.connection.use { veza ->
              val druga = JdbcTemplate(SingleConnectionDataSource(veza, true))
              assertThat(snimak(g, druga)).isEqualTo(pre)
              assertThat(zapisi(g, druga)).isEmpty()
            }
            assertThat(objave.primljeni.filter { it.first == g }).isEmpty()
            if (ponisti) status.setRollbackOnly()
            dogadjaji
          }
          if (ponisti) {
            assertThat(snimak(g)).isEqualTo(pre)
            assertThat(zapisi(g)).isEmpty()
          } else {
            assertThat(snimak(g)).isNotEqualTo(pre)
            assertThat(zapisi(g)).containsExactlyInAnyOrderElementsOf(ocekivano)
          }
          zadrzi.countDown()
          assertThat(dogadjaji(g)).containsExactlyInAnyOrderElementsOf(if (ponisti) emptyList() else ocekivano)
          assertThat(zapisi(g)).isEmpty()
        } finally {
          zadrzi.countDown()
          objave.zadrzi = null
        }
      }
    }
  }

  /** Čita samo objave naše zajednice i kontrolisanog slušaoca, po tipu i sadržaju. */
  private fun zapisi(g: UUID, db: JdbcTemplate = jdbc): List<Any> =
    RegistarDogadjaja.redovi(db).filter {
      it.slusalac.contains(PrijemT10::class.java.name) && it.dogadjaj.contains(g.toString())
    }.map { red ->
      val tip = listOf(ChannelCreated::class.java, ChannelUpdated::class.java, ChannelDeleted::class.java, GuildDeleted::class.java)
        .single { it.name == red.tipDogadjaja }
      json.readValue(red.dogadjaj, tip)
    }

  // S44: izvršava ceo Guild tok sa pravima samo nad šemom guild i registrom.
  @Test
  fun s44PravaModula() {
    val nalog = TestcontainersConfiguration.korisnikSamoZaSemu(pg, "guild")
    val vlasnik = UUID.randomUUID()
    val g = tx.execute { guild.create(vlasnik, "Pristup") }.guildId
    RegistarDogadjaja.sacekajDaNestanu(jdbc)
    objave.primljeni.removeIf { it.first == g }
    tx.executeWithoutResult {
      jdbc.execute("set local role modul_guild")
      assertThat(jdbc.queryForObject("select current_user", String::class.java)).isEqualTo(nalog.korisnik)
      for (sema in listOf("auth", "users", "message", "file")) {
        assertThat(jdbc.queryForObject("select has_schema_privilege(?, 'USAGE')", Boolean::class.java, sema)).isFalse()
      }
      val c = guild.createChannel(vlasnik, g, "novi").channelId
      assertThat(guild.listChannels(vlasnik, g, null, 20).items).hasSize(2)
      assertThat(guild.getChannel(c)).isEqualTo(ChannelResult.Found(ChannelInfo(c, g, "text", "novi")))
      assertThat(guild.lockChannelForWrite(c)).isEqualTo(ChannelResult.Found(g))
      guild.updateChannel(vlasnik, c, "novo", 0)
      guild.deleteChannel(vlasnik, c)
      guild.deleteGuild(vlasnik, g)
    }
    assertThat(snimak(g).values.all { it.isEmpty() }).isTrue()
    assertThat(dogadjaji(g)).hasSize(6).containsOnlyOnce(GuildDeleted(g))
  }

  /** S10, S18: šalje neispravan UTF-8 kao bajtove, bez popravke pri kodiranju stringa. */
  private fun neispravanUtf8(metod: String, put: String, header: String) {
    val telo = "{\"name\":\"".toByteArray() + 0xff.toByte() + "\"}".toByteArray()
    odbijTelo(metod, put, header, "application/json", telo)
  }

  /** Šalje stvarne bajtove i tip sadržaja kroz HTTP filtere i proverava odgovor 400. */
  private fun odbijTelo(metod: String, put: String, header: String, tip: String, telo: ByteArray) {
    val zahtev = HttpRequest.newBuilder(URI.create("http://localhost:$port/api/v1$put"))
      .timeout(Duration.ofSeconds(15))
      .header("Authorization", header)
      .header("Content-Type", tip)
      .method(metod, HttpRequest.BodyPublishers.ofByteArray(telo)).build()
    HttpClient.newHttpClient().use { klijent ->
      val o = klijent.send(zahtev, HttpResponse.BodyHandlers.ofString())
      k.problem(T06Pomocno.Odgovor(o.statusCode(), o.body(), o.headers().map()), 400, "invalid_request")
    }
  }
}
