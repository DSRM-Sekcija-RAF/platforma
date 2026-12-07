package rs.raf.dsrm

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

/**
 * S3 (T01, issue #15): provera zdravlja kad je baza dostupna (§3.5).
 * Očekivano: 200, ukupno UP, baza UP, bez detalja (verzija baze, poruke grešaka).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration::class)
class ZdravljeBazaDostupnaTest(@Value("\${local.server.port}") private val port: Int) {

  @Test
  fun `S3 health javlja UP i da baza radi kad je baza dostupna`() {
    val odgovor = HttpClient.newHttpClient().send(
      HttpRequest.newBuilder(URI.create("http://localhost:$port/actuator/health")).GET().build(),
      HttpResponse.BodyHandlers.ofString(),
    )

    assertThat(odgovor.statusCode()).describedAs("HTTP status").isEqualTo(200)

    val telo = JsonMapper.builder().build().readTree(odgovor.body())
    assertThat(telo.path("status").asString()).describedAs("ukupni status").isEqualTo("UP")

    val baza = telo.path("components").path("db")
    assertThat(baza.path("status").asString())
      .describedAs("status baze u odgovoru: %s", odgovor.body())
      .isEqualTo("UP")
    assertThat(baza.has("details"))
      .describedAs("detalji baze se ne prikazuju: %s", odgovor.body())
      .isFalse()
  }
}
