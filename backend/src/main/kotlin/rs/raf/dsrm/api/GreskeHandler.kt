package rs.raf.dsrm.api

import java.sql.SQLTransientConnectionException
import org.slf4j.LoggerFactory
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.jdbc.CannotGetJdbcConnectionException
import org.springframework.transaction.CannotCreateTransactionException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import rs.raf.dsrm.auth.AccountDisabled
import rs.raf.dsrm.auth.EmailTaken
import rs.raf.dsrm.auth.Invalid as AuthInvalid
import rs.raf.dsrm.auth.InvalidCredentials
import rs.raf.dsrm.auth.RateLimited
import rs.raf.dsrm.auth.TokenExpired
import rs.raf.dsrm.auth.TokenInvalid
import rs.raf.dsrm.auth.TokenRevoked
import rs.raf.dsrm.guild.ChannelNotFound
import rs.raf.dsrm.guild.Forbidden
import rs.raf.dsrm.guild.GuildNotFound
import rs.raf.dsrm.guild.InvalidChannelPosition
import rs.raf.dsrm.guild.InviteInvalid
import rs.raf.dsrm.guild.OwnerCannotLeave
import rs.raf.dsrm.users.Invalid as UsersInvalid

/**
 * Zajedničko mapiranje grešaka u RFC 9457 `application/problem+json` format (MVP_arhitektura §9.1–9.3).
 * Nikad ne vraća stack trace, SQL ni interne detalje; pun opis greške ide samo u log.
 */
@RestControllerAdvice
class GreskeHandler {

  private val log = LoggerFactory.getLogger(javaClass)

  @ExceptionHandler(LosId::class)
  fun neispravanId(): ResponseEntity<Map<String, Any>> =
    problem(HttpStatus.BAD_REQUEST, "invalid_id", "Neispravan ID", "Identifikator mora biti u UUID formatu.")

  @ExceptionHandler(
    AuthInvalid::class, UsersInvalid::class, InvalidChannelPosition::class, LosZahtev::class, HttpMessageNotReadableException::class,
  )
  fun neispravanZahtev(): ResponseEntity<Map<String, Any>> =
    problem(HttpStatus.BAD_REQUEST, "invalid_request", "Neispravan zahtev", "Podaci zahteva nisu u dozvoljenom formatu.")

  @ExceptionHandler(InvalidCredentials::class)
  fun neispravniKredencijali(): ResponseEntity<Map<String, Any>> =
    // Ista poruka za nepoznat email i pogrešnu lozinku (§9.3).
    problem(HttpStatus.UNAUTHORIZED, "invalid_credentials", "Neispravni kredencijali", "Email adresa ili lozinka nisu ispravni.")

  @ExceptionHandler(BezPrijave::class)
  fun bezPrijave(): ResponseEntity<Map<String, Any>> =
    problem(HttpStatus.UNAUTHORIZED, "unauthenticated", "Prijava je obavezna", "Nedostaje zaglavlje Authorization.")

  @ExceptionHandler(TokenInvalid::class)
  fun neispravanToken(): ResponseEntity<Map<String, Any>> =
    problem(HttpStatus.UNAUTHORIZED, "token_invalid", "Neispravan token", "Pristupni token nije ispravan.")

  @ExceptionHandler(TokenExpired::class)
  fun istekaoToken(): ResponseEntity<Map<String, Any>> =
    problem(HttpStatus.UNAUTHORIZED, "token_expired", "Token je istekao", "Pristupni token je istekao.")

  @ExceptionHandler(TokenRevoked::class)
  fun opozvanaSesija(): ResponseEntity<Map<String, Any>> =
    problem(HttpStatus.UNAUTHORIZED, "token_revoked", "Sesija nije važeća", "Sesija je istekla ili je opozvana.")

  @ExceptionHandler(AccountDisabled::class)
  fun blokiranNalog(): ResponseEntity<Map<String, Any>> =
    problem(HttpStatus.FORBIDDEN, "account_disabled", "Nalog je blokiran", "Nalog je blokiran i prijava nije moguća.")

  @ExceptionHandler(Forbidden::class)
  fun zabranjeno(): ResponseEntity<Map<String, Any>> =
    problem(HttpStatus.FORBIDDEN, "forbidden", "Zabranjeno", "Nemate pravo na ovu radnju.")

  @ExceptionHandler(ChannelNotFound::class)
  fun nemaKanala(): ResponseEntity<Map<String, Any>> =
    problem(HttpStatus.NOT_FOUND, "channel_not_found", "Kanal nije pronađen", "Kanal ne postoji ili je obrisan.")

  @ExceptionHandler(GuildNotFound::class)
  fun nemaZajednice(): ResponseEntity<Map<String, Any>> =
    problem(HttpStatus.NOT_FOUND, "guild_not_found", "Zajednica ne postoji", "Tražena zajednica ne postoji.")

  @ExceptionHandler(OwnerCannotLeave::class)
  fun vlasnikNeIzlazi(): ResponseEntity<Map<String, Any>> =
    problem(HttpStatus.CONFLICT, "owner_cannot_leave", "Vlasnik ne može da napusti", "Vlasnik ne može da napusti zajednicu.")

  @ExceptionHandler(InviteInvalid::class)
  fun nevazeciPoziv(): ResponseEntity<Map<String, Any>> =
    problem(HttpStatus.GONE, "invite_invalid", "Poziv ne važi", "Poziv ne postoji, istekao je ili je opozvan.")

  @ExceptionHandler(EmailTaken::class)
  fun zauzetEmail(): ResponseEntity<Map<String, Any>> =
    problem(HttpStatus.CONFLICT, "email_taken", "Email je zauzet", "Nalog sa ovom email adresom već postoji.")

  @ExceptionHandler(RateLimited::class)
  fun ogranicenaBrzina(e: RateLimited): ResponseEntity<Map<String, Any>> =
    problem(
      HttpStatus.TOO_MANY_REQUESTS,
      "rate_limited",
      "Previše pokušaja",
      "Prekoračen je dozvoljeni broj pokušaja prijave. Pokušajte ponovo kasnije.",
      dodatno = mapOf("retry_after" to e.retryAfterSeconds),
    )

  @ExceptionHandler(
    CannotGetJdbcConnectionException::class,
    DataAccessResourceFailureException::class,
    CannotCreateTransactionException::class,
    SQLTransientConnectionException::class,
  )
  fun bazaNedostupna(e: Exception): ResponseEntity<Map<String, Any>> {
    log.error("Baza podataka nije dostupna", e)
    return problem(
      HttpStatus.SERVICE_UNAVAILABLE,
      "database_unavailable",
      "Baza nije dostupna",
      "Servis privremeno ne može da pristupi bazi podataka.",
    )
  }

  @ExceptionHandler(Exception::class)
  fun neocekivanaGreska(e: Exception): ResponseEntity<Map<String, Any>> {
    if (jeGreskaVezeSaBazom(e)) {
      return bazaNedostupna(e)
    }
    log.error("Neočekivana greška zahteva", e)
    return problem(
      HttpStatus.INTERNAL_SERVER_ERROR,
      "internal_error",
      "Interna greška",
      "Došlo je do privremene greške pri obradi zahteva.",
    )
  }

  private fun jeGreskaVezeSaBazom(e: Throwable): Boolean {
    var tekuci: Throwable? = e
    while (tekuci != null) {
      if (tekuci is CannotGetJdbcConnectionException ||
        tekuci is DataAccessResourceFailureException ||
        tekuci is SQLTransientConnectionException
      ) {
        return true
      }
      tekuci = tekuci.cause
    }
    return false
  }

  private fun problem(
    status: HttpStatus,
    code: String,
    title: String,
    detail: String,
    dodatno: Map<String, Any> = emptyMap(),
  ): ResponseEntity<Map<String, Any>> {
    val telo = linkedMapOf<String, Any>(
      "status" to status.value(),
      "code" to code,
      "title" to title,
      "detail" to detail,
    )
    telo.putAll(dodatno)
    return ResponseEntity.status(status)
      .contentType(MediaType.APPLICATION_PROBLEM_JSON)
      .body(telo)
  }
}
