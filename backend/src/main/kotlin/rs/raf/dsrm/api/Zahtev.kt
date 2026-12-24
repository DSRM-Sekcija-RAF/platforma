package rs.raf.dsrm.api

import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpHeaders
import rs.raf.dsrm.auth.AccessContext
import rs.raf.dsrm.auth.Auth
import rs.raf.dsrm.auth.TokenInvalid
import tools.jackson.core.JacksonException
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.nio.charset.CharacterCodingException
import java.text.Normalizer
import java.util.UUID

/** Zajedničko čitanje zahteva u API sloju (T08, T09): prijava, ID iz putanje i JSON telo. */

/** Identitet iz `Authorization: Bearer` (§8.2); bez zaglavlja `unauthenticated`, inače provera tokena u Auth-u. */
internal fun prijava(auth: Auth, request: HttpServletRequest): AccessContext {
  val headers = request.getHeaders(HttpHeaders.AUTHORIZATION)
  if (!headers.hasMoreElements()) throw BezPrijave()
  val header = headers.nextElement()
  if (headers.hasMoreElements() || !header.startsWith("Bearer ", ignoreCase = true)) throw TokenInvalid()
  val token = header.substringAfter(' ').trimStart(' ')
  if (token.isEmpty() || token.any { it.isWhitespace() }) throw TokenInvalid()
  return auth.verifyAccess(token)
}

/** UUID u kanonskom obliku, inače 400 `invalid_id` (§9.3). */
internal fun uuid(value: String): UUID {
  val id = try {
    UUID.fromString(value)
  } catch (_: IllegalArgumentException) {
    throw LosId()
  }
  // UUID.fromString prihvata i skraćene oblike poput 1-2-3-4-5.
  if (!id.toString().equals(value, ignoreCase = true)) throw LosId()
  return id
}

/** Jedan JSON objekat u strogom UTF-8, bez viška na kraju; inače 400 `invalid_request`. */
internal fun jsonObjekat(json: JsonMapper, body: ByteArray?): JsonNode {
  if (body == null) throw LosZahtev()
  val root = try {
    val tekst = body.decodeToString(throwOnInvalidSequence = true)
    if (tekst.isBlank()) throw LosZahtev()
    json.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(tekst)
  } catch (_: CharacterCodingException) {
    throw LosZahtev()
  } catch (_: JacksonException) {
    throw LosZahtev()
  }
  if (!root.isObject) throw LosZahtev()
  return root
}

/** Naziv zajednice i kanala: zabrane se proveravaju pre skraćivanja i NFC normalizacije. */
internal fun naziv(name: JsonNode): String {
  if (!name.isString) throw LosZahtev()
  val ulaz = name.asString()
  // trim() bi uklonio i zabranjene znakove na krajevima, npr. prelom reda.
  if (ulaz.any(::zabranjenZnak) || !Charsets.UTF_8.newEncoder().canEncode(ulaz)) throw LosZahtev()
  val nfc = Normalizer.normalize(ulaz.trim(), Normalizer.Form.NFC)
  if (nfc.codePointCount(0, nfc.length) !in 1..80) throw LosZahtev()
  return nfc
}

private fun zabranjenZnak(c: Char): Boolean = when (c) {
  '\u2028', '\u2029' -> true
  // Unicode Bidi_Control (§6.5). Ostali znakovi formatiranja, poput ZWJ u emoji, ostaju dozvoljeni.
  '\u061C', '\u200E', '\u200F', in '\u202A'..'\u202E', in '\u2066'..'\u2069' -> true
  else -> c.isISOControl()
}
