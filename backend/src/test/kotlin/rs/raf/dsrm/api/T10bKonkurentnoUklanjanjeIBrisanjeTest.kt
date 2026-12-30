package rs.raf.dsrm.api

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import rs.raf.dsrm.TestcontainersConfiguration
import rs.raf.dsrm.auth.Auth
import rs.raf.dsrm.auth.T06Pomocno.Odgovor
import rs.raf.dsrm.auth.T06Pomocno.SVOJSTVO_KID
import rs.raf.dsrm.auth.T06Pomocno.SVOJSTVO_TAJNA
import rs.raf.dsrm.guild.GuildDeleted
import rs.raf.dsrm.guild.MemberLeft
import rs.raf.primeri.guild.PrijemClanstva
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * T10b (#27). Dva HTTP zahteva menjaju istu zajednicu. Na stvarnom PostgreSQL-u proveravamo
 * da drugi čeka na zajednicu pre nego što zaključa člana (§7.2, odluka 53).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = [SVOJSTVO_KID, SVOJSTVO_TAJNA])
@Import(TestcontainersConfiguration::class, PrijemClanstva::class, PrijemT10::class)
class T10bKonkurentnoUklanjanjeIBrisanjeTest @Autowired constructor(
  @Value("\${local.server.port}") port: Int,
  private val jdbc: JdbcTemplate,
  private val tx: TransactionTemplate,
  auth: Auth,
  prijem: PrijemClanstva,
  private val objave: PrijemT10,
) {
  private val klijent = T09Klijent(port, jdbc, auth, prijem)

  /** Ana čeka da Marko ukloni Petra. Uspeh obe radnje mora da se vidi i u događajima. */
  @Test
  fun uklanjanjeClanaPreBrisanjaZajednice() {
    val ana = klijent.prijava("Ana")
    val marko = klijent.prijava("Marko")
    val petar = klijent.prijava("Petar")
    val g = klijent.zajednica(ana)
    klijent.clan(g, marko.user, "Administrator")
    klijent.clan(g, petar.user, "Član")
    klijent.poziv(ana.header, g)

    val (uklanjanje, brisanje) = pokreniUzCekanje(
      g, petar.user,
      prvi = { klijent.zahtev("DELETE", "/guilds/$g/members/${petar.user}", marko.header) },
      drugi = { klijent.zahtev("DELETE", "/guilds/$g?confirm=true", ana.header) },
    )

    assertThat(uklanjanje.status).isEqualTo(204)
    assertThat(brisanje.status).isEqualTo(204)
    proveriDaJeZajednicaObrisana(g)
    assertThat(dogadjajiClanstvaIBrisanja(g))
      .containsExactlyInAnyOrder(MemberLeft(g, petar.user, "removed"), GuildDeleted(g))
  }

  /** Kada Ana prva obriše zajednicu, Marko dobija 404 i nema događaja o uklanjanju Petra. */
  @Test
  fun brisanjeZajednicePreUklanjanjaClana() {
    val ana = klijent.prijava("Ana")
    val marko = klijent.prijava("Marko")
    val petar = klijent.prijava("Petar")
    val g = klijent.zajednica(ana)
    klijent.clan(g, marko.user, "Administrator")
    klijent.clan(g, petar.user, "Član")
    klijent.poziv(ana.header, g)

    val (brisanje, uklanjanje) = pokreniUzCekanje(
      g, petar.user,
      prvi = { klijent.zahtev("DELETE", "/guilds/$g?confirm=true", ana.header) },
      drugi = { klijent.zahtev("DELETE", "/guilds/$g/members/${petar.user}", marko.header) },
    )

    assertThat(brisanje.status).isEqualTo(204)
    klijent.problem(uklanjanje, 404, "guild_not_found")
    proveriDaJeZajednicaObrisana(g)
    assertThat(dogadjajiClanstvaIBrisanja(g)).containsExactly(GuildDeleted(g))
  }

  /** Zadržavamo prvi zahtev dok PostgreSQL ne potvrdi da drugi već čeka na njega. */
  private fun pokreniUzCekanje(
    g: UUID,
    clan: UUID,
    prvi: () -> Odgovor,
    drugi: () -> Odgovor,
  ): Pair<Odgovor, Odgovor> = Executors.newFixedThreadPool(2).use { pool ->
    val (prviZahtev, drugiZahtev) = tx.execute {
      // Obe operacije moraju da zaključaju Petra. Tu zaustavljamo prvu dok drži zajednicu.
      jdbc.queryForMap("select user_id from guild.member where guild_id = ? and user_id = ? for update", g, clan)
      val zahtev1 = pool.submit<Odgovor> { prvi() }
      val veza1 = klijent.cekaNa(klijent.mojaVeza())

      // Proveravamo na kom upitu čeka druga veza jer bi i čekanje na člana zadržalo zahtev.
      val zahtev2 = pool.submit<Odgovor> { drugi() }
      val veza2 = klijent.cekaNa(veza1)
      val upit = jdbc.queryForObject("select query from pg_stat_activity where pid = ?", String::class.java, veza2)
      assertThat(upit).describedAs("Upit na kom čeka drugi zahtev").containsIgnoringCase("guild.guild")
      zahtev1 to zahtev2
    }
    // Kraj kontrolne transakcije oslobađa Petra. Rok služi samo da prijavi zastoj.
    prviZahtev.get(15, TimeUnit.SECONDS) to drugiZahtev.get(15, TimeUnit.SECONDS)
  }

  /** Posle brisanja ne sme da ostane ni red bivšeg člana, ni poziv, ni početni kanal. */
  private fun proveriDaJeZajednicaObrisana(g: UUID) {
    for (tabela in listOf("guild", "member", "member_role", "role", "channel", "invite")) {
      val kljuc = if (tabela == "guild") "id" else "guild_id"
      val redovi = jdbc.queryForList("select 1 from guild.$tabela where $kljuc = ?", g)
      assertThat(redovi).describedAs("Preostali redovi u guild.$tabela za $g").isEmpty()
    }
  }

  /** Slušaoci rade asinhrono, pa događaje poredimo bez oslanjanja na redosled isporuke. */
  private fun dogadjajiClanstvaIBrisanja(g: UUID): List<Any> {
    // Klijent čeka završetak svih slušalaca pre nego što vrati događaje članstva.
    val clanstvo = klijent.dogadjaji(g)
    // PrijemT10 beleži i kreiranje početnog kanala tokom pripreme.
    val brisanja = objave.primljeni.filter { it.first == g }.map { it.second }.filterIsInstance<GuildDeleted>()
    return clanstvo + brisanja
  }
}
