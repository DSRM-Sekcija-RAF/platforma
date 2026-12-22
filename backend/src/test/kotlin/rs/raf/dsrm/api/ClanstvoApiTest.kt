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
import rs.raf.dsrm.guild.MemberLeft
import rs.raf.dsrm.guild.MemberRoleChanged
import rs.raf.primeri.guild.PrijemClanstva
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Uloge, napuštanje, uklanjanje i tuđi profil (T09 #26, grupa A: bez tabele poziva). Brojevi testova prate
 * spisak dogovoren uz #26; izvori su §7.1, §7.2, §8.2, §9 i dopune ugovora iz odeljka T09 u `backend/README.md`.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = [SVOJSTVO_KID, SVOJSTVO_TAJNA])
@Import(TestcontainersConfiguration::class, PrijemClanstva::class)
class ClanstvoApiTest @Autowired constructor(
  @Value("\${local.server.port}") port: Int,
  private val jdbc: JdbcTemplate,
  private val tx: TransactionTemplate,
  auth: Auth,
  prijem: PrijemClanstva,
) {
  private val k = T09Klijent(port, jdbc, auth, prijem)

  @Test
  fun t6PromenaUlogeMenjaJednuUloguIOdmahMenjaPrava() {
    val vlasnik = k.prijava()
    val marko = k.prijava()
    val iva = k.prijava()
    val g = k.zajednica(vlasnik)
    k.clan(g, marko.user, "Član")
    k.clan(g, iva.user, "Član")
    val putanja = "/guilds/$g/members/${marko.user}/role"

    val unapredjen = k.zahtev("PUT", putanja, vlasnik.header, """{"role":"Administrator"}""")
    k.uspeh(unapredjen, 200, "user_id" to marko.user, "role" to "Administrator")
    assertThat(k.uloge(g, marko.user)).containsExactly("Administrator")
    assertThat(k.dogadjaji(g)).containsExactly(MemberRoleChanged(g, marko.user))

    // Ista uloga ponovo: isti odgovor, bez upisa i događaja (T09, #26).
    val pre = k.stanje()
    val ponovo = k.zahtev("PUT", putanja, vlasnik.header, """{"role":"Administrator"}""")
    k.uspeh(ponovo, 200, "user_id" to marko.user, "role" to "Administrator")
    assertThat(k.stanje()).isEqualTo(pre)

    val vracen = k.zahtev("PUT", putanja, vlasnik.header, """{"role":"Član"}""")
    k.uspeh(vracen, 200, "user_id" to marko.user, "role" to "Član")
    assertThat(k.uloge(g, marko.user)).containsExactly("Član")
    assertThat(k.dogadjaji(g)).containsExactly(MemberRoleChanged(g, marko.user), MemberRoleChanged(g, marko.user))

    // Prava se čitaju posle brave, pa vraćen Član odmah gubi member.manage (§7.2).
    k.problem(k.zahtev("DELETE", "/guilds/$g/members/${iva.user}", marko.header), 403, "forbidden")
    assertThat(k.status(g, iva.user)).isEqualTo("active")
    assertThat(k.uloge(g, iva.user)).containsExactly("Član")
  }

  @Test
  fun t7NapustanjeOstavljaRedLeftIDruguZajednicu() {
    val clan = k.prijava()
    val prva = k.zajednica(k.prijava())
    val druga = k.zajednica(k.prijava())
    k.clan(prva, clan.user, "Član")
    k.clan(druga, clan.user, "Član")
    val uDrugoj = jdbc.queryForList("select * from guild.member where guild_id = ? and user_id = ?", druga, clan.user)

    val o = k.zahtev("DELETE", "/guilds/$prva/members/me", clan.header)
    assertThat(o.status).isEqualTo(204)
    assertThat(o.telo).isEmpty()
    assertThat(k.status(prva, clan.user)).isEqualTo("left")
    assertThat(k.uloge(prva, clan.user)).isEmpty()
    assertThat(jdbc.queryForList("select * from guild.member where guild_id = ? and user_id = ?", druga, clan.user))
      .isEqualTo(uDrugoj)
    assertThat(k.uloge(druga, clan.user)).containsExactly("Član")
    assertThat(k.dogadjaji(prva)).containsExactly(MemberLeft(prva, clan.user, "left"))

    val pre = k.stanje()
    k.problem(k.zahtev("DELETE", "/guilds/$prva/members/me", clan.header), 403, "forbidden")
    assertThat(k.stanje()).isEqualTo(pre)
  }

  @Test
  fun t8VlasnikNeMozeDaNapusti() {
    val vlasnik = k.prijava()
    val g = k.zajednica(vlasnik)

    val pre = k.stanje()
    k.problem(k.zahtev("DELETE", "/guilds/$g/members/me", vlasnik.header), 409, "owner_cannot_leave")
    assertThat(k.stanje()).isEqualTo(pre)
  }

  @Test
  fun t9DvaIstovremenaNapustanjaDajuJedanDogadjaj() {
    val clan = k.prijava()
    val g = k.zajednica(k.prijava())
    k.clan(g, clan.user, "Član")
    fun izlazak() = k.zahtev("DELETE", "/guilds/$g/members/me", clan.header)

    Executors.newFixedThreadPool(2).use { pool ->
      val (prvi, drugi) = tx.execute {
        // Prvi izlazak drži red člana (FOR UPDATE) i staje na brisanju uloge. Drugi mora da čeka taj red (§7.2).
        jdbc.execute("lock table guild.member_role in share mode")
        val prvi = pool.submit<Odgovor> { izlazak() }
        val prviHttp = k.cekaNa(k.mojaVeza())
        val drugi = pool.submit<Odgovor> { izlazak() }
        k.cekaNa(prviHttp)
        assertThat(prvi.isDone).isFalse()
        assertThat(drugi.isDone).isFalse()
        prvi to drugi
      }
      assertThat(prvi.get(15, TimeUnit.SECONDS).status).isEqualTo(204)
      k.problem(drugi.get(15, TimeUnit.SECONDS), 403, "forbidden")
    }
    assertThat(k.status(g, clan.user)).isEqualTo("left")
    assertThat(k.uloge(g, clan.user)).isEmpty()
    assertThat(k.dogadjaji(g)).containsExactly(MemberLeft(g, clan.user, "left"))
  }

  @Test
  fun t10AdministratorUklanjaClana() {
    val vlasnik = k.prijava()
    val admin = k.prijava()
    val clan = k.prijava()
    val g = k.zajednica(vlasnik)
    k.clan(g, admin.user, "Administrator")
    k.clan(g, clan.user, "Član")

    val o = k.zahtev("DELETE", "/guilds/$g/members/${clan.user}", admin.header)
    assertThat(o.status).isEqualTo(204)
    assertThat(o.telo).isEmpty()
    assertThat(k.status(g, clan.user)).isEqualTo("left")
    assertThat(k.uloge(g, clan.user)).isEmpty()
    assertThat(k.dogadjaji(g)).containsExactly(MemberLeft(g, clan.user, "removed"))
  }

  @Test
  fun t11AdministratorNeUklanjaAdministratora() {
    val vlasnik = k.prijava()
    val prvi = k.prijava()
    val drugi = k.prijava()
    val g = k.zajednica(vlasnik)
    k.clan(g, prvi.user, "Administrator")
    k.clan(g, drugi.user, "Administrator")

    val pre = k.stanje()
    k.problem(k.zahtev("DELETE", "/guilds/$g/members/${drugi.user}", prvi.header), 403, "forbidden")
    assertThat(k.stanje()).isEqualTo(pre)
  }

  @Test
  fun t12ProfilSamoUzZajednickoAktivnoClanstvo() {
    val marko = k.prijava("Marko")
    val iva = k.prijava("Iva")
    val vlasnik = k.prijava()
    val prva = k.zajednica(vlasnik)
    k.clan(prva, marko.user, "Član")
    k.clan(prva, iva.user, "Član")
    val profil = "/users/${iva.user}"

    k.uspeh(k.zahtev("GET", profil, marko.header), 200, "user_id" to iva.user, "display_name" to "Iva")

    // Iva izlazi iz jedine zajedničke zajednice.
    jdbc.update("update guild.member set status = 'left' where guild_id = ? and user_id = ?", prva, iva.user)
    jdbc.update("delete from guild.member_role where guild_id = ? and user_id = ?", prva, iva.user)
    k.problem(k.zahtev("GET", profil, marko.header), 403, "forbidden")

    // U drugoj je Iva aktivna, a Marko left. Svako je aktivan u nekoj zajedničkoj zajednici, ali ne u istoj (§7.1).
    val druga = k.zajednica(vlasnik)
    k.clan(druga, iva.user, "Član")
    k.clan(druga, marko.user, uloga = null, status = "left")
    k.problem(k.zahtev("GET", profil, marko.header), 403, "forbidden")
  }

  @Test
  fun t17AdministratorNeUnapredjujeClana() {
    val vlasnik = k.prijava()
    val admin = k.prijava()
    val clan = k.prijava()
    val g = k.zajednica(vlasnik)
    k.clan(g, admin.user, "Administrator")
    k.clan(g, clan.user, "Član")

    val pre = k.stanje()
    val o = k.zahtev("PUT", "/guilds/$g/members/${clan.user}/role", admin.header, """{"role":"Administrator"}""")
    k.problem(o, 403, "forbidden")
    assertThat(k.stanje()).isEqualTo(pre)
  }

  @Test
  fun administratorNeMozeDaSpustiVlasnikaIliDrugogAdministratoraNaClana() {
    val vlasnik = k.prijava()
    val admin = k.prijava()
    val drugi = k.prijava()
    val g = k.zajednica(vlasnik)
    k.clan(g, admin.user, "Administrator")
    k.clan(g, drugi.user, "Administrator")

    val pre = k.stanje()
    for (cilj in listOf(vlasnik, drugi)) {
      val o = k.zahtev("PUT", "/guilds/$g/members/${cilj.user}/role", admin.header, """{"role":"Član"}""")
      k.problem(o, 403, "forbidden")
      assertThat(k.stanje()).isEqualTo(pre)
    }
  }

  @Test
  fun t22RuteClanstvaTrazePrijavu() {
    val pre = k.stanje()
    val g = UUID.randomUUID()
    val u = UUID.randomUUID()
    for ((metod, putanja, telo) in listOf(
      Triple("PUT", "/guilds/$g/members/$u/role", """{"role":"Član"}"""),
      Triple("DELETE", "/guilds/$g/members/$u", null),
      Triple("DELETE", "/guilds/$g/members/me", null),
      Triple("GET", "/users/$u", null),
    )) {
      k.problem(k.zahtev(metod, putanja, header = null, telo = telo), 401, "unauthenticated")
    }
    assertThat(k.stanje()).isEqualTo(pre)
  }
}
