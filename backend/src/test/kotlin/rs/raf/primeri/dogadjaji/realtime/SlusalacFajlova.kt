package rs.raf.primeri.dogadjaji.realtime

import rs.raf.primeri.dogadjaji.file.ResourceCreated

/** Probni kod za kontrolni test A3: Real-time prima File događaj iz kataloga §5.7, što je dozvoljeno. */
class SlusalacFajlova {
  fun on(dogadjaj: ResourceCreated): String = dogadjaj.resourceId
}
