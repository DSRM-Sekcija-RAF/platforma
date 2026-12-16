package rs.raf.dsrm.auth.internal

import io.jsonwebtoken.ExpiredJwtException
import io.jsonwebtoken.JwsHeader
import io.jsonwebtoken.JwtException
import io.jsonwebtoken.Jwts
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.Date
import java.util.UUID
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import org.springframework.stereotype.Component
import rs.raf.dsrm.auth.TokenExpired
import rs.raf.dsrm.auth.TokenInvalid

/**
 * Potpisivanje i provera pristupnog JWT-a (MVP_arhitektura §7.1): HMAC-SHA256, `kid` u zaglavlju
 * za rotaciju ključeva, rok važenja 15 minuta. Ne dira bazu.
 */
@Component
class JwtPomocnik(private val podesavanja: JwtKljuci) {

  data class Tvrdnje(val sub: UUID, val sid: UUID)

  // Dekodirani ključevi po kid-u; prazna mapa je dozvoljena kad kontekst ne koristi JWT rute.
  private val tajne: Map<String, SecretKey> = podesavanja.kljuci.mapValues { (_, b64) ->
    val bajtovi = Base64.getDecoder().decode(b64)
    SecretKeySpec(bajtovi, "HmacSHA256")
  }

  private val parser = Jwts.parser()
    .keyLocator { zaglavlje ->
      val jws = zaglavlje as? JwsHeader ?: throw TokenInvalid()
      if (jws.algorithm != "HS256") throw TokenInvalid()
      val kid = jws.keyId ?: throw TokenInvalid()
      tajne[kid] ?: throw TokenInvalid()
    }
    .build()

  /** Izdaje pristupni JWT potpisan aktivnim `kid` ključem sa rokom od 15 minuta. */
  fun potpisi(accountId: UUID, sid: UUID, sada: Instant = Instant.now()): String {
    val kid = podesavanja.kidAktivni
    val kljuc = tajne[kid] ?: error("Aktivni JWT ključ '$kid' nije podešen (dsrm.auth.jwt.*)")
    val istek = Date.from(sada.plus(TRAJANJE))
    return Jwts.builder()
      .header().keyId(kid).and()
      .subject(accountId.toString())
      .claim("sid", sid.toString())
      .expiration(istek)
      .signWith(kljuc, Jwts.SIG.HS256)
      .compact()
  }

  /** Proverava potpis, algoritam, `kid` i istek bez baze: baca [TokenInvalid] ili [TokenExpired]. */
  fun verifikuj(token: String): Tvrdnje {
    val payload = try {
      parser.parseSignedClaims(token).payload
    } catch (e: ExpiredJwtException) {
      // jjwt proverava potpis pre roka isteka, pa ovde stiže samo ispravno potpisan istekao token.
      throw TokenExpired()
    } catch (e: TokenInvalid) {
      throw e
    } catch (e: JwtException) {
      throw TokenInvalid()
    } catch (e: IllegalArgumentException) {
      throw TokenInvalid()
    }

    val sub = runCatching { UUID.fromString(payload.subject) }.getOrNull() ?: throw TokenInvalid()
    val sid = runCatching { UUID.fromString(payload.get("sid", String::class.java)) }.getOrNull() ?: throw TokenInvalid()
    return Tvrdnje(sub, sid)
  }

  private companion object {
    val TRAJANJE: Duration = Duration.ofMinutes(15)
  }
}
