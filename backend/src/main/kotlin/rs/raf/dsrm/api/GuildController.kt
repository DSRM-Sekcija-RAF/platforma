package rs.raf.dsrm.api

import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import rs.raf.dsrm.auth.AccessContext
import rs.raf.dsrm.auth.Auth
import rs.raf.dsrm.auth.TokenInvalid
import rs.raf.dsrm.guild.Guild
import tools.jackson.core.JacksonException
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.json.JsonMapper
import java.nio.charset.CharacterCodingException
import java.util.UUID

internal class BezPrijave : RuntimeException()
internal class LosZahtev : RuntimeException()
internal class LosId : RuntimeException()

@RestController
@RequestMapping("/api/v1/guilds")
class GuildController(
  private val auth: Auth,
  private val guild: Guild,
  private val tx: TransactionTemplate,
  private val json: JsonMapper,
) {
  @PostMapping
  fun create(request: HttpServletRequest, @RequestBody(required = false) body: ByteArray?): ResponseEntity<Zajednica> {
    val sesija = prijava(request)
    val name = naziv(body)
    val nova = tx.execute {
      auth.lockSessionForWrite(sesija.accountId, sesija.sid)
      guild.create(sesija.accountId, name)
    }
    // Dogovoreni format je JSON. Izbor konvertera posle commit-a ne sme prijaviti neuspešan upis.
    return ResponseEntity.status(HttpStatus.CREATED)
      .contentType(MediaType.APPLICATION_JSON)
      .body(Zajednica(nova.guildId, name, nova.channelId))
  }

  @GetMapping
  fun list(request: HttpServletRequest): ResponseEntity<Stranica> {
    val sesija = prijava(request)
    val limit = request.getParameter("limit")?.let { value ->
      value.toIntOrNull()?.takeIf { it in 1..100 } ?: throw LosZahtev()
    } ?: 20
    val before = request.getParameter("before")?.let(::kursor)
    val page = guild.list(sesija.accountId, before, limit)
    val rezultat = Stranica(page.items.map { Stavka(it.guildId, it.name) }, page.nextBefore)
    return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(rezultat)
  }

  private fun naziv(body: ByteArray?): String {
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
    val name = root.path("name")
    if (!name.isString) throw LosZahtev()
    val trimmed = name.asString().trim()
    if (trimmed.isEmpty() || '\u0000' in trimmed || !Charsets.UTF_8.newEncoder().canEncode(trimmed)) throw LosZahtev()
    return trimmed
  }

  private fun kursor(value: String): UUID {
    val id = try {
      UUID.fromString(value)
    } catch (_: IllegalArgumentException) {
      throw LosId()
    }
    // UUID.fromString prihvata i skraćene oblike poput 1-2-3-4-5.
    if (!id.toString().equals(value, ignoreCase = true)) throw LosId()
    return id
  }

  private fun prijava(request: HttpServletRequest): AccessContext {
    val headers = request.getHeaders(HttpHeaders.AUTHORIZATION)
    if (!headers.hasMoreElements()) throw BezPrijave()
    val header = headers.nextElement()
    if (headers.hasMoreElements() || !header.startsWith("Bearer ", ignoreCase = true)) throw TokenInvalid()
    val token = header.substringAfter(' ').trimStart(' ')
    if (token.isEmpty() || token.any { it.isWhitespace() }) throw TokenInvalid()
    return auth.verifyAccess(token)
  }

  data class Zajednica(val guild_id: UUID, val name: String, val channel_id: UUID)
  data class Stavka(val guild_id: UUID, val name: String)
  data class Stranica(val items: List<Stavka>, val next_before: UUID?)
}
