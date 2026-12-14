package rs.raf.primeri.suspendovani.realtime

import org.springframework.context.event.EventListener
import rs.raf.primeri.suspendovani.file.ResourceCreated

/** Probni kod za kontrolni test A3: `suspend` slušalac sa drugim JVM imenom vraća događaj, koji bi Spring objavio. */
class SuspendVracaPreimenovan {
  @EventListener
  @JvmName("vratiJvm")
  suspend fun vrati(dogadjaj: ResourceCreated): ResourceCreated = dogadjaj
}
