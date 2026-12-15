package rs.raf.dsrm.auth.internal

import java.util.UUID
import org.springframework.stereotype.Service
import rs.raf.dsrm.auth.AccessContext
import rs.raf.dsrm.auth.Auth

/**
 * Kostur implementacije javnog API-ja §8.1: prvi korak TDD ciklusa su potpisi, a tela bacaju dok prvi
 * test ne zatraži ponašanje (tiket #22).
 * Zrnom se aplikacija podiže i rute registruju, a svaki poziv je vidljivo nedostupan — crveno, ne tiho pogrešno.
 */
@Service
class AuthServis : Auth {

  override fun verifyAccess(token: String): AccessContext =
    throw UnsupportedOperationException("T06 (T1–T5): verify_access se uvodi pod failing test")

  override fun checkSession(accountId: UUID, sid: UUID) =
    throw UnsupportedOperationException("T06 (T6): check_session se uvodi pod failing test")

  override fun lockSessionForWrite(accountId: UUID, sid: UUID) =
    throw UnsupportedOperationException("T06 (T7): lock_session_for_write se uvodi pod failing test")

  override fun revokeSessions(accountId: UUID) =
    throw UnsupportedOperationException("T06 (T8, K1–K2): revoke_sessions se uvodi pod failing test")
}
