package rs.raf.dsrm.guild.internal

import org.assertj.core.api.Assertions.assertThat
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DriverManagerDataSource
import rs.raf.dsrm.TestcontainersConfiguration
import java.sql.SQLException
import java.util.UUID
import kotlin.test.assertFailsWith

class GuildSchemaTest {
  @ParameterizedTest
  @ValueSource(booleans = [false, true])
  fun s1MigracijaIPonovniStart(saV9: Boolean) {
    TestcontainersConfiguration().postgresContainer().use { pg ->
      pg.start()
      val source = DriverManagerDataSource(pg.jdbcUrl, pg.username, pg.password)
      val jdbc = JdbcTemplate(source)
      if (saV9) {
        Flyway.configure().dataSource(source).target("9").load().migrate()
        jdbc.update("insert into users.profile (user_id, display_name) values (?, 'Pre V10')", UUID.randomUUID())
      }
      val profil = if (saV9) jdbc.queryForMap("select * from users.profile") else null
      val flyway = Flyway.configure().dataSource(source).load()
      flyway.migrate()
      assertThat(flyway.migrate().migrationsExecuted).isZero()
      if (saV9) assertThat(jdbc.queryForMap("select * from users.profile")).isEqualTo(profil)
      proveriKljuceve(jdbc)
      proveriObavezneKolone(jdbc)

      val id = UUID.randomUUID()
      val user = UUID.randomUUID()
      jdbc.update("insert into guild.guild (id, name, owner_id) values (?, 'A', ?)", id, user)
      odbijeno("23514") {
        jdbc.update("insert into guild.member (guild_id,user_id,status,joined_at) values (?,?,'other',now())", id, user)
      }
      odbijeno("23514") {
        jdbc.update(
          "insert into guild.channel (id,guild_id,type,name,position) values (?,?,'voice','kanal',0)",
          UUID.randomUUID(), id,
        )
      }
    }
  }

  @Test
  fun s2UlogaIClanMorajuPripadatiIstojZajednici() {
    TestcontainersConfiguration().postgresContainer().use { pg ->
      pg.start()
      val source = DriverManagerDataSource(pg.jdbcUrl, pg.username, pg.password)
      Flyway.configure().dataSource(source).load().migrate()
      val jdbc = JdbcTemplate(source)
      val user = UUID.randomUUID()
      val a = UUID.randomUUID()
      val b = UUID.randomUUID()
      fun zajednica(id: UUID): UUID {
        val role = UUID.randomUUID()
        jdbc.update("insert into guild.guild (id,name,owner_id) values (?, 'Sekcija', ?)", id, user)
        jdbc.update("insert into guild.member (guild_id,user_id,status,joined_at) values (?,?,'active',now())", id, user)
        jdbc.update(
          "insert into guild.role (id,guild_id,name,permissions,is_default) values (?,?,'Član',1,true)", role, id,
        )
        return role
      }
      val domaca = zajednica(a)
      val strana = zajednica(b)
      fun dodeli(clan: UUID, uloga: UUID) {
        jdbc.update("insert into guild.member_role (guild_id,user_id,role_id) values (?,?,?)", a, clan, uloga)
      }
      fun dodele() = jdbc.queryForList("select * from guild.member_role")
      odbijeno("23503") { dodeli(user, strana) }
      odbijeno("23503") { dodeli(UUID.randomUUID(), domaca) }
      assertThat(dodele()).isEmpty()
      dodeli(user, domaca)
      val upisano = dodele()
      assertThat(upisano.single()).containsEntry("role_id", domaca).containsEntry("user_id", user).containsEntry("guild_id", a)
      odbijeno("23505") { dodeli(user, domaca) }
      assertThat(dodele()).isEqualTo(upisano)
    }
  }

  private fun proveriObavezneKolone(jdbc: JdbcTemplate) {
    val obavezne = jdbc.queryForList(
      """select table_name || '.' || column_name from information_schema.columns
         where table_schema = 'guild' and is_nullable = 'NO'""",
      String::class.java,
    )
    assertThat(obavezne).contains(
      "guild.id", "guild.name", "guild.owner_id", "guild.created_at", "guild.updated_at",
      "member.guild_id", "member.user_id", "member.status", "member.joined_at", "member.created_at", "member.updated_at",
      "role.id", "role.guild_id", "role.name", "role.permissions", "role.is_default", "role.created_at",
      "member_role.guild_id", "member_role.user_id", "member_role.role_id", "member_role.created_at",
      "channel.id", "channel.guild_id", "channel.type", "channel.name", "channel.position",
      "channel.created_at", "channel.updated_at",
    )
  }

  private fun proveriKljuceve(jdbc: JdbcTemplate) {
    val kljucevi = jdbc.queryForList(
      """select t.relname || ': ' || pg_get_constraintdef(c.oid)
         from pg_constraint c join pg_class t on t.oid = c.conrelid
         where t.relnamespace = 'guild'::regnamespace and c.contype in ('p','f','u')""",
      String::class.java,
    )
    assertThat(kljucevi).contains(
      "guild: PRIMARY KEY (id)", "role: PRIMARY KEY (id)", "channel: PRIMARY KEY (id)",
      "member: PRIMARY KEY (guild_id, user_id)", "member_role: PRIMARY KEY (guild_id, user_id, role_id)",
      "role: UNIQUE (guild_id, name)", "role: UNIQUE (guild_id, id)",
      "member: FOREIGN KEY (guild_id) REFERENCES guild.guild(id)",
      "role: FOREIGN KEY (guild_id) REFERENCES guild.guild(id)",
      "channel: FOREIGN KEY (guild_id) REFERENCES guild.guild(id)",
      "member_role: FOREIGN KEY (guild_id, user_id) REFERENCES guild.member(guild_id, user_id)",
      "member_role: FOREIGN KEY (guild_id, role_id) REFERENCES guild.role(guild_id, id)",
    )
    assertThat(jdbc.queryForList(
      """select c.conname from pg_constraint c join pg_class t on t.oid = c.confrelid
         where c.connamespace = 'guild'::regnamespace and t.relnamespace <> c.connamespace""",
    )).isEmpty()
    assertThat(jdbc.queryForList(
      """select indexrelid from pg_index where indrelid = 'guild.member'::regclass
         and pg_get_indexdef(indexrelid, 1, false) = 'user_id' and indisvalid""",
    )).isNotEmpty()
  }

  private fun odbijeno(stanje: String, upis: () -> Unit) {
    val greska = assertFailsWith<DataIntegrityViolationException> { upis() }
    assertThat((greska.mostSpecificCause as SQLException).sqlState).isEqualTo(stanje)
  }
}
