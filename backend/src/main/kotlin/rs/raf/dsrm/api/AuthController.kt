package rs.raf.dsrm.api

import jakarta.servlet.http.HttpServletRequest
import java.time.Duration
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseCookie
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import rs.raf.dsrm.auth.Auth
import rs.raf.dsrm.auth.Invalid
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper

/**
 * Auth rute iz §8.2: `POST /api/v1/auth/register` (201, prazno telo, bez sesije — odluka 61) i
 * `POST /api/v1/auth/login` (200 + `{access_token}` i trajni refresh kolačić).
 */
@RestController
@RequestMapping("/api/v1/auth")
class AuthController(
  private val auth: Auth,
  private val jsonMapper: JsonMapper,
) {

  @PostMapping("/register")
  fun register(@RequestBody(required = false) telo: String?): ResponseEntity<Void> {
    val objekat = parsirajObjekat(telo)
    val email = obavezniString(objekat, "email")
    val password = obavezniString(objekat, "password")
    val displayName = obavezniString(objekat, "display_name")
    auth.register(email, password, displayName)
    return ResponseEntity.status(HttpStatus.CREATED).build()
  }

  @PostMapping("/login")
  fun login(
    @RequestBody(required = false) telo: String?,
    zahtev: HttpServletRequest,
  ): ResponseEntity<Map<String, String>> {
    val objekat = parsirajObjekat(telo)
    val email = obavezniString(objekat, "email")
    val password = obavezniString(objekat, "password")
    val ipKljuc = zahtev.remoteAddr ?: "unknown"
    val rezultat = auth.login(email, password, ipKljuc)

    // Trajni refresh kolačić (§7.1, odluke 28 i 61): HttpOnly, Secure, SameSite=Strict, uska putanja.
    val kolacic = ResponseCookie.from("refresh_token", rezultat.refreshToken)
      .httpOnly(true)
      .secure(true)
      .sameSite("Strict")
      .path("/api/v1/auth")
      .maxAge(Duration.ofSeconds(rezultat.maxAgeSeconds))
      .build()

    return ResponseEntity.ok()
      .header(HttpHeaders.SET_COOKIE, kolacic.toString())
      .body(mapOf("access_token" to rezultat.accessToken))
  }

  /** Strogo parsiranje JSON objekta — odbija neispravan JSON i non-object ulaze kao 400 invalid_request. */
  private fun parsirajObjekat(telo: String?): JsonNode {
    if (telo.isNullOrBlank()) throw Invalid("prazno telo zahteva")
    val cvor = runCatching { jsonMapper.readTree(telo) }.getOrElse { throw Invalid("neispravan JSON") }
    if (!cvor.isObject) throw Invalid("telo zahteva mora biti JSON objekat")
    return cvor
  }

  /** Zahteva da polje postoji i da je tačno JSON string (bez automatske konverzije brojeva u string). */
  private fun obavezniString(objekat: JsonNode, polje: String): String {
    val vrednost = objekat.get(polje)
    if (vrednost == null || !vrednost.isString) {
      throw Invalid("polje '$polje' mora biti string")
    }
    return vrednost.asString()
  }
}
