package rs.raf.primeri.objava.realtime

import org.springframework.context.ApplicationEventPublisher
import rs.raf.primeri.objava.file.ResourceCreated

/** Probni kod za kontrolni test A3: Real-time sam pravi i objavljuje File događaj, a izvor po §5.7 je File. */
class ObjavljujeFileDogadjaj(private val publisher: ApplicationEventPublisher) {
  fun objavi() = publisher.publishEvent(ResourceCreated("primer"))
}
