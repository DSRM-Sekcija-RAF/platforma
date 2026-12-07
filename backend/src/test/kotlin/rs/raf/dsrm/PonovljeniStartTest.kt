package rs.raf.dsrm

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.jdbc.core.JdbcTemplate
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName

/**
 * S2 (T01, issue #15): ponovljeni start nad istom bazom čuva podatke.
 * Test ima sopstveni kontejner da bi ista baza preživela gašenje i ponovni start aplikacije.
 * Probna tabela postoji samo u ovoj test bazi; nije deo migracija.
 */
class PonovljeniStartTest {

  @Test
  fun `S2 ponovljeni start nad istom bazom čuva podatke i ne ponavlja V1`() {
    PostgreSQLContainer(DockerImageName.parse(TestcontainersConfiguration.POSTGRES_IMAGE)).use { postgres ->
      postgres.start()

      pokreni(postgres).use { prviStart ->
        val jdbc = prviStart.getBean(JdbcTemplate::class.java)
        jdbc.execute("create table public.t01_restart_proba (vrednost text not null)")
        jdbc.update("insert into public.t01_restart_proba (vrednost) values (?)", PROBNA_VREDNOST)
      }

      pokreni(postgres).use { drugiStart ->
        val jdbc = drugiStart.getBean(JdbcTemplate::class.java)

        val tabela = jdbc.queryForObject(
          "select to_regclass('public.t01_restart_proba')::text",
          String::class.java,
        )
        assertThat(tabela)
          .describedAs("probna tabela posle ponovnog starta")
          .isEqualTo("t01_restart_proba")

        val vrednosti = jdbc.queryForList(
          "select vrednost from public.t01_restart_proba",
          String::class.java,
        )
        assertThat(vrednosti)
          .describedAs("podaci upisani pre ponovnog starta")
          .containsExactly(PROBNA_VREDNOST)

        val primeneV1 = jdbc.queryForObject(
          "select count(*) from flyway_schema_history where version = '1' and success",
          Int::class.java,
        )
        assertThat(primeneV1)
          .describedAs("uspešne primene migracije V1 posle dva starta")
          .isEqualTo(1)
      }
    }
  }

  // Veza ka kontejneru ovog testa ide kroz TestcontainersConfiguration.vezaKa,
  // pa je podešavanja iz okruženja ne mogu preusmeriti na drugu bazu.
  private fun pokreni(postgres: PostgreSQLContainer): ConfigurableApplicationContext =
    SpringApplicationBuilder(PlatformaApplication::class.java)
      .initializers(TestcontainersConfiguration.vezaKa(postgres))
      .run("--server.port=0")

  private companion object {
    const val PROBNA_VREDNOST = "upisano pre ponovnog starta"
  }
}
