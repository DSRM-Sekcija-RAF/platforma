package rs.raf.dsrm

import org.springframework.boot.flyway.autoconfigure.FlywayConnectionDetails
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.ApplicationContextInitializer
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.context.annotation.Bean
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName

@TestConfiguration(proxyBeanMethods = false)
class TestcontainersConfiguration {

  @Bean
  @ServiceConnection
  fun postgresContainer(): PostgreSQLContainer =
    PostgreSQLContainer(DockerImageName.parse(POSTGRES_IMAGE))

  companion object {
    const val POSTGRES_IMAGE = "postgres:18"

    /**
     * Za testove koji sami pokreću aplikaciju nad svojim kontejnerom (S2, S4).
     * Predaje vezu ka kontejneru kao podatke za vezu, kao što radi @ServiceConnection u S1 i S3.
     * Ti podaci imaju prednost nad svojstvima, pa spring.datasource.*, spring.datasource.hikari.*
     * i spring.flyway.* iz okruženja ne mogu da preusmere aplikaciju ni Flyway na drugu bazu.
     */
    fun vezaKa(postgres: PostgreSQLContainer) =
      ApplicationContextInitializer<ConfigurableApplicationContext> { kontekst ->
        kontekst.beanFactory.registerSingleton(
          "jdbcVezaKaTestKontejneru",
          object : JdbcConnectionDetails {
            override fun getJdbcUrl(): String = postgres.jdbcUrl
            override fun getUsername(): String = postgres.username
            override fun getPassword(): String = postgres.password
          },
        )
        kontekst.beanFactory.registerSingleton(
          "flywayVezaKaTestKontejneru",
          object : FlywayConnectionDetails {
            override fun getJdbcUrl(): String = postgres.jdbcUrl
            override fun getUsername(): String = postgres.username
            override fun getPassword(): String = postgres.password
          },
        )
      }
  }
}
