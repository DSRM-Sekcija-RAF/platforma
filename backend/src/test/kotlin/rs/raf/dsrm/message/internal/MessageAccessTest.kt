package rs.raf.dsrm.message.internal

import org.assertj.core.api.Assertions.assertThat
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.support.DefaultSingletonBeanRegistry
import org.springframework.context.ApplicationContextInitializer
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.dao.DataAccessException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.modulith.test.ApplicationModuleTest
import org.springframework.test.context.ContextConfiguration
import org.springframework.transaction.support.TransactionTemplate
import rs.raf.dsrm.TestcontainersConfiguration
import java.sql.SQLException
import java.util.UUID
import kotlin.test.assertFailsWith

@ApplicationModuleTest
@ContextConfiguration(initializers = [MessageAccessTest.RestrictedDatabase::class])
class MessageAccessTest {
  class RestrictedDatabase : ApplicationContextInitializer<ConfigurableApplicationContext> {
    override fun initialize(context: ConfigurableApplicationContext) {
      val postgres = TestcontainersConfiguration().postgresContainer()
      val beans = context.beanFactory as DefaultSingletonBeanRegistry
      beans.registerDisposableBean("messagePostgres", postgres::stop)
      postgres.start()
      // Vlasnik pravi tabele pre GRANT-a. Repozitorijumi dobijaju samo prava za message.
      Flyway.configure().dataSource(postgres.jdbcUrl, postgres.username, postgres.password).load().migrate()
      val role = TestcontainersConfiguration.korisnikSamoZaSemu(postgres, "message")
      TestcontainersConfiguration.vezaKa(postgres, role).initialize(context)
    }
  }

  @Test
  fun s16MessageSchemaOnly(
    @Autowired jdbc: JdbcTemplate,
    @Autowired tx: TransactionTemplate,
    @Autowired messages: MessageRepository,
    @Autowired readState: ReadStateRepository,
  ) {
    assertThat(jdbc.queryForObject("select current_user", String::class.java)).isEqualTo("modul_message")
    val denied = assertFailsWith<DataAccessException> { jdbc.execute("select * from users.profile") }
    assertThat((denied.mostSpecificCause as SQLException).sqlState).isEqualTo("42501")

    val channel = UUID.randomUUID()
    val guild = UUID.randomUUID()
    val user = UUID.randomUUID()
    val id = UUID.randomUUID()
    jdbc.update("insert into message.channel_state (channel_id, guild_id, last_seq) values (?, ?, 1)", channel, guild)
    jdbc.update(
      """insert into message.message (id, channel_id, guild_id, seq, author_id, client_id, body)
         values (?, ?, ?, 1, ?, ?, 'Tekst')""",
      id, channel, guild, user, UUID.randomUUID(),
    )
    fun marker() = jdbc.queryForMap("select * from message.read_state where user_id=? and channel_id=?", user, channel)
    fun message() = jdbc.queryForMap("select * from message.message where id=?", id)
    tx.executeWithoutResult {
      assertThat(readState.markRead(user, channel, 0)).isEqualTo(ReadResult.Saved(guild, 0))
      val before = marker()
      assertThat(messages.edit(id, user, "Izmena")?.revision).isEqualTo(1L)
      assertThat(marker()).isEqualTo(before)
      assertThat(messages.delete(id, user)?.revision).isEqualTo(2L)
      assertThat(marker()).isEqualTo(before)
      val deleted = message()
      assertThat(readState.markRead(user, channel, 1)).isEqualTo(ReadResult.Saved(guild, 1))
      assertThat(message()).isEqualTo(deleted)
    }
    assertThat(marker()).containsEntry("last_read_seq", 1L)
    assertThat(message()).containsEntry("revision", 2L).containsEntry("body", "")
  }
}
