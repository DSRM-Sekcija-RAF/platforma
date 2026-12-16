package rs.raf.dsrm.auth.internal

import org.springframework.security.crypto.argon2.Argon2PasswordEncoder
import org.springframework.stereotype.Component

/**
 * Heširanje i provera lozinki pomoću Argon2id (MVP_arhitektura §7.1, odluka 29).
 * Ne skraćuje lozinku i čuva lažni heš za izjednačavanje vremena odgovora kod nepoznatog emaila.
 */
@Component
class LozinkaHeser {

  private val enkoder = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8()

  // Jednom izračunat važeći Argon2id heš za granu nepoznatog emaila (§7.1 korak 2).
  private val lazniHes: String = enkoder.encode("lazna-lozinka-za-konstantno-vreme")!!

  fun hesiraj(nfcLozinka: String): String = enkoder.encode(nfcLozinka)!!

  fun odgovara(nfcLozinka: String, hes: String): Boolean = enkoder.matches(nfcLozinka, hes)

  /** Izvršava Argon2id nad lažnim hešom da nepoznat email plati istu cenu kao poznat nalog. */
  fun proveriLazni(nfcLozinka: String) {
    enkoder.matches(nfcLozinka, lazniHes)
  }
}
