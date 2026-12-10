package rs.raf.dsrm

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate

/**
 * S1 (T01, issue #15): na praznoj bazi nastaju šeme.
 * Testcontainers za svaki novi kontekst podiže nov, prazan PostgreSQL 18.
 */
@SpringBootTest
@Import(TestcontainersConfiguration::class)
class PokretanjeNaPraznojBaziTest(@Autowired private val jdbc: JdbcTemplate) {

  @Test
  fun `S1 aplikacija na praznoj bazi pravi šeme modula i V1 primenjuje jednom`() {
    val seme = jdbc.queryForList(
      "select schema_name from information_schema.schemata",
      String::class.java,
    )
    assertThat(seme)
      .describedAs("šeme modula iz §3.3")
      .contains("auth", "users", "guild", "message", "file", "platform")

    val primeneV1 = jdbc.queryForObject(
      "select count(*) from flyway_schema_history where version = '1' and success",
      Int::class.java,
    )
    assertThat(primeneV1)
      .describedAs("uspešne primene migracije V1")
      .isEqualTo(1)
  }
}
