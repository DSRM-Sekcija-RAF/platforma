package rs.raf.dsrm.api

import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import rs.raf.dsrm.auth.Auth
import rs.raf.dsrm.guild.Guild
import tools.jackson.databind.json.JsonMapper
import java.text.Normalizer
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.UUID

internal class BezPrijave : RuntimeException()
internal class LosZahtev : RuntimeException()
internal class LosId : RuntimeException()

/**
 * Rute zajednica (§8.2). Zaštićena izmena: API sloj otvara transakciju, zaključava sesiju, a Guild u istoj transakciji
 * proverava dozvolu i menja svoje redove (§7.2 „Konkurentnost”).
 */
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
    val sesija = prijava(auth, request)
    val name = naziv(body)
    val nova = tx.execute {
      auth.lockSessionForWrite(sesija.accountId, sesija.sid)
      guild.create(sesija.accountId, name)
    }!!
    // Dogovoreni format je JSON. Izbor konvertera posle commit-a ne sme prijaviti neuspešan upis.
    return ResponseEntity.status(HttpStatus.CREATED)
      .contentType(MediaType.APPLICATION_JSON)
      .body(Zajednica(nova.guildId, name, nova.channelId))
  }

  @GetMapping
  fun list(request: HttpServletRequest): ResponseEntity<Stranica> {
    val sesija = prijava(auth, request)
    val limit = request.getParameter("limit")?.let { value ->
      value.toIntOrNull()?.takeIf { it in 1..100 } ?: throw LosZahtev()
    } ?: 20
    val before = request.getParameter("before")?.let(::uuid)
    val page = guild.list(sesija.accountId, before, limit)
    val rezultat = Stranica(page.items.map { Stavka(it.guildId, it.name) }, page.nextBefore)
    return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(rezultat)
  }

  /** Nov poziv (§7.2): telo `{expires_at?}`; bez roka poziv važi dok se ne opozove (T09, #26). */
  @PostMapping("/{g}/invites")
  fun createInvite(
    request: HttpServletRequest,
    @PathVariable g: String,
    @RequestBody(required = false) body: ByteArray?,
  ): ResponseEntity<Poziv> {
    val sesija = prijava(auth, request)
    val guildId = uuid(g)
    val rok = rok(body)
    val poziv = tx.execute {
      auth.lockSessionForWrite(sesija.accountId, sesija.sid)
      guild.createInvite(sesija.accountId, guildId, rok)
    }!!
    return ResponseEntity.status(HttpStatus.CREATED)
      .contentType(MediaType.APPLICATION_JSON)
      .body(Poziv(poziv.code, poziv.expiresAt?.toString()))
  }

  /** Dodela uloge (§7.2): telo `{role: Administrator | Član}`; telo se proverava pre prava (T09, #26). */
  @PutMapping("/{g}/members/{u}/role")
  fun changeRole(
    request: HttpServletRequest,
    @PathVariable g: String,
    @PathVariable u: String,
    @RequestBody(required = false) body: ByteArray?,
  ): ResponseEntity<Uloga> {
    val sesija = prijava(auth, request)
    val guildId = uuid(g)
    val userId = uuid(u)
    val role = jsonObjekat(json, body).path("role")
    if (!role.isString || role.asString() !in DODELJIVE_ULOGE) throw LosZahtev()
    val upisana = tx.execute {
      auth.lockSessionForWrite(sesija.accountId, sesija.sid)
      guild.changeRole(sesija.accountId, guildId, userId, role.asString())
    }!!
    return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(Uloga(userId, upisana))
  }

  /** Napuštanje (§7.2). Doslovna putanja ima prednost nad `/{g}/members/{u}`. */
  @DeleteMapping("/{g}/members/me")
  fun leave(request: HttpServletRequest, @PathVariable g: String): ResponseEntity<Void> {
    val sesija = prijava(auth, request)
    val guildId = uuid(g)
    tx.executeWithoutResult {
      auth.lockSessionForWrite(sesija.accountId, sesija.sid)
      guild.leave(sesija.accountId, guildId)
    }
    return ResponseEntity.noContent().build()
  }

  /** Uklanjanje člana (§7.2). */
  @DeleteMapping("/{g}/members/{u}")
  fun removeMember(request: HttpServletRequest, @PathVariable g: String, @PathVariable u: String): ResponseEntity<Void> {
    val sesija = prijava(auth, request)
    val guildId = uuid(g)
    val userId = uuid(u)
    tx.executeWithoutResult {
      auth.lockSessionForWrite(sesija.accountId, sesija.sid)
      guild.removeMember(sesija.accountId, guildId, userId)
    }
    return ResponseEntity.noContent().build()
  }

  private fun naziv(body: ByteArray?): String {
    val name = jsonObjekat(json, body).path("name")
    if (!name.isString) throw LosZahtev()
    val ulaz = name.asString()
    // trim() bi uklonio i zabranjene znakove na krajevima, npr. prelom reda.
    if (ulaz.any(::zabranjenZnak) || !Charsets.UTF_8.newEncoder().canEncode(ulaz)) throw LosZahtev()
    val nfc = Normalizer.normalize(ulaz.trim(), Normalizer.Form.NFC)
    if (nfc.codePointCount(0, nfc.length) !in 1..80) throw LosZahtev()
    return nfc
  }

  /**
   * Rok poziva iz tela (T09, #26): bez tela ili bez polja nema roka; inače ISO 8601 sa pomakom, strogo posle
   * sadašnjeg trenutka. Čuva se do mikrosekunde, koliko pamti `timestamptz`.
   */
  private fun rok(body: ByteArray?): Instant? {
    if (body == null || body.isEmpty()) return null
    val polje = jsonObjekat(json, body).path("expires_at")
    if (polje.isMissingNode || polje.isNull) return null
    if (!polje.isString) throw LosZahtev()
    val rok = try {
      OffsetDateTime.parse(polje.asString()).toInstant().truncatedTo(ChronoUnit.MICROS)
    } catch (_: DateTimeParseException) {
      throw LosZahtev()
    }
    if (!rok.isAfter(Instant.now())) throw LosZahtev()
    return rok
  }

  private fun zabranjenZnak(c: Char): Boolean = when (c) {
    '\u2028', '\u2029' -> true
    // Unicode Bidi_Control (§6.5). Ostali znakovi formatiranja, poput ZWJ u emoji, ostaju dozvoljeni.
    '\u061C', '\u200E', '\u200F', in '\u202A'..'\u202E', in '\u2066'..'\u2069' -> true
    else -> c.isISOControl()
  }

  data class Zajednica(val guild_id: UUID, val name: String, val channel_id: UUID)
  data class Stavka(val guild_id: UUID, val name: String)
  data class Stranica(val items: List<Stavka>, val next_before: UUID?)
  data class Poziv(val code: String, val expires_at: String?)
  data class Uloga(val user_id: UUID, val role: String)

  private companion object {
    /** §7.2 „Dodela uloge”; nazivi kao u `guild.role.name` (T09, #26). */
    val DODELJIVE_ULOGE = setOf("Administrator", "Član")
  }
}
