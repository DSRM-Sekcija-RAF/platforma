package rs.raf.primeri.objava.realtime

import org.springframework.context.ApplicationEventPublisher
import rs.raf.primeri.objava.file.ResourceCreated

/** Probni kod za kontrolni test A3: Real-time od primljenog File događaja pravi nov (`copy`) i objavljuje ga. */
class KopiraFileDogadjaj(private val publisher: ApplicationEventPublisher) {
  fun on(dogadjaj: ResourceCreated) = publisher.publishEvent(dogadjaj.copy(resourceId = "drugi"))
}
