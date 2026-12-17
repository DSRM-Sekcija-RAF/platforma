package rs.raf.dsrm.auth.internal

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * Ključevi pristupnog JWT-a (MVP_arhitektura §7.1: HMAC-SHA256, `kid` u zaglavlju omogućava rotaciju).
 * Mapa `kid → base64 tajna (32 bajta)`; `kidAktivni` bira kojim se potpisuje novi token. Vrednosti dolaze iz
 * okruženja (`application.properties` komentar), testovi ih postavljaju svojstvima konteksta — tajne ne u repo.
 */
@ConfigurationProperties(prefix = "dsrm.auth.jwt")
data class JwtKljuci(
  val kidAktivni: String = "",
  val kljuci: Map<String, String> = emptyMap(),
)

/** Registracija svojstva bez diranja `PlatformaApplication` (osnovni paket sme sadržati samo klasu aplikacije, §4.4). */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(JwtKljuci::class)
class AuthKonfiguracija {

  @Bean
  fun rateLimiter(): RateLimiter = RateLimiter()
}
