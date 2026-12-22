package rs.raf.dsrm.api

import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import rs.raf.dsrm.auth.Auth
import rs.raf.dsrm.guild.Forbidden
import rs.raf.dsrm.guild.Guild
import rs.raf.dsrm.users.Users
import java.util.UUID

/**
 * Tuđi profil (§7.1, §8.1): API sloj prvo zove `Guild.sharesGuild`, pa tek onda `Users.getProfiles`. Users ne
 * proverava dozvole i ne zove Guild, jer bi poziv Users → Guild napravio ciklus (§4.3).
 */
@RestController
@RequestMapping("/api/v1/users")
class UsersController(
  private val auth: Auth,
  private val guild: Guild,
  private val users: Users,
) {
  /** Sopstveni profil se vidi bez provere, kao `/users/me` (T09, #26); nepostojeći korisnik daje 403. */
  @GetMapping("/{id}")
  fun profil(request: HttpServletRequest, @PathVariable id: String): ResponseEntity<Profil> {
    val sesija = prijava(auth, request)
    val userId = uuid(id)
    if (userId != sesija.accountId && !guild.sharesGuild(sesija.accountId, userId)) throw Forbidden()
    val profil = users.getProfiles(listOf(userId)).singleOrNull() ?: throw Forbidden()
    return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(Profil(profil.userId, profil.displayName))
  }

  data class Profil(val user_id: UUID, val display_name: String)
}
