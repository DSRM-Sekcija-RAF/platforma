package rs.raf.primeri.reference.realtime

import org.springframework.context.event.EventListener
import rs.raf.primeri.reference.ReaktivniObjavljivac
import rs.raf.primeri.reference.file.ResourceCreated

/** Probni kod za kontrolni test A3: Real-time objavljuje preko tipa koji nije `ApplicationEventPublisher`. */
class ObjavaKrozDrugiTip(private val objavljivac: ReaktivniObjavljivac) {
  @EventListener
  fun on(dogadjaj: ResourceCreated) {
    objavljivac.publishEvent(dogadjaj.getRevision("new"))
  }
}
