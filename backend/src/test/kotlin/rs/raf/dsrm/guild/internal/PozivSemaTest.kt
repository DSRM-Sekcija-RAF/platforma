package rs.raf.dsrm.guild.internal

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import rs.raf.dsrm.TestcontainersConfiguration
import rs.raf.primeri.guild.PrijemClanstva
import java.util.UUID

/**
 * Test 21 (T09, #26): pozivi zajednice nestaju sa njom (`ON DELETE CASCADE` na `guild.invite.guild_id`), pa
 * brisanje zajednice iz T10 ne mora da zna za tabelu poziva. Isti kontekst kao `ClanstvoAtomarnostTest`.
 */
@SpringBootTest
@Import(TestcontainersConfiguration::class, PrijemClanstva::class)
class PozivSemaTest @Autowired constructor(private val jdbc: JdbcTemplate) {

  @Test
  fun t21BrisanjeZajedniceBriseSamoNjenePozive() {
    val autor = UUID.randomUUID()
    val (brisana, ostaje) = listOf(UUID.randomUUID(), UUID.randomUUID())
    for (g in listOf(brisana, ostaje)) {
      jdbc.update("insert into guild.guild (id, name, owner_id) values (?, 'Sekcija', ?)", g, autor)
      jdbc.update("insert into guild.invite (code, guild_id, created_by) values (?, ?, ?)", "aktivan-$g", g, autor)
      jdbc.update(
        "insert into guild.invite (code, guild_id, created_by, revoked_at) values (?, ?, ?, now())", "opozvan-$g", g, autor,
      )
    }
    val pozivi = { g: UUID -> jdbc.queryForList("select * from guild.invite where guild_id = ?", g).toSet() }
    val tudji = pozivi(ostaje)
    assertThat(tudji).hasSize(2)

    assertThat(jdbc.update("delete from guild.guild where id = ?", brisana)).isEqualTo(1)

    assertThat(pozivi(brisana)).isEmpty()
    assertThat(pozivi(ostaje)).isEqualTo(tudji)
  }
}
