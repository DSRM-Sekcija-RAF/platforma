package rs.raf.dsrm.auth

import java.util.UUID

/**
 * Javni API Auth modula (MVP_arhitektura §8.1). Pozivaoci: `api` sloj (autentifikacija zahteva) i moduli
 * kojima sesija treba pod bravom pre upisa (§7.2, odluka 44). Sinteza ponašanja je u §7.1, a tela su kostur
 * dok crveno→zeleno ciklus tiketa #22 ne zatraži ponašanje.
 */
interface Auth {

  /** Registracija naloga i profila u jednoj transakciji (§7.1, odluka 61): bez otvaranja sesije. */
  fun register(email: String, password: String, displayName: String)

  /** Prijava uređaja (§7.1): ograničenje brzine, Argon2id, provera statusa pod bravom, nova sesija + tokeni. */
  fun login(email: String, password: String, ipKey: String): PrijavaRezultat

  /** Potpis + istek bez baze, pa PK upit na sesiju (§7.1): `TokenInvalid`/`TokenExpired`/`TokenRevoked`. */
  fun verifyAccess(token: String): AccessContext

  /** Provera važenja sesije BEZ zaključavanja, za WebSocket (§8.1): `TokenRevoked` kad ne važi. */
  fun checkSession(accountId: UUID, sid: UUID)

  /** Provera važenja sesije zaključavanjem reda, u transakciji upisa (§7.1, §7.2, odluka 44). */
  fun lockSessionForWrite(accountId: UUID, sid: UUID)

  /** Blokada naloga: u jednoj transakciji bravu naloga, status `disabled`, opoziv svih sesija + `session.revoked` (§7.1). */
  fun revokeSessions(accountId: UUID)
}

/** `{account_id, sid}` iz §7.1 korak 3 — identitet koji `api` prosleđuje modulima; izvire iz kolona, ne iz pejdlova. */
data class AccessContext(val accountId: UUID, val sid: UUID)

/** Događaj `session.revoked` iz kataloga §5.7: Real-time zatvara WS konekcije opozvane sesije (4006). */
data class SessionRevoked(val sid: UUID, val accountId: UUID)

/** Rezultat uspešne prijave za HTTP sloj: pristupni JWT, sirovi Base64URL refresh token i rok kolačića u sekundama. */
data class PrijavaRezultat(val accessToken: String, val refreshToken: String, val maxAgeSeconds: Long)
