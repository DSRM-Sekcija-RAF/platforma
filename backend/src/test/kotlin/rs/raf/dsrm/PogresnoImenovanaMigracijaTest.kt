package rs.raf.dsrm

import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.boot.builder.SpringApplicationBuilder
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName

/**
 * S5 (T01, issue #15): pogrešno imenovana migracija ruši start umesto da je Flyway tiho preskoči.
 * Probni fajl je samo u testnim resursima (db/neispravna-imena) i test ga dodaje uz zajedničke migracije.
 */
class PogresnoImenovanaMigracijaTest {

  @Test
  fun `S5 pogrešno imenovana migracija ruši start`() {
    PostgreSQLContainer(DockerImageName.parse(TestcontainersConfiguration.POSTGRES_IMAGE)).use { postgres ->
      postgres.start()

      assertThatThrownBy {
        SpringApplicationBuilder(PlatformaApplication::class.java)
          .initializers(TestcontainersConfiguration.vezaKa(postgres))
          .run(
            "--server.port=0",
            "--spring.flyway.locations=classpath:db/migration,classpath:db/neispravna-imena",
          )
          .close()
      }
        .describedAs("start sa migracijom V7_lose_ime.sql")
        .hasStackTraceContaining("Invalid versioned migration name format")
        .hasStackTraceContaining("V7_lose_ime.sql")
    }
  }
}
