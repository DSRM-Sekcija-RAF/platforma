package rs.raf.dsrm.arhitektura

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer
import org.springframework.context.ApplicationContextInitializer
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.jdbc.core.JdbcTemplate
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName
import rs.raf.dsrm.PlatformaApplication
import rs.raf.dsrm.TestcontainersConfiguration

/**
 * Nema FK između šema (MVP_arhitektura §6.9, §10.1): posle svih migracija upit nad katalogom ne vraća nijedan red,
 * osim izuzetaka iz `arch/allowlist.txt`. Migracije su one koje aplikacija sama primeni, iz lokacija iz svoje
 * konfiguracije. Kontrolni test dodaje probnu migraciju sa FK iz `users` u `auth` na te lokacije, ne umesto njih.
 */
class FkIzmedjuSemaTest {

  @Test
  fun `A4 posle svih migracija nema FK izmedju sema`() {
    assertThat(nedozvoljeniFkPosleMigracija())
      .describedAs("FK između šema (§6.9) koji nisu u ${Izuzeci.PUTANJA}")
      .isEmpty()
  }

  @Test
  fun `A4 FK iz jedne seme u drugu rusi proveru`() {
    assertThat(nedozvoljeniFkPosleMigracija("classpath:db/fk-preko-sema"))
      .containsExactly(FkIzmedjuSema.Fk("users.probna_veza.probna_veza_account_id_fkey", "auth"))
  }

  /** Migracije iz lokacije koju zada konfiguracija aplikacije (npr. red u `application.properties`) su deo „svih migracija”. */
  @Test
  fun `A4 vidi i migracije iz lokacija iz konfiguracije aplikacije`() {
    val konfiguracija = mapOf<String, Any>("spring.flyway.locations" to "classpath:db/migration,classpath:db/fk-preko-sema")

    assertThat(nedozvoljeniFkPosleMigracija(konfiguracija = konfiguracija))
      .containsExactly(FkIzmedjuSema.Fk("users.probna_veza.probna_veza_account_id_fkey", "auth"))
  }

  /**
   * Prazna baza, aplikacija primeni migracije (uz dodatne lokacije), pa upit; izuzeci iz fajla se ne prijavljuju.
   * `konfiguracija` se zadaje kao podrazumevana svojstva, koja `application.properties` nadjačava: ako on postavi
   * `spring.flyway.locations`, kontrolni test sa lokacijom iz konfiguracije ne vidi probnu lokaciju i pada.
   */
  private fun nedozvoljeniFkPosleMigracija(
    vararg dodatneLokacije: String,
    konfiguracija: Map<String, Any> = emptyMap(),
  ): List<FkIzmedjuSema.Fk> {
    val dozvoljeni = Izuzeci.fk(Izuzeci.izFajla())
    return fkPosleMigracija(dodatneLokacije.toList(), konfiguracija).filter { it.ime !in dozvoljeni }
  }

  private fun fkPosleMigracija(dodatneLokacije: List<String>, konfiguracija: Map<String, Any>): List<FkIzmedjuSema.Fk> =
    PostgreSQLContainer(DockerImageName.parse(TestcontainersConfiguration.POSTGRES_IMAGE)).use { postgres ->
      postgres.start()
      SpringApplicationBuilder(PlatformaApplication::class.java)
        .properties(konfiguracija)
        .initializers(TestcontainersConfiguration.vezaKa(postgres), dodajLokacije(dodatneLokacije))
        .run("--server.port=0")
        .use { aplikacija -> FkIzmedjuSema.pronadji(aplikacija.getBean(JdbcTemplate::class.java)) }
    }

  /** Kontrolna lokacija se dodaje na lokacije iz konfiguracije aplikacije, umesto da ih zameni. */
  private fun dodajLokacije(lokacije: List<String>) =
    ApplicationContextInitializer<ConfigurableApplicationContext> { kontekst ->
      kontekst.beanFactory.registerSingleton(
        "dodatneFlywayLokacije",
        FlywayConfigurationCustomizer { flyway ->
          flyway.locations(*(flyway.locations.map { it.descriptor } + lokacije).toTypedArray())
        },
      )
    }
}
