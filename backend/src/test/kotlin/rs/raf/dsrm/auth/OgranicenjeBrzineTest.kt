package rs.raf.dsrm.auth

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import rs.raf.dsrm.auth.internal.RateLimiter
import rs.raf.dsrm.auth.RateLimited

/**
 * Issue #22 / O-grupa: pragovi i klizni prozor iz MVP_arhitektura §7.1, testirani direktno nad
 * RateLimiter-om sa lažnim satom — deterministički, bez servera i bez spavanja.
 */
class OgranicenjeBrzineTest {

  /** Sadrži lažni sat i limiter koji taj sat vidi; pomeranje vremena radi se na istom satu, pa ga limiter vidi. */
  private class Okruzenje(pocetak: String = "2026-12-14T10:00:00Z") {
    val sat = LazniSat(java.time.Instant.parse(pocetak))
    val limiter = RateLimiter(sat)
    fun pomak(sekundi: Long) = sat.pomeri(sekundi)
  }

  private fun Okruzenje.neuspehi(email: String, ip: String, n: Int) = repeat(n) { limiter.zabeleziNeuspeh(email, ip) }

  /** O1: „Peti neuspeh vraća 401, a sledeći unutar prozora 429” (§7.1). */
  @Test
  fun `O1 peti neuspeh po emailu je 401, a sledeci u prozoru 429`() {
    val o = Okruzenje()
    // prvih četiri neuspeha: i dalje dozvoljeno (jos uvek 401, ne 429)
    o.neuspehi("ana@t06.test", "10.0.0.1", 4)
    assertThatCode { o.limiter.dozvoli("ana@t06.test", "10.0.0.1") }
      .describedAs("nakon 4 neuspeha prijava jos nije blokirana").doesNotThrowAnyException()
    // peti neuspeh — sam poziv je i dalje 401, ali sledeca provera biva blokirana
    o.limiter.zabeleziNeuspeh("ana@t06.test", "10.0.0.1")
    assertThatThrownBy { o.limiter.dozvoli("ana@t06.test", "10.0.0.1") }
      .describedAs("posle 5 neuspeha u prozora sledi 429").isInstanceOf(RateLimited::class.java)
  }

  /** O3: „Uspešna prijava ne briše prethodne neuspehe” (§7.1). */
  @Test
  fun `O3 uspesna prijava ne brise prethodne neuspehe`() {
    val o = Okruzenje()
    o.neuspehi("ana@t06.test", "10.0.0.1", 4)
    o.limiter.dozvoli("ana@t06.test", "10.0.0.1") // prolaz (ne resetuje brojač)
    o.limiter.zabeleziNeuspeh("ana@t06.test", "10.0.0.1") // peti, posle uspeha
    assertThatThrownBy { o.limiter.dozvoli("ana@t06.test", "10.0.0.1") }
      .describedAs("uspeh ne resetuje, pa 5. neuspeh ipak puni prozor")
      .isInstanceOf(RateLimited::class.java)
  }

  /** O5: prag od 100 neuspeha po IP-u važi i za sveže emailove (slučaj cele škole iza NAT-a), a ne gasi pojedinačne emailove. */
  @Test
  fun `O5 stoti neuspeh po IP blokira i nov email, a drugi IP i pojedinačni email ostaju slobodni`() {
    val o = Okruzenje()
    repeat(100) { o.limiter.zabeleziNeuspeh("korisnik-$it@t06.test", "10.0.0.9") }
    assertThatThrownBy { o.limiter.dozvoli("nov-pretplatnik@t06.test", "10.0.0.9") }
      .describedAs("101. email sa istog IP-a je blokiran pragom po IP-u")
      .isInstanceOf(RateLimited::class.java)
    // isti taj novi email sa drugog IP-a prolazi (nije licno blokiran)
    assertThatCode { o.limiter.dozvoli("nov-pretplatnik@t06.test", "10.0.0.10") }
      .describedAs("drugi IP nije prekoračio prag").doesNotThrowAnyException()
    // a i korisnik-7 (samo 1 neuspeh) sa drugog IP-a prolazi — barijera je IP, ne taj email
    assertThatCode { o.limiter.dozvoli("korisnik-7@t06.test", "10.0.0.11") }
      .describedAs("email sa 1 neuspehom nije licno blokiran").doesNotThrowAnyException()
  }

  /** O6: retry_after je pozitivan ceo broj, zaokružen naviše, do isteka zadnjeg ograničenja koje blokira. */
  @Test
  fun `O6 retry_after broji unazad do isteka blokirajuceg ogranicenja`() {
    val o = Okruzenje()
    o.neuspehi("ana@t06.test", "10.0.0.1", 5) // zadnji neuspeh je u t0 → prozor do t0+600s
    assertThatThrownBy { o.limiter.dozvoli("ana@t06.test", "10.0.0.1") }
      .isInstanceOfSatisfying(RateLimited::class.java) { e ->
        assertThat(e.retryAfterSeconds).describedAs("na startu blokade").isBetween(599L, 600L)
      }
    o.pomak(240) // četiri minuta kasnije
    assertThatThrownBy { o.limiter.dozvoli("ana@t06.test", "10.0.0.1") }
      .isInstanceOfSatisfying(RateLimited::class.java) { e ->
        assertThat(e.retryAfterSeconds).describedAs("preostaje ~6min do isteka").isBetween(359L, 360L)
      }
  }

  /** O7: odbijen zahtev ne produžava zabranu; prozor klizi od zadnjeg NEUSPEHA, ne od odbijenih pokušaja. */
  @Test
  fun `O7 odbijeni zahtevi ne produzavaju zabranu, a posle isteka prozora raca se od nule`() {
    val o = Okruzenje()
    o.neuspehi("ana@t06.test", "10.0.0.1", 5) // blokada do t0+600s
    o.pomak(540) // t0+9min: ništa novo ne smeta
    repeat(10) {
      assertThatThrownBy { o.limiter.dozvoli("ana@t06.test", "10.0.0.1") }
        .describedAs("odbijen pokušaj #${it + 1}").isInstanceOf(RateLimited::class.java)
    }
    o.pomak(61) // t0+10min+1s: da su odbijanja produžavala blokadu, ovde bi bilo 429
    assertThatCode { o.limiter.dozvoli("ana@t06.test", "10.0.0.1") }
      .describedAs("nakon isteka prozora od zadnjeg NEUSPEHA prijava opet prolazi").doesNotThrowAnyException()
    // prozor je klizio: pet novih neuspeha ponovo puni, četiri ne
    o.neuspehi("ana@t06.test", "10.0.0.1", 4)
    assertThatCode { o.limiter.dozvoli("ana@t06.test", "10.0.0.1") }.doesNotThrowAnyException()
  }

  /** O4 (nivo komponente): email i IP se broje nezavisno; prelazak praga po jednom ključu ne briše stanje drugog. */
  @Test
  fun `O4 email i IP kljucevi broje nezavisno`() {
    val o = Okruzenje()
    o.neuspehi("ana@t06.test", "10.0.0.1", 5)
    // ana je blokirana, ali je to samo 5/100 za IP → drugi email sa tog IP-a prolazi
    assertThatCode { o.limiter.dozvoli("dejvid@t06.test", "10.0.0.1") }
      .describedAs("IP ima 5 od 100, drugi email sme").doesNotThrowAnyException()
    // a ana ostaje blokirana i sa potpuno drugog IP-a
    assertThatThrownBy { o.limiter.dozvoli("ana@t06.test", "10.0.0.2") }
      .describedAs("blokada ide za emailom, nezavisno od IP-a").isInstanceOf(RateLimited::class.java)
  }
}
