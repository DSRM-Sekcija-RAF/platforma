package rs.raf.dsrm.api

import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import rs.raf.dsrm.auth.Auth

/**
 * Auth rute iz §8.2: `POST /api/v1/auth/register` (201, prazno telo, bez sesije — odluka 61) i
 * `POST /api/v1/auth/login` (200 + `{access_token}` i trajni refresh kolačić). Kostur (API sloj iz §4.4): rute su
 * registrovane i kontekst se diže, tela bacaju dok testovi registracije i prijave ne zatraže ponašanje; DTO-ovi
 * ulaza i `@RestControllerAdvice` za `application/problem+json` (§9.1) dolaze s prvim testom formata greške.
 *
 * `api` zove javne API-je modula (§8.1), nikad `internal` pakete — čuvaju to postojeće arh-provere.
 */
@RestController
@RequestMapping("/api/v1/auth")
class AuthController(private val auth: Auth) {

  @PostMapping("/register")
  fun register(): Nothing =
    throw UnsupportedOperationException("T06 (R1–R8): registracija se uvodi pod failing test")

  @PostMapping("/login")
  fun login(): Nothing =
    throw UnsupportedOperationException("T06 (P1–P8, O1–O2): prijava se uvodi pod failing test")
}
