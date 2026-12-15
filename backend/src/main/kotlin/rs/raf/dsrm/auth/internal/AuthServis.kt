package rs.raf.dsrm.auth.internal

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import org.springframework.context.ApplicationEventPublisher
import org.springframework.dao.DuplicateKeyException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import rs.raf.dsrm.auth.AccessContext
import rs.raf.dsrm.auth.AccountDisabled
import rs.raf.dsrm.auth.Auth
import rs.raf.dsrm.auth.EmailTaken
import rs.raf.dsrm.auth.InvalidCredentials
import rs.raf.dsrm.auth.PrijavaRezultat
import rs.raf.dsrm.auth.SessionRevoked
import rs.raf.dsrm.auth.TokenRevoked
import rs.raf.dsrm.users.Users

/**
 * Implementacija javnog API-ja Auth modula (§8.1, §7.1).
 */
@Service
class AuthServis(
  private val jdbc: JdbcTemplate,
  private val jwt: JwtPomocnik,
  private val heser: LozinkaHeser,
  private val rateLimiter: RateLimiter,
  private val transakcija: TransactionTemplate,
  private val users: Users,
  private val dogadjaji: ApplicationEventPublisher,
) : Auth {

  private val slucajno = SecureRandom()

  @Transactional
  override fun register(email: String, password: String, displayName: String) {
    val ocisceniEmail = ValidacijaUnosa.normalizujEmail(email)
    val nfcLozinka = ValidacijaUnosa.normalizujLozinku(password, minTacaka = 15)
    val hes = heser.hesiraj(nfcLozinka)
    val nalogId = ValidacijaUnosa.noviUuidV7()

    // Jedinstvenost čuva indeks lower(email) u bazi (§6.3); konflikt se prevodi u EmailTaken.
    try {
      jdbc.update(
        "insert into auth.account (id, email, password_hash, status) values (?, ?, ?, 'active')",
        nalogId,
        ocisceniEmail,
        hes,
      )
    } catch (_: DuplicateKeyException) {
      throw EmailTaken()
    }

    // Isti id i ista transakcija (§7.1, odluka 22a): neuspeh profila poništava upis naloga.
    users.createProfile(nalogId, displayName)
  }

  override fun login(email: String, password: String, ipKey: String): PrijavaRezultat {
    val ocisceniEmail = ValidacijaUnosa.normalizujEmail(email)
    val nfcLozinka = ValidacijaUnosa.normalizujLozinku(password, minTacaka = 1)
    val emailKljuc = ocisceniEmail.lowercase()

    // Korak 1 (§7.1): ograničenje brzine pre čitanja baze i provere lozinke.
    rateLimiter.dozvoli(emailKljuc, ipKey)

    // Korak 2 (§7.1): učitavanje po lower(email) i Argon2id van upisne transakcije.
    val nalog = jdbc.query(
      "select id, password_hash from auth.account where lower(email) = ?",
      { rs, _ -> rs.getObject("id", UUID::class.java) to rs.getString("password_hash") },
      emailKljuc,
    ).firstOrNull()

    if (nalog == null) {
      heser.proveriLazni(nfcLozinka)
      rateLimiter.zabeleziNeuspeh(emailKljuc, ipKey)
      throw InvalidCredentials()
    }

    val (nalogId, sacuvaniHes) = nalog
    if (!heser.odgovara(nfcLozinka, sacuvaniHes)) {
      rateLimiter.zabeleziNeuspeh(emailKljuc, ipKey)
      throw InvalidCredentials()
    }

    // Korak 3–4 (§7.1, odluka 58): brava nad redom naloga, provera statusa, upis sesije i last_login_at.
    val (sid, refreshToken) = transakcija.execute {
      val status = jdbc.queryForObject(
        "select status from auth.account where id = ? for update",
        String::class.java,
        nalogId,
      )
      if (status != "active") {
        throw AccountDisabled()
      }

      val siroviBajtovi = ByteArray(32).also { slucajno.nextBytes(it) }
      val tokenTekst = Base64.getUrlEncoder().withoutPadding().encodeToString(siroviBajtovi)
      val hesTokena = MessageDigest.getInstance("SHA-256").digest(siroviBajtovi)
      val novaSesijaId = ValidacijaUnosa.noviUuidV7()

      jdbc.update(
        "insert into auth.session (id, account_id, refresh_token_hash, expires_at) values (?, ?, ?, now() + interval '7 days')",
        novaSesijaId,
        nalogId,
        hesTokena,
      )
      jdbc.update(
        "update auth.account set last_login_at = now(), updated_at = now() where id = ?",
        nalogId,
      )
      novaSesijaId to tokenTekst
    }

    // Korak 5 (§7.1): posle commit-a izdaje se access token i vraća par tokena.
    val accessToken = jwt.potpisi(nalogId, sid)
    return PrijavaRezultat(accessToken, refreshToken, TRAJANJE_SESIJE_SEKUNDI)
  }

  override fun verifyAccess(token: String): AccessContext {
    // Korak 1 (§7.1): potpis i istek bez baze (TokenInvalid / TokenExpired).
    val tvrdnje = jwt.verifikuj(token)
    // Korak 2 (§7.1): jedan PK upit nad sesijom, bez keša; identitet izvire iz kolona reda.
    val sesija = ucitajSesiju(tvrdnje.sid, zakljucaj = false)
    if (sesija == null || sesija.accountId != tvrdnje.sub || !sesija.vazeca) {
      throw TokenRevoked()
    }
    return AccessContext(sesija.accountId, sesija.id)
  }

  override fun checkSession(accountId: UUID, sid: UUID) {
    val sesija = ucitajSesiju(sid, zakljucaj = false)
    if (sesija == null || sesija.accountId != accountId || !sesija.vazeca) {
      throw TokenRevoked()
    }
  }

  @Transactional(propagation = Propagation.MANDATORY)
  override fun lockSessionForWrite(accountId: UUID, sid: UUID) {
    // FOR SHARE drži deljenu bravu do kraja transakcije pozivaoca i blokira konkurentni UPDATE opoziva (§7.2).
    val sesija = ucitajSesiju(sid, zakljucaj = true)
    if (sesija == null || sesija.accountId != accountId || !sesija.vazeca) {
      throw TokenRevoked()
    }
  }

  @Transactional
  override fun revokeSessions(accountId: UUID) {
    // Redosled iz §7.1: brava na redu naloga → status disabled → opoziv aktivnih sesija → događaji.
    jdbc.queryForList("select id from auth.account where id = ? for update", UUID::class.java, accountId)
    jdbc.update("update auth.account set status = 'disabled', updated_at = now() where id = ?", accountId)
    val opozvane = jdbc.queryForList(
      "update auth.session set revoked_at = now(), updated_at = now() where account_id = ? and revoked_at is null returning id",
      UUID::class.java,
      accountId,
    )
    opozvane.filterNotNull().forEach { sid -> dogadjaji.publishEvent(SessionRevoked(sid, accountId)) }
  }

  private data class RedSesije(val id: UUID, val accountId: UUID, val vazeca: Boolean)

  private fun ucitajSesiju(sid: UUID, zakljucaj: Boolean): RedSesije? {
    val sql = if (zakljucaj) {
      "select id, account_id, (revoked_at is null and expires_at > now()) as vazeca from auth.session where id = ? for share"
    } else {
      "select id, account_id, (revoked_at is null and expires_at > now()) as vazeca from auth.session where id = ?"
    }
    return jdbc.query(sql, { rs, _ ->
      RedSesije(
        id = rs.getObject("id", UUID::class.java),
        accountId = rs.getObject("account_id", UUID::class.java),
        vazeca = rs.getBoolean("vazeca"),
      )
    }, sid).firstOrNull()
  }

  private companion object {
    const val TRAJANJE_SESIJE_SEKUNDI = 7L * 24 * 3600
  }
}
