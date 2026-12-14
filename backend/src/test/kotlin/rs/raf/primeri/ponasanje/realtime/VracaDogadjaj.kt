package rs.raf.primeri.ponasanje.realtime

import org.springframework.context.event.EventListener
import rs.raf.primeri.ponasanje.file.ResourceCreated

/** Probni kod za kontrolni test A3: Spring objavljuje povratnu vrednost slušaoca kao nov događaj. */
class VracaDogadjaj {
  @EventListener
  fun on(dogadjaj: ResourceCreated): ResourceCreated = dogadjaj.getRevision("revision")
}
