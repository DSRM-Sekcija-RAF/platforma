package rs.raf.dsrm.arhitektura

import com.tngtech.archunit.core.importer.ImportOption
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.modulith.core.ApplicationModules
import org.springframework.modulith.core.Violations
import rs.raf.dsrm.PlatformaApplication

/**
 * Granice modula (MVP_arhitektura §4.2, §10.1): nema pristupa `internal` paketu drugog modula i nema ciklusa.
 * Kontrolni testovi pokreću istu proveru nad probnim kodom iz `rs.raf.primeri`, da se vidi da provera hvata povredu.
 */
class GraniceModulaTest {

  @Test
  fun `A1 stvarni kod postuje granice modula`() {
    ApplicationModules.of(PlatformaApplication::class.java).verify()
  }

  @Test
  fun `A2 pristup internal paketu drugog modula rusi verify`() {
    assertThatThrownBy { moduliProbnogKoda("rs.raf.primeri.unutrasnji").verify() }
      .isInstanceOf(Violations::class.java)
      .hasMessageContaining("KoristiTajnu")
      .hasMessageContaining("TajnaUsers")
  }

  @Test
  fun `A2 ciklus izmedju modula rusi verify`() {
    assertThatThrownBy { moduliProbnogKoda("rs.raf.primeri.ciklus").verify() }
      .isInstanceOf(Violations::class.java)
      .hasMessageContaining("Cycle")
  }

  /** Probni kod je u test izvoru, pa se uvoze i test klase (stvarna provera ih ne uvozi). */
  private fun moduliProbnogKoda(paket: String) = ApplicationModules.of(paket, ImportOption { true })
}
