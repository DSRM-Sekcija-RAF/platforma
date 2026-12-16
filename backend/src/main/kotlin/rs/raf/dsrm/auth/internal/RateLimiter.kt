package rs.raf.dsrm.auth.internal

import java.time.Clock
import java.time.Duration
import java.time.Instant
import rs.raf.dsrm.auth.RateLimited

/**
 * Ograničenje brzine prijave (MVP_arhitektura §7.1, odluka 37): klizni prozor 10 minuta, broji se samo
 * `401 invalid_credentials`, pragovi 5 po emailu i 100 po IP-u; brojači su u memoriji i restart ih briše.
 */
class RateLimiter(private val sat: Clock = Clock.systemUTC()) {

  private val poEmailu = HashMap<String, ArrayDeque<Instant>>()
  private val poIp = HashMap<String, ArrayDeque<Instant>>()

  /**
   * Proverava se pre koraka provere lozinke (§7.1 korak 1); baca [RateLimited] kad je ključ (email ILI IP)
   * prekoračio prag. Odbijen poziv NE produžava zabranu (§7.1).
   */
  @Synchronized
  fun dozvoli(emailKey: String, ipKey: String) {
    val sada = sat.instant()
    val cekanjeEmail = preostaloCekanje(poEmailu, emailKey, PRAG_EMAIL, sada)
    val cekanjeIp = preostaloCekanje(poIp, ipKey, PRAG_IP, sada)
    val cekanje = listOfNotNull(cekanjeEmail, cekanjeIp).maxOrNull() ?: return
    // Zaokruživanje naviše na cele sekunde (§7.1: pozitivan ceo broj).
    val sekunde = if (cekanje.nano > 0) cekanje.seconds + 1 else cekanje.seconds
    throw RateLimited(maxOf(1L, sekunde))
  }

  /**
   * Upisuje NEUSPEH nakon 401 `invalid_credentials` (§7.1: samo taj ishod se broji; uspeh i 400/403/429 ne).
   */
  @Synchronized
  fun zabeleziNeuspeh(emailKey: String, ipKey: String) {
    val sada = sat.instant()
    dodaj(poEmailu, emailKey, sada)
    dodaj(poIp, ipKey, sada)
  }

  /** Vraća preostalo trajanje zabrane za ključ ili null ako je ispod praga. */
  private fun preostaloCekanje(
    mapa: MutableMap<String, ArrayDeque<Instant>>,
    kljuc: String,
    prag: Int,
    sada: Instant,
  ): Duration? {
    val red = mapa[kljuc] ?: return null
    ocistiIstekle(red, sada)
    if (red.isEmpty()) {
      mapa.remove(kljuc)
      return null
    }
    if (red.size < prag) return null
    // Zabrana ističe kada broj neuspeha u prozoru padne ispod praga.
    val odlucujuci = red[red.size - prag]
    return Duration.between(sada, odlucujuci.plus(PROZOR))
  }

  private fun dodaj(mapa: MutableMap<String, ArrayDeque<Instant>>, kljuc: String, sada: Instant) {
    val red = mapa.getOrPut(kljuc) { ArrayDeque() }
    ocistiIstekle(red, sada)
    red.addLast(sada)
  }

  private fun ocistiIstekle(red: ArrayDeque<Instant>, sada: Instant) {
    val granica = sada.minus(PROZOR)
    while (red.isNotEmpty() && !red.first().isAfter(granica)) {
      red.removeFirst()
    }
  }

  private companion object {
    val PROZOR: Duration = Duration.ofMinutes(10)
    const val PRAG_EMAIL = 5
    const val PRAG_IP = 100
  }
}
