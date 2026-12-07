package rs.raf.dsrm

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.boot.builder.SpringApplicationBuilder
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * S4 (T01, issue #15): provera zdravlja razlikuje nedostupnu bazu od dostupne (§3.5).
 * Test ima sopstveni kontejner i gasi ga dok aplikacija radi.
 * Očekivano: 503, ukupno DOWN, baza DOWN, bez detalja; aplikacija i dalje odgovara.
 */
class ZdravljeBazaNedostupnaTest {

  @Test
  fun `S4 health javlja DOWN i da baza ne radi kad baza nestane`() {
    val postgres = PostgreSQLContainer(DockerImageName.parse(TestcontainersConfiguration.POSTGRES_IMAGE))
    postgres.start()

    // Argumenti komandne linije imaju prednost nad promenljivama okruženja (npr. SPRING_DATASOURCE_URL,
    // SPRING_FLYWAY_URL), pa i aplikacija i Flyway sigurno koriste kontejner koji test gasi.
    SpringApplicationBuilder(PlatformaApplication::class.java)
      .run(
        "--spring.datasource.url=${postgres.jdbcUrl}",
        "--spring.datasource.username=${postgres.username}",
        "--spring.datasource.password=${postgres.password}",
        "--spring.flyway.url=${postgres.jdbcUrl}",
        "--spring.flyway.user=${postgres.username}",
        "--spring.flyway.password=${postgres.password}",
        "--server.port=0",
        // Samo za test: bez ovoga provera baze čeka podrazumevanih 30 s na konekciju.
        "--spring.datasource.hikari.connection-timeout=2000",
      )
      .use { aplikacija ->
        val port = aplikacija.environment.getRequiredProperty("local.server.port").toInt()

        val pre = zdravlje(port)
        assertThat(pre.statusCode()).describedAs("pre gašenja baze: %s", pre.body()).isEqualTo(200)

        postgres.stop()

        val posle = zdravlje(port)
        assertThat(posle.statusCode()).describedAs("HTTP status: %s", posle.body()).isEqualTo(503)

        val telo = JsonMapper.builder().build().readTree(posle.body())
        assertThat(telo.path("status").asString()).describedAs("ukupni status").isEqualTo("DOWN")

        val baza = telo.path("components").path("db")
        assertThat(baza.path("status").asString())
          .describedAs("status baze u odgovoru: %s", posle.body())
          .isEqualTo("DOWN")
        assertThat(baza.has("details"))
          .describedAs("detalji baze se ne prikazuju: %s", posle.body())
          .isFalse()

        assertThat(aplikacija.isActive).describedAs("aplikacija i dalje radi").isTrue()
      }
  }

  private fun zdravlje(port: Int): HttpResponse<String> =
    HttpClient.newHttpClient().send(
      HttpRequest.newBuilder(URI.create("http://localhost:$port/actuator/health"))
        .timeout(Duration.ofSeconds(20))
        .GET()
        .build(),
      HttpResponse.BodyHandlers.ofString(),
    )
}
