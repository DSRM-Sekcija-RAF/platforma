package rs.raf.primeri.reference.realtime

import org.springframework.context.event.EventListener
import rs.raf.primeri.reference.file.ResourceCreated

/** Probni kod za kontrolni test A3: `suspend` slušalac vraća događaj, koji bi Spring objavio. */
class SuspendVracaDogadjaj {
  @EventListener
  suspend fun on(dogadjaj: ResourceCreated): ResourceCreated = dogadjaj.getRevision("new")
}
