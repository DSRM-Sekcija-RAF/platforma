package rs.raf.dsrm.guild.internal

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.SingleConnectionDataSource
import org.springframework.transaction.support.TransactionTemplate
import rs.raf.dsrm.RegistarDogadjaja
import rs.raf.dsrm.TestcontainersConfiguration
import rs.raf.dsrm.guild.Guild
import rs.raf.dsrm.guild.JoinResult
import rs.raf.dsrm.guild.MemberJoined
import rs.raf.dsrm.guild.MemberLeft
import rs.raf.dsrm.guild.MemberRoleChanged
import rs.raf.primeri.guild.PrijemClanstva
import tools.jackson.databind.json.JsonMapper
import java.util.UUID

/**
 * Test 14 (T09 #26): roadmap traži proveru atomarnosti za svaki trajni događaj. Kao `GuildEventTest` iz T08: događaj
 * je u registru pre commita, a posle poništavanja nema ni promene, ni reda u registru, ni prijema.
 */
@SpringBootTest
@Import(TestcontainersConfiguration::class, PrijemClanstva::class)
class ClanstvoAtomarnostTest @Autowired constructor(
  private val guild: Guild,
  private val jdbc: JdbcTemplate,
  private val tx: TransactionTemplate,
  private val prijem: PrijemClanstva,
  private val json: JsonMapper,
) {
  @Test
  fun t14UlazakSePonistavaZajednoSaDogadjajem() {
    val (vlasnik, g) = zajednica()
    val code = "atomarnost-${UUID.randomUUID()}"
    jdbc.update("insert into guild.invite (code, guild_id, created_by) values (?, ?, ?)", code, g, vlasnik)
    val clan = UUID.randomUUID()

    val pre = stanje()
    tx.executeWithoutResult { status ->
      assertThat(guild.join(clan, code)).isEqualTo(JoinResult(g, "Član", created = true))
      proveriClanstvo(g, clan, "active", "Član")
      proveriObjavu(MemberJoined(g, clan))
      status.setRollbackOnly()
    }
    assertThat(stanje()).isEqualTo(pre)
  }

  @Test
  fun t14NapustanjeSePonistavaZajednoSaDogadjajem() {
    val (_, g) = zajednica()
    val clan = UUID.randomUUID()
    dodajClana(g, clan)

    val pre = stanje()
    tx.executeWithoutResult { status ->
      guild.leave(clan, g)
      proveriClanstvo(g, clan, "left", null)
      proveriObjavu(MemberLeft(g, clan, "left"))
      status.setRollbackOnly()
    }
    assertThat(stanje()).isEqualTo(pre)
  }

  @Test
  fun t14PromenaUlogeSePonistavaZajednoSaDogadjajem() {
    val (vlasnik, g) = zajednica()
    val clan = UUID.randomUUID()
    dodajClana(g, clan)

    val pre = stanje()
    tx.executeWithoutResult { status ->
      assertThat(guild.changeRole(vlasnik, g, clan, "Administrator")).isEqualTo("Administrator")
      proveriClanstvo(g, clan, "active", "Administrator")
      proveriObjavu(MemberRoleChanged(g, clan))
      status.setRollbackOnly()
    }
    assertThat(stanje()).isEqualTo(pre)
  }

  private fun zajednica(): Pair<UUID, UUID> {
    val vlasnik = UUID.randomUUID()
    return vlasnik to tx.execute { guild.create(vlasnik, "Sekcija") }.guildId
  }

  private fun dodajClana(g: UUID, userId: UUID) {
    jdbc.update("insert into guild.member (guild_id, user_id, status, joined_at) values (?, ?, 'active', now())", g, userId)
    jdbc.update(
      "insert into guild.member_role (guild_id, user_id, role_id) select guild_id, ?, id from guild.role where guild_id = ? and name = 'Član'",
      userId, g,
    )
  }

  private fun proveriClanstvo(g: UUID, clan: UUID, status: String, uloga: String?) {
    val red = jdbc.queryForMap(
      """select m.status, r.name from guild.member m
         left join guild.member_role mr using (guild_id, user_id)
         left join guild.role r on r.guild_id = mr.guild_id and r.id = mr.role_id
         where m.guild_id = ? and m.user_id = ?""",
      g, clan,
    )
    assertThat(red["status"]).isEqualTo(status)
    assertThat(red["name"]).isEqualTo(uloga)
  }

  private fun proveriObjavu(ocekivano: Any) {
    val red = RegistarDogadjaja.redovi(jdbc).single()
    assertThat(red.tipDogadjaja).isEqualTo(ocekivano.javaClass.name)
    assertThat(json.readValue(red.dogadjaj, ocekivano.javaClass)).isEqualTo(ocekivano)
    jdbc.dataSource!!.connection.use { veza ->
      val druga = JdbcTemplate(SingleConnectionDataSource(veza, true))
      assertThat(RegistarDogadjaja.redovi(druga)).isEmpty()
    }
  }

  private fun stanje(): List<Any> {
    RegistarDogadjaja.sacekajDaNestanu(jdbc)
    val tabele = listOf("guild", "role", "member", "member_role", "channel", "invite")
    return tabele.map { jdbc.queryForList("select * from guild.$it").toSet() } +
      listOf(RegistarDogadjaja.redovi(jdbc), prijem.usli.toList(), prijem.izasli.toList(), prijem.promenjeni.toList())
  }
}
