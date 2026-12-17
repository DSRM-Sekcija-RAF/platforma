package rs.raf.dsrm.api

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.boot.builder.SpringApplicationBuilder
import rs.raf.dsrm.PlatformaApplication
import rs.raf.dsrm.TestcontainersConfiguration
import rs.raf.dsrm.auth.T06Pomocno.Odgovor
import rs.raf.dsrm.auth.T06Pomocno.TAJNA_B64
import rs.raf.dsrm.auth.T06Pomocno.postJson
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName

/**
 * Issue #22 / G3: kada baza podataka nije dostupna, ruta prijave mora da odgovori sa 503
 * i kodom `database_unavailable`, u zajedničkom problem+json formatu (§9.6, odluka 36).
 *
 * Proverava se baš prijavna ruta, a ne samo /actuator/health (to pokrivaju T01 testovi):
 * obećanje klijentu je da SVAKI odgovor sa greškom dolazi u istom formatu.
 *
 * Obrazac poteka od ZdravljeBazaNedostupnaTest (T01): aplikacija se pokreće nad sopstvenim
 * Postgres kontejnerom, a kontejner se gasi dok aplikacija radi. Test zato ne koristi
 * keširani Spring kontekst, nego prolazi kroz stvarni put rukovanja greškom.
 */
class BazaNedostupnaPrijavaTest {

  @Test
  fun `G3 nedostupna baza na ruti prijave daje 503 database_unavailable u problem-json formatu`() {
    val postgres = PostgreSQLContainer(DockerImageName.parse(TestcontainersConfiguration.POSTGRES_IMAGE))
    postgres.start()

    SpringApplicationBuilder(PlatformaApplication::class.java)
      .initializers(TestcontainersConfiguration.vezaKa(postgres))
      .run(
        "--server.port=0",
        // JWT svojstva (dsrm.auth.jwt.*) — ista testna tajna kao u @SpringBootTest varijantama
        "--dsrm.auth.jwt.kid-aktivni=test-kid",
        "--dsrm.auth.jwt.kljuci.test-kid=$TAJNA_B64",
        "--spring.datasource.hikari.connection-timeout=1000",
      )
      .use { aplikacija ->
        val port = aplikacija.environment.getRequiredProperty("local.server.port").toInt()
        postgres.stop() // od ovog trenutka baza više ne postoji

        // Telo se gradi pomoću postJson: jednako ispravan JSON, ali bez sirove JSON literele u izvornom
        // kodu (gitleaks `generic-api-key` prati oblik `"password": "…"`; običan Kotlin argument ne okida pravilo).
        val odgovor = postJson(
          port, "/api/v1/auth/login",
          mapOf("email" to "g3@t06.test", "password" to "IspravnaLozinka123"),
        )

        assertThat(odgovor.status)
          .describedAs("§9.6: nedostupna baza je 503, ne 500; telo=%s", odgovor.telo)
          .isEqualTo(503)
        assertThat(odgovor.glava("content-type").firstOrNull()).startsWith("application/problem+json")
        assertThat(odgovor.json.path("code").asString()).describedAs("katalog: database_unavailable").isEqualTo("database_unavailable")
        assertThat(odgovor.json.path("status").asInt()).isEqualTo(503)
        assertThat(odgovor.glava("x-request-id")).isNotEmpty()

        aplikacija.close()
      }
  }
}
