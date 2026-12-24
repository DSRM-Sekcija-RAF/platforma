package rs.raf.dsrm

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.flywaydb.core.Flyway
import org.flywaydb.core.api.exception.FlywayValidateException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DriverManagerDataSource
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID

class NadogradnjaSaMainTest {
  @Test
  fun `baza sa main 0110b6d dobija V6 jednom i ponovo se pokrece redovnim putem`(@TempDir stare: Path) {
    // target(8) nad svim skriptama bi uključio i V6 i sakrio problem izdanja #85.
    val skripte = listOf(
      "V1__seme_modula.sql",
      "auth/V2__auth_account_and_session.sql",
      "users/V3__users_profile.sql",
      "file/V4__folder.sql",
      "message/V5__message_channel_state_i_poruka.sql",
      "file/V7__blob_resource.sql",
      "file/V8__folder_item.sql",
    )
    for (ime in skripte) {
      val ulaz = requireNotNull(javaClass.getResourceAsStream("/db/migration/$ime"))
      ulaz.use { Files.copy(it, stare.resolve(ime.substringAfterLast('/'))) }
    }

    TestcontainersConfiguration().postgresContainer().use { pg ->
      pg.start()
      val source = DriverManagerDataSource(pg.jdbcUrl, pg.username, pg.password)
      val jdbc = JdbcTemplate(source)
      Flyway.configure().dataSource(source).locations("filesystem:$stare").load().migrate()
      val kanal = UUID.randomUUID()
      jdbc.update("insert into message.channel_state(channel_id, guild_id, last_seq) values (?, ?, 17)", kanal, UUID.randomUUID())
      val pre = jdbc.queryForMap("select * from message.channel_state where channel_id = ?", kanal)

      assertThatThrownBy { Flyway.configure().dataSource(source).load().migrate() }
        .isInstanceOf(FlywayValidateException::class.java)
        .hasMessageContaining("not applied to database: 6")

      fun start(vararg opcije: String) = SpringApplicationBuilder(PlatformaApplication::class.java)
        .initializers(TestcontainersConfiguration.vezaKa(pg))
        .run("--server.port=0", *opcije)

      fun proveri() {
        assertThat(jdbc.queryForMap("select * from message.channel_state where channel_id = ?", kanal)).isEqualTo(pre)
        assertThat(jdbc.queryForList("select * from message.read_state")).isEmpty()
        val verzije = jdbc.queryForList(
          "select version from flyway_schema_history where success and version is not null order by installed_rank",
          String::class.java,
        )
        assertThat(verzije).startsWith("1", "2", "3", "4", "5", "7", "8", "6", "9", "10", "11", "12", "13")
          .doesNotHaveDuplicates()
      }

      start("--spring.flyway.out-of-order=true").use { proveri() }
      start().use { kontekst ->
        assertThat(kontekst.getBean(Flyway::class.java).configuration.isOutOfOrder).isFalse()
        proveri()
      }
    }
  }
}
