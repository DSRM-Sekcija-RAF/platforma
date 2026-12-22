package rs.raf.primeri.guild

import org.springframework.modulith.events.ApplicationModuleListener
import org.springframework.stereotype.Component
import rs.raf.dsrm.guild.MemberJoined
import rs.raf.dsrm.guild.MemberLeft
import rs.raf.dsrm.guild.MemberRoleChanged
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Probni trajni slušalac događaja članstva (T09, §5.7). Pravi slušaoci dolaze sa Real-time-om. Bez slušaoca registar
 * ne pamti događaj, pa ni provera atomarnosti nema šta da vidi.
 */
@Component
class PrijemClanstva {
  val usli = CopyOnWriteArrayList<MemberJoined>()
  val izasli = CopyOnWriteArrayList<MemberLeft>()
  val promenjeni = CopyOnWriteArrayList<MemberRoleChanged>()

  @ApplicationModuleListener
  fun usao(dogadjaj: MemberJoined) {
    usli.add(dogadjaj)
  }

  @ApplicationModuleListener
  fun izasao(dogadjaj: MemberLeft) {
    izasli.add(dogadjaj)
  }

  @ApplicationModuleListener
  fun promenjen(dogadjaj: MemberRoleChanged) {
    promenjeni.add(dogadjaj)
  }

  /** Svi primljeni događaji jedne zajednice, redom po vrsti. */
  fun zajednice(guildId: UUID): List<Any> =
    usli.filter { it.guildId == guildId } + izasli.filter { it.guildId == guildId } +
      promenjeni.filter { it.guildId == guildId }
}
