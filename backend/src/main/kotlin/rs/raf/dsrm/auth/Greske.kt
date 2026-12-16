package rs.raf.dsrm.auth

/**
 * Tipizirane greške Auth modula (MVP_arhitektura §9.2): moduli bacaju samo ove tipove, a `api` sloj ih
 * prevodi u HTTP (§9.3 katalog: `invalid_request`, `invalid_credentials`, `token_invalid`, `token_expired`,
 * `token_revoked`, `account_disabled`, `email_taken`, `rate_limited`). Imena prate §8.1.
 */

/** Ispravno oblikovan zahtev, ali polje van pravila iz §7.1 (email, lozinka, display_name) → 400 `invalid_request`. */
class Invalid(val razlog: String) : RuntimeException(razlog)

/** Nepoznat email ili pogrešna lozinka — isti javni opis i za oba (§9.3) → 401 `invalid_credentials`. */
class InvalidCredentials : RuntimeException("invalid_credentials")

/** Neispravan format, potpis ili nepoznat `kid`; nastaje pre upita sesije (§7.1 korak 1) → 401 `token_invalid`. */
class TokenInvalid : RuntimeException("token_invalid")

/** Ispravno potpisan, ali prošao `exp` pristupnog tokena (§7.1 korak 1) → 401 `token_expired`. */
class TokenExpired : RuntimeException("token_expired")

/** Sesija opozvana ili joj prošao `expires_at` (§7.1 korak 2, §9.3) → 401 `token_revoked`. */
class TokenRevoked : RuntimeException("token_revoked")

/** Blokiran nalog sa ispravnim kredencijalima, provera tek pod bravom (§7.1 korak 3, odluka 58) → 403 `account_disabled`. */
class AccountDisabled : RuntimeException("account_disabled")

/** Email zauzet po indeksu `lower(email)` (§6.3) → 409 `email_taken`. */
class EmailTaken : RuntimeException("email_taken")

/** Prekoračen prag iz §7.1 (5 po emailu / 100 po IP-u u 10 min) → 429 `rate_limited`; `retryAfterSeconds` je pozitivan, zaokružen naviše. */
class RateLimited(val retryAfterSeconds: Long) : RuntimeException("rate_limited")
