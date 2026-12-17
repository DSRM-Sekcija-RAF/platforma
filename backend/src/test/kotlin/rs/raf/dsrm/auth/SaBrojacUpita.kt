package rs.raf.dsrm.auth

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import org.springframework.jdbc.datasource.DriverManagerDataSource
import org.testcontainers.postgresql.PostgreSQLContainer

/**
 * Testni kontekst u kome sva čitanja i pisanja aplikacije prolaze kroz brojač upita:
 * @Primary DataSource umotava vezu ka istom Testcontainers Postgres-u kroz [BrojacUpita],
 * pa i JdbcTemplate, Flyway i transakcije idu kroz brojač.
 *
 * Upotreba u testu: [BrojacUpita.reset] pre akcije koja se meri, [BrojacUpita.broj] posle nje.
 */
@TestConfiguration(proxyBeanMethods = false)
class SaBrojacUpita {

  @Bean
  @Primary
  fun brojacUpita(postgres: PostgreSQLContainer): BrojacUpita {
    val sirovi = DriverManagerDataSource().apply {
      setDriverClassName("org.postgresql.Driver")
      url = postgres.jdbcUrl
      username = postgres.username
      password = postgres.password
    }
    return BrojacUpita(sirovi)
  }
}
