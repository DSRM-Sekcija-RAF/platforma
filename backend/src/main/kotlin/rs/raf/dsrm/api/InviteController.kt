package rs.raf.dsrm.api

import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import rs.raf.dsrm.auth.Auth
import rs.raf.dsrm.guild.Guild
import java.util.UUID

/** Rute poziva po kodu (§8.2). Poziv se uvek traži po kodu (§6.5). */
@RestController
@RequestMapping("/api/v1/invites")
class InviteController(
  private val auth: Auth,
  private val guild: Guild,
  private val tx: TransactionTemplate,
) {
  /** Opoziv: ponovljen opoziv i opoziv isteklog poziva takođe vraćaju 204 (T09, #26). */
  @DeleteMapping("/{code}")
  fun revoke(request: HttpServletRequest, @PathVariable code: String): ResponseEntity<Void> {
    val sesija = prijava(auth, request)
    tx.executeWithoutResult {
      auth.lockSessionForWrite(sesija.accountId, sesija.sid)
      guild.revokeInvite(sesija.accountId, code)
    }
    return ResponseEntity.noContent().build()
  }

  /** Pridruživanje (§7.2): 201 nov član ili povratak iz `left`, 200 već aktivan član. */
  @PostMapping("/{code}/join")
  fun join(request: HttpServletRequest, @PathVariable code: String): ResponseEntity<Clanstvo> {
    val sesija = prijava(auth, request)
    val ulaz = tx.execute {
      auth.lockSessionForWrite(sesija.accountId, sesija.sid)
      guild.join(sesija.accountId, code)
    }!!
    return ResponseEntity.status(if (ulaz.created) HttpStatus.CREATED else HttpStatus.OK)
      .contentType(MediaType.APPLICATION_JSON)
      .body(Clanstvo(ulaz.guildId, ulaz.role))
  }

  data class Clanstvo(val guild_id: UUID, val role: String)
}
