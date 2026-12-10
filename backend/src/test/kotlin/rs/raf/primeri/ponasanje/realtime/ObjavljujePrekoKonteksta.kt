package rs.raf.primeri.ponasanje.realtime

import org.springframework.context.ApplicationContext
import org.springframework.context.event.EventListener
import rs.raf.primeri.ponasanje.file.ResourceCreated

/** Probni kod za kontrolni test A3: Real-time ponovo objavljuje primljeni događaj preko ApplicationContext-a. */
class ObjavljujePrekoKonteksta(private val kontekst: ApplicationContext) {
  @EventListener
  fun on(dogadjaj: ResourceCreated) {
    kontekst.publishEvent(dogadjaj)
  }
}
