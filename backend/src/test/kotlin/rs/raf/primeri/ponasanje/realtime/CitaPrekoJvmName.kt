package rs.raf.primeri.ponasanje.realtime

import org.springframework.context.event.EventListener
import rs.raf.primeri.ponasanje.file.ResourceCreated

/** Probni kod za kontrolni test A3: Real-time čita svojstva događaja, i ono sa drugim JVM imenom; dozvoljeno. */
class CitaPrekoJvmName {
  @EventListener
  fun on(dogadjaj: ResourceCreated) {
    println("${dogadjaj.identifier} ${dogadjaj.resourceId}")
  }
}
