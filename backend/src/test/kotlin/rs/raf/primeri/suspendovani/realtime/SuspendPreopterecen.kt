package rs.raf.primeri.suspendovani.realtime

import org.springframework.context.event.EventListener
import rs.raf.primeri.suspendovani.file.ResourceCreated

/** Probni kod za kontrolni test A3: `suspend` slušalac sa `Unit` uz nepovezano preopterećenje koje vraća vrednost; dozvoljeno. */
class SuspendPreopterecen {
  @EventListener
  suspend fun on(dogadjaj: ResourceCreated) {
    println(dogadjaj.resourceId)
  }

  suspend fun on(tekst: String): String = tekst
}
