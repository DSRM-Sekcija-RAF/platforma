package rs.raf.dsrm.arhitektura

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.context.ApplicationContextInitializer
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.jdbc.core.JdbcTemplate
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName
import rs.raf.dsrm.PlatformaApplication
import rs.raf.dsrm.TestcontainersConfiguration

/**
 * Modul samo u svojoj šemi (MVP_arhitektura §4.2 pravilo 2, §10.1): aplikacija radi sa korisnikom baze
 * koji ima prava samo na šemu `auth` i na tabelu događaja `platform.event_publication` (odluka 62).
 * Svoju šemu čita i piše, a tuđu (`users`) baza odbija.
 * Kad nastane prvi modul, njegov `@ApplicationModuleTest` koristi iste pomoćne funkcije.
 */
class PristupSemiTest {

  @Test
  fun `A5 korisnik baze sa pravima samo na auth ne moze u users`() {
    PostgreSQLContainer(DockerImageName.parse(TestcontainersConfiguration.POSTGRES_IMAGE)).use { postgres ->
      postgres.start()
      // Migracije primenjuje vlasnik baze; korisnik šeme dobija prava na tabele koje tada postoje.
      pokreni(TestcontainersConfiguration.vezaKa(postgres)).close()
      val kredencijali = TestcontainersConfiguration.korisnikSamoZaSemu(postgres, "auth")

      pokreni(TestcontainersConfiguration.vezaKa(postgres, kredencijali)).use { aplikacija ->
        val jdbc = aplikacija.getBean(JdbcTemplate::class.java)

        assertThat(jdbc.queryForObject("select current_user", String::class.java)).isEqualTo("modul_auth")
        assertThat(jdbc.queryForObject("select count(*) from auth.account", Int::class.java)).isZero()
        jdbc.update(
          "insert into auth.account (id, email, password_hash) values (gen_random_uuid(), 'a@primer.rs', 'h')",
        )
        assertThat(jdbc.queryForObject("select count(*) from auth.account", Int::class.java)).isOne()

        assertThatThrownBy { jdbc.queryForObject("select count(*) from users.profile", Int::class.java) }
          .describedAs("čitanje tuđe šeme")
          .hasStackTraceContaining("permission denied for schema users")
        assertThatThrownBy {
          jdbc.update("insert into users.profile (user_id, display_name) values (gen_random_uuid(), 'Ana')")
        }
          .describedAs("upis u tuđu šemu")
          .hasStackTraceContaining("permission denied for schema users")
      }
    }
  }

  private fun pokreni(veza: ApplicationContextInitializer<ConfigurableApplicationContext>) =
    SpringApplicationBuilder(PlatformaApplication::class.java)
      .initializers(veza)
      .run("--server.port=0")
}
