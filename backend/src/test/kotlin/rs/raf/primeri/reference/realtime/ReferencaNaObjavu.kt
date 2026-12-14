package rs.raf.primeri.reference.realtime

import java.util.function.Consumer
import org.springframework.context.ApplicationEventPublisher
import org.springframework.context.event.EventListener
import rs.raf.primeri.reference.file.ResourceCreated

/** Probni kod za kontrolni test A3: Real-time objavljuje preko reference na `publishEvent`, bez direktnog poziva. */
class ReferencaNaObjavu(private val bus: ApplicationEventPublisher) {
  @EventListener
  fun on(dogadjaj: ResourceCreated) {
    val objavi = Consumer<Any>(bus::publishEvent)
    objavi.accept(dogadjaj.getRevision("new"))
  }
}
