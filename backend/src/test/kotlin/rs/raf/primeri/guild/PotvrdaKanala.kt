package rs.raf.primeri.guild

import org.springframework.modulith.events.ApplicationModuleListener
import org.springframework.stereotype.Component
import rs.raf.dsrm.guild.ChannelCreated
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/** S9 radi sa ograničenim pravima, bez dodatnih tabela za posao slušaoca. */
@Component
class PotvrdaKanala {
  val kanali = CopyOnWriteArrayList<UUID>()

  @ApplicationModuleListener
  fun potvrdi(dogadjaj: ChannelCreated) {
    kanali.add(dogadjaj.channelId)
  }
}
