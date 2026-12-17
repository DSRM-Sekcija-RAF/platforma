package rs.raf.dsrm.guild.internal

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import rs.raf.dsrm.TestcontainersConfiguration
import rs.raf.dsrm.guild.Guild
import java.util.UUID

@SpringBootTest
@Import(TestcontainersConfiguration::class)
class GuildCreationTest @Autowired constructor(
  private val guild: Guild,
  private val jdbc: JdbcTemplate,
  private val tx: TransactionTemplate,
) {
  @Test
  fun s3VlasnikUlogeIPocetniKanal() {
    val owner = UUID.randomUUID()
    val created = tx.execute { guild.create(owner, "Sekcija") }
    val id = created.guildId
    val zajednica = jdbc.queryForMap("select * from guild.guild where id = ?", id)
    assertThat(zajednica).containsEntry("name", "Sekcija").containsEntry("owner_id", owner)
    val clan = jdbc.queryForMap("select * from guild.member where guild_id = ?", id)
    assertThat(clan).containsEntry("user_id", owner).containsEntry("status", "active")
    assertThat(clan["joined_at"]).isNotNull()
    val kanal = jdbc.queryForMap("select * from guild.channel where guild_id = ?", id)
    assertThat(kanal).containsEntry("id", created.channelId).containsEntry("type", "text")
      .containsEntry("name", "opšte").containsEntry("position", 0)

    val uloge = jdbc.queryForList("select * from guild.role where guild_id = ?", id)
    val ocekivane = mapOf("Vlasnik" to Role.OWNER, "Administrator" to Role.ADMINISTRATOR, "Član" to Role.MEMBER)
    assertThat(uloge.map { it["name"] }).containsExactlyInAnyOrderElementsOf(ocekivane.keys)
    for (uloga in uloge) {
      val role = ocekivane.getValue(uloga["name"] as String)
      assertThat(uloga).containsEntry("permissions", RolePolicy.permissionsOf(role))
        .containsEntry("is_default", role == Role.MEMBER)
    }
    val dodela = jdbc.queryForMap("select * from guild.member_role where guild_id = ?", id)
    val vlasnik = uloge.single { it["name"] == "Vlasnik" }
    assertThat(dodela).containsEntry("user_id", owner).containsEntry("role_id", vlasnik["id"])

    val redovi = listOf(zajednica, clan, kanal, dodela) + uloge
    assertThat(redovi).hasSize(7)
    redovi.forEach { assertThat(it["created_at"]).isNotNull() }
    listOf(zajednica, clan, kanal).forEach { assertThat(it["updated_at"]).isNotNull() }
    val ids = (listOf(zajednica, kanal) + uloge).map { it["id"] as UUID }
    assertThat(ids).doesNotHaveDuplicates().allMatch { it.version() == 7 && it.variant() == 2 }
  }
}
