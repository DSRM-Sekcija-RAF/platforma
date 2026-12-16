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
import java.sql.DriverManager
import java.util.UUID

@TestConfiguration(proxyBeanMethods = false)
class TestcontainersConfiguration {

  @Bean
  @ServiceConnection
  fun postgresContainer(): PostgreSQLContainer =
    PostgreSQLContainer(DockerImageName.parse(POSTGRES_IMAGE))

  companion object {
    const val POSTGRES_IMAGE = "postgres:18"

    /** Korisnik i lozinka korisnika baze. */
    data class Kredencijali(val korisnik: String, val lozinka: String)

    /**
     * Pravi korisnika baze `modul_<šema>` koji sme samo da čita i piše tabele jedne šeme (MVP_arhitektura §10.1,
     * „Modul samo u svojoj šemi”). Poziva se posle migracija: prava dobija na tabele i sekvence koje tada postoje.
     *
     * Uz to dobija prava na jednu tabelu iz `platform`, `platform.event_publication` (T04, §5.2): registar
     * događaja pri startu čita tu tabelu, a pri objavi upisuje red istom vezom, u transakciji modula.
     * Ostale tabele u `platform` i tuđe šeme ostaju odbijene.
     */
    fun korisnikSamoZaSemu(postgres: PostgreSQLContainer, sema: String): Kredencijali {
      require(sema.matches(Regex("[a-z]+"))) { "ime šeme: samo mala slova, dobijeno \"$sema\"" }
      val kredencijali = Kredencijali("modul_$sema", UUID.randomUUID().toString())
      DriverManager.getConnection(postgres.jdbcUrl, postgres.username, postgres.password).use { veza ->
        veza.createStatement().use { naredba ->
          naredba.execute("CREATE ROLE ${kredencijali.korisnik} LOGIN PASSWORD '${kredencijali.lozinka}'")
          naredba.execute("GRANT USAGE ON SCHEMA $sema TO ${kredencijali.korisnik}")
          naredba.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA $sema TO ${kredencijali.korisnik}")
          naredba.execute("GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA $sema TO ${kredencijali.korisnik}")
          naredba.execute("GRANT USAGE ON SCHEMA platform TO ${kredencijali.korisnik}")
          naredba.execute(
            "GRANT SELECT, INSERT, UPDATE, DELETE ON platform.event_publication TO ${kredencijali.korisnik}",
          )
        }
      }
      return kredencijali
    }

    /**
     * Za testove koji sami pokreću aplikaciju nad svojim kontejnerom (S2, S4).
     * Predaje vezu ka kontejneru kao podatke za vezu, kao što radi @ServiceConnection u S1 i S3.
     * Ti podaci imaju prednost nad svojstvima, pa spring.datasource.*, spring.datasource.hikari.*
     * i spring.flyway.* iz okruženja ne mogu da preusmere aplikaciju ni Flyway na drugu bazu.
     */
    fun vezaKa(postgres: PostgreSQLContainer) =
      vezaKa(postgres, Kredencijali(postgres.username, postgres.password))

    /**
     * Kao [vezaKa], ali aplikacija radi kao zadati korisnik (npr. iz [korisnikSamoZaSemu]);
     * Flyway i dalje radi kao vlasnik baze.
     */
    fun vezaKa(postgres: PostgreSQLContainer, aplikacija: Kredencijali) =
      ApplicationContextInitializer<ConfigurableApplicationContext> { kontekst ->
        kontekst.beanFactory.registerSingleton(
          "jdbcVezaKaTestKontejneru",
          object : JdbcConnectionDetails {
            override fun getJdbcUrl(): String = postgres.jdbcUrl
            override fun getUsername(): String = aplikacija.korisnik
            override fun getPassword(): String = aplikacija.lozinka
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
