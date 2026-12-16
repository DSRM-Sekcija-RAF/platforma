package rs.raf.dsrm

import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.jdbc.core.JdbcTemplate
import org.testcontainers.postgresql.PostgreSQLContainer
import java.time.Duration

/**
 * Pomoć za testove trajnih događaja (T04, MVP_arhitektura §5.2–§5.5): čitanje tabele registra
 * `platform.event_publication`, čekanje da nezavršeni događaji nestanu i start aplikacije nad zadatom bazom.
 * Ponovni [pokreni] nad istom bazom je restart. Primer upotrebe je `TrajnostDogadjajaTest`.
 */
object RegistarDogadjaja {

  /** Red registra: po jedan za svakog slušaoca objavljenog događaja, dok slušalac ne završi. */
  data class Red(
    val slusalac: String,
    val tipDogadjaja: String,
    val status: String?,
    val pokusaji: Int?,
    val dogadjaj: String,
  )

  fun redovi(jdbc: JdbcTemplate): List<Red> =
    jdbc.query(
      """
      select listener_id, event_type, status, completion_attempts, serialized_event
      from platform.event_publication order by publication_date, listener_id
      """,
    ) { red, _ ->
      Red(
        slusalac = red.getString("listener_id"),
        tipDogadjaja = red.getString("event_type"),
        status = red.getString("status"),
        pokusaji = red.getObject("completion_attempts") as Int?,
        dogadjaj = red.getString("serialized_event"),
      )
    }

  /**
   * Čeka da registar ostane prazan: završen red se briše (§5.5), pa prazan registar znači
   * da su svi slušaoci završili.
   */
  fun sacekajDaNestanu(jdbc: JdbcTemplate, rok: Duration = Duration.ofSeconds(15)) {
    await().atMost(rok).untilAsserted {
      assertThat(redovi(jdbc)).describedAs("nezavršeni događaji u registru").isEmpty()
    }
  }

  /**
   * Pokreće aplikaciju nad bazom iz [postgres], uz [dodatno] (npr. konfiguraciju sa probnim slušaocima).
   * Veza ide kroz [TestcontainersConfiguration.vezaKa], pa je podešavanja iz okruženja ne preusmeravaju.
   * Sa [kao] aplikacija radi kao taj korisnik baze (npr. iz [TestcontainersConfiguration.korisnikSamoZaSemu]),
   * a Flyway i dalje kao vlasnik.
   */
  fun pokreni(
    postgres: PostgreSQLContainer,
    vararg dodatno: Class<*>,
    argumenti: List<String> = emptyList(),
    kao: TestcontainersConfiguration.Companion.Kredencijali? = null,
  ): ConfigurableApplicationContext =
    SpringApplicationBuilder(*(arrayOf<Class<*>>(PlatformaApplication::class.java) + dodatno))
      .initializers(
        if (kao == null) TestcontainersConfiguration.vezaKa(postgres) else TestcontainersConfiguration.vezaKa(postgres, kao),
      )
      .run("--server.port=0", *argumenti.toTypedArray())
}
