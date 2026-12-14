package rs.raf.primeri.reference.realtime

import org.springframework.context.event.EventListener
import rs.raf.primeri.reference.file.ResourceCreated

/** Probni kod za kontrolni test A3: `suspend` slušalac koji ne vraća vrednost (`Unit`); `open` kao Spring bean, pa Kotlin pravi i `$suspendImpl`. */
open class SuspendBezVrednosti {
  @EventListener
  open suspend fun on(dogadjaj: ResourceCreated) {
    println(dogadjaj.resourceId)
  }
}
