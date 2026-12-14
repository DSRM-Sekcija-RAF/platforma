package rs.raf.primeri.suspendovani.realtime

import org.springframework.context.event.EventListener
import rs.raf.primeri.suspendovani.file.ResourceCreated

/** Probni kod za kontrolni test A3: `suspend` slušalac sa `Unit` i drugim JVM imenom; dozvoljeno. */
class SuspendJvmName {
  @EventListener
  @JvmName("onJvm")
  suspend fun on(dogadjaj: ResourceCreated) {
    println(dogadjaj.resourceId)
  }
}
