package rs.raf.dsrm.guild.internal

import org.assertj.core.api.Assertions.assertThat
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.support.DefaultSingletonBeanRegistry
import org.springframework.context.ApplicationContextInitializer
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.context.annotation.Import
import org.springframework.dao.DataAccessException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.modulith.test.ApplicationModuleTest
import org.springframework.test.context.ContextConfiguration
import org.springframework.transaction.support.TransactionTemplate
import rs.raf.dsrm.RegistarDogadjaja
import rs.raf.dsrm.TestcontainersConfiguration
import rs.raf.dsrm.guild.Guild
import rs.raf.dsrm.guild.GuildPage
import rs.raf.dsrm.guild.GuildSummary
import rs.raf.dsrm.guild.Permission
import rs.raf.primeri.guild.PotvrdaKanala
import java.sql.SQLException
import java.util.UUID
import kotlin.test.assertFailsWith

@ApplicationModuleTest
@ContextConfiguration(initializers = [GuildAccessTest.OgranicenaBaza::class])
@Import(PotvrdaKanala::class)
class GuildAccessTest {
  class OgranicenaBaza : ApplicationContextInitializer<ConfigurableApplicationContext> {
    override fun initialize(context: ConfigurableApplicationContext) {
      val pg = TestcontainersConfiguration().postgresContainer()
      val beans = context.beanFactory as DefaultSingletonBeanRegistry
      beans.registerDisposableBean("guildPostgres", pg::stop)
      pg.start()
      Flyway.configure().dataSource(pg.jdbcUrl, pg.username, pg.password).load().migrate()
      val uloga = TestcontainersConfiguration.korisnikSamoZaSemu(pg, "guild")
      TestcontainersConfiguration.vezaKa(pg, uloga).initialize(context)
    }
  }

  @Test
  fun s9SamoGuildIRegistar(
    @Autowired guild: Guild,
    @Autowired jdbc: JdbcTemplate,
    @Autowired tx: TransactionTemplate,
    @Autowired potvrda: PotvrdaKanala,
  ) {
    assertThat(jdbc.queryForObject("select current_user", String::class.java)).isEqualTo("modul_guild")
    for (tabela in listOf("auth.session", "users.profile")) {
      val greska = assertFailsWith<DataAccessException> { jdbc.execute("select * from $tabela") }
      assertThat((greska.mostSpecificCause as SQLException).sqlState).isEqualTo("42501")
    }

    val owner = UUID.randomUUID()
    val created = tx.execute {
      val nova = guild.create(owner, "Sekcija")
      assertThat(RegistarDogadjaja.redovi(jdbc).filter {
        it.slusalac.contains(PotvrdaKanala::class.java.name) && it.dogadjaj.contains(nova.channelId.toString())
      }).hasSize(1)
      nova
    }
    RegistarDogadjaja.sacekajDaNestanu(jdbc)
    assertThat(potvrda.kanali).containsExactly(created.channelId)
    assertThat(jdbc.queryForMap("select * from guild.guild where id = ?", created.guildId))
      .containsEntry("owner_id", owner).containsEntry("name", "Sekcija")
    assertThat(guild.list(owner, before = null, limit = 20))
      .isEqualTo(GuildPage(listOf(GuildSummary(created.guildId, "Sekcija")), nextBefore = null))
    assertThat(guild.resolve(owner, created.guildId, Permission.READ)).isTrue()
    assertThat(tx.execute { guild.resolveForWrite(owner, created.guildId, Permission.CHANNEL_CREATE) }).isTrue()
  }
}
