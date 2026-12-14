package rs.raf.dsrm.message.internal

import org.assertj.core.api.Assertions.assertThat
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.dao.DataIntegrityViolationException
import java.sql.SQLException
import java.util.UUID
import kotlin.test.assertFailsWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DriverManagerDataSource
import rs.raf.dsrm.TestcontainersConfiguration

@SpringBootTest
@Import(TestcontainersConfiguration::class)
class MessageSchemaTest(@Autowired private val jdbc: JdbcTemplate) {

  @Test
  fun s1FreshSchema() {
    assertReadState(jdbc)
  }

  @Test
  fun s1UpgradeAndRestart() {
    TestcontainersConfiguration().postgresContainer().use { pg ->
      pg.start()
      val source = DriverManagerDataSource(pg.jdbcUrl, pg.username, pg.password)
      val db = JdbcTemplate(source)
      Flyway.configure().dataSource(source).target("5").load().migrate()
      db.update("insert into message.channel_state values (gen_random_uuid(), gen_random_uuid(), 1, now())")
      db.update(
        """insert into message.message (id, channel_id, guild_id, seq, author_id, client_id, body)
           select gen_random_uuid(), channel_id, guild_id, 1, gen_random_uuid(), gen_random_uuid(), 'pre V6'
           from message.channel_state""",
      )
      fun message() = db.queryForMap("select * from message.message")
      fun channel() = db.queryForMap("select * from message.channel_state")
      val messageV5 = message()
      val channelV5 = channel()

      fun verifyRestart(flyway: Flyway) {
        assertReadState(db)
        assertThat(db.queryForObject("select count(*) from message.read_state", Long::class.java)).isZero()
        assertThat(flyway.migrate().migrationsExecuted).isZero()
        assertThat(db.queryForObject("select count(*) from flyway_schema_history where version='6' and success", Int::class.java))
          .isOne()
      }

      val v6 = Flyway.configure().dataSource(source).target("6").load()
      assertThat(v6.migrate().migrationsExecuted).isOne()
      verifyRestart(v6)
      assertThat(message()).isEqualTo(messageV5)
      assertThat(channel()).isEqualTo(channelV5)

      // Sve kolone iz V5 moraju ostati sa istim vrednostima, uključujući NULL.
      fun assertV5Data() {
        assertThat(message()).containsAllEntriesOf(messageV5)
        assertThat(channel()).containsAllEntriesOf(channelV5)
      }

      val latest = Flyway.configure().dataSource(source).load()
      latest.migrate()
      verifyRestart(latest)
      assertV5Data()

      // Samo u ovoj bazi simuliramo kasnije proširenje obe tabele, bez nove Flyway migracije.
      db.execute("alter table message.message add column d2_extra text default 'nova'")
      db.execute("alter table message.channel_state add column d2_extra text default 'nova'")
      assertV5Data()
    }
  }

  private fun assertReadState(db: JdbcTemplate) {
    val columns = db.queryForList(
      """select column_name || ':' || udt_name from information_schema.columns
         where table_schema='message' and table_name='read_state' and is_nullable='NO'""",
      String::class.java,
    )
    assertThat(columns).describedAs("message.read_state NOT NULL").contains(
      "user_id:uuid", "channel_id:uuid", "guild_id:uuid", "last_read_seq:int8",
      "created_at:timestamptz", "updated_at:timestamptz",
    )
    val constraints = db.queryForList(
      """select pg_get_constraintdef(oid) from pg_constraint
         where conrelid='message.read_state'::regclass""",
      String::class.java,
    )
    assertThat(constraints).contains(
      "PRIMARY KEY (user_id, channel_id)",
      "FOREIGN KEY (channel_id) REFERENCES message.channel_state(channel_id)",
    )
    assertThat(constraints.filterNotNull().any { it.startsWith("CHECK") && "last_read_seq" in it }).isTrue()
  }

  @ParameterizedTest
  @CsvSource(
    "negative,23514", "duplicate,23505", "unknownChannel,23503",
    "user,23502", "channel,23502", "guild,23502", "seq,23502",
  )
  fun s2InvalidRow(problem: String, state: String) {
    val user = UUID.randomUUID()
    val channel = UUID.randomUUID()
    val guild = UUID.randomUUID()
    jdbc.update("insert into message.channel_state (channel_id, guild_id, last_seq) values (?, ?, 10)", channel, guild)
    val insert = "insert into message.read_state (user_id, channel_id, guild_id, last_read_seq) values (?, ?, ?, ?)"
    jdbc.update(insert, user, channel, guild, 5L)
    fun rows() = jdbc.queryForList("select * from message.read_state where channel_id=? or user_id=?", channel, user)
    val before = rows()
    val error = assertFailsWith<DataIntegrityViolationException> {
      jdbc.update(
        insert,
        when (problem) {
          "duplicate", "unknownChannel" -> user
          "user" -> null
          else -> UUID.randomUUID()
        },
        when (problem) {
          "unknownChannel" -> UUID.randomUUID()
          "channel" -> null
          else -> channel
        },
        guild.takeUnless { problem == "guild" },
        when (problem) {
          "negative" -> -1L
          "seq" -> null
          else -> 6L
        },
      )
    }
    assertThat((error.mostSpecificCause as SQLException).sqlState).isEqualTo(state)
    assertThat(rows()).isEqualTo(before)
  }
}
