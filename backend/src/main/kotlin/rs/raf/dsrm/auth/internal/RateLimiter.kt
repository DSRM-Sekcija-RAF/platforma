package rs.raf.dsrm.auth.internal

import java.time.Clock
import rs.raf.dsrm.auth.RateLimited

/**
 * Ograničenje brzine prijave (MVP_arhitektura §7.1, odluka 37): klizni prozor 10 minuta, broji se samo
 * `401 invalid_credentials`, pragovi 5 po emailu i 100 po IP-u; brojači su u memoriji i restart ih briše.
 *
 * Kostur: sat je ulaz u konstruktoru — produkciono sistemski, da bi istek prozora i `retry_after` mere
 * se lažnim satom bez spavanja; ključevi su argumenti, jer dokumenti NE definišu kako se IP određuje
 * (otvoreno pitanje za tim; HTTP sloj za sada daje `remoteAddr`, bez poverenja zaglavljima — rešava
 * postavka/T26). Logiku brojanja uvodi crveno→zeleno ciklus tiketa #22.
 */
class RateLimiter(private val sat: Clock = Clock.systemUTC()) {

  /**
   * Proverava se pre koraka provere lozinke (§7.1 korak 1); baca [RateLimited] kad je ključ (email ILI IP)
   * prekoračio prag. Odbijen poziv NE produžava zabranu (§7.1).
   */
  fun dozvoli(emailKey: String, ipKey: String) {
    throw UnsupportedOperationException("T06 (O1–O7): provera praga se uvodi pod failing test")
  }

  /**
   * Upisuje NEUSPEH nakon 401 `invalid_credentials` (§7.1: samo taj ishod se broji; uspeh i 400/403/429 ne).
   */
  fun zabeleziNeuspeh(emailKey: String, ipKey: String) {
    throw UnsupportedOperationException("T06 (O3, O7): brojanje neuspeha se uvodi pod failing test")
  }
}
