package rs.raf.dsrm.api

import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import rs.raf.dsrm.auth.Auth
import rs.raf.dsrm.guild.ChannelSummary
import rs.raf.dsrm.guild.Guild
import tools.jackson.databind.json.JsonMapper
import java.util.UUID

/** HTTP rute tekstualnih kanala (§8.2). */
@RestController
@RequestMapping("/api/v1")
class ChannelController(
  private val auth: Auth,
  private val guild: Guild,
  private val tx: TransactionTemplate,
  private val json: JsonMapper,
) {
  data class Kanal(val channel_id: UUID, val guild_id: UUID, val type: String, val name: String, val position: Int)
  data class Stranica(val items: List<Kanal>, val next_before: Int?)

  private fun ChannelSummary.odgovor() = Kanal(channelId, guildId, type, name, position)

  // Posebna podešavanja za čitanje ne menjaju izolaciju transakcija za upis.
  private val citanje = TransactionTemplate(requireNotNull(tx.transactionManager), tx).apply {
    isReadOnly = true
    isolationLevel = TransactionDefinition.ISOLATION_REPEATABLE_READ
  }

  /** Kursor je pozicija poslednjeg prikazanog kanala. Posle brisanja ili pomeranja klijent kreće bez kursora. */
  @GetMapping("/guilds/{g}/channels")
  fun list(request: HttpServletRequest, @PathVariable g: String): ResponseEntity<Stranica> {
    val sesija = prijava(auth, request)
    val id = uuid(g)
    val limit = request.getParameter("limit")?.let { vrednost ->
      vrednost.toIntOrNull()?.takeIf { it in 1..100 } ?: throw LosZahtev()
    } ?: 20
    val before = request.getParameter("before")?.let { vrednost ->
      vrednost.toIntOrNull()?.takeIf { it >= 0 } ?: throw LosZahtev()
    }
    // Prijava odbija neispravan token i bez baze. Važenje sesije ponovo proveravamo
    // u istom snimku baze u kojem Guild proverava članstvo i čita kanale.
    val stranica = citanje.execute {
      auth.checkSession(sesija.accountId, sesija.sid)
      guild.listChannels(sesija.accountId, id, before, limit)
    }
    return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
      .body(Stranica(stranica.items.map { it.odgovor() }, stranica.nextBefore))
  }

  /** Klijent bira naziv, a server tip i sledeću slobodnu poziciju. */
  @PostMapping("/guilds/{g}/channels")
  fun create(
    request: HttpServletRequest,
    @PathVariable g: String,
    @RequestBody(required = false) body: ByteArray?,
  ): ResponseEntity<Kanal> {
    val sesija = prijava(auth, request)
    val id = uuid(g)
    val podaci = jsonObjekat(json, body)
    if (podaci.propertyNames() != setOf("name")) throw LosZahtev()
    val ime = naziv(podaci.path("name"))
    val kanal = tx.execute {
      auth.lockSessionForWrite(sesija.accountId, sesija.sid)
      guild.createChannel(sesija.accountId, id, ime)
    }
    return ResponseEntity.status(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body(kanal.odgovor())
  }

  /** Izmenu vezujemo za ID kanala, nezavisno od tvrdnji klijenta o zajednici. */
  @PatchMapping("/channels/{c}")
  fun update(
    request: HttpServletRequest,
    @PathVariable c: String,
    @RequestBody(required = false) body: ByteArray?,
  ): ResponseEntity<Kanal> {
    val sesija = prijava(auth, request)
    val id = uuid(c)
    val podaci = jsonObjekat(json, body)
    val polja = podaci.propertyNames()
    if (polja.isEmpty() || polja.any { it != "name" && it != "position" }) throw LosZahtev()
    val ime = if ("name" in polja) naziv(podaci.path("name")) else null
    // Izostavljeno polje čuva prethodnu vrednost. Eksplicitni null je neispravan.
    val pozicija = if ("position" in polja) {
      val broj = podaci.path("position")
      if (!broj.isIntegralNumber || !broj.canConvertToInt() || broj.asInt() < 0) throw LosZahtev()
      broj.asInt()
    } else null
    val kanal = tx.execute {
      auth.lockSessionForWrite(sesija.accountId, sesija.sid)
      guild.updateChannel(sesija.accountId, id, ime, pozicija)
    }
    return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(kanal.odgovor())
  }

  /** I poslednji kanal se može obrisati, zajednica ostaje dostupna. */
  @DeleteMapping("/channels/{c}")
  fun delete(request: HttpServletRequest, @PathVariable c: String): ResponseEntity<Void> {
    val sesija = prijava(auth, request)
    val id = uuid(c)
    tx.executeWithoutResult {
      auth.lockSessionForWrite(sesija.accountId, sesija.sid)
      guild.deleteChannel(sesija.accountId, id)
    }
    return ResponseEntity.noContent().build()
  }
}
