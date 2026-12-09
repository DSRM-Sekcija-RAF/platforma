package rs.raf.primeri.ponasanje.realtime

import org.springframework.context.ApplicationEventPublisher
import org.springframework.context.event.EventListener
import rs.raf.primeri.ponasanje.file.ResourceCreated

/** Probni kod za kontrolni test A3: Real-time objavljuje nov File događaj koji mu napravi metoda događaja. */
class ObjavljujeReviziju(private val publisher: ApplicationEventPublisher) {
  @EventListener
  fun on(dogadjaj: ResourceCreated) {
    publisher.publishEvent(dogadjaj.getRevision("revision"))
  }
}
