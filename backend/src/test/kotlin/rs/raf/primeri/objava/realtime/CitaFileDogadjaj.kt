package rs.raf.primeri.objava.realtime

import rs.raf.primeri.objava.file.ResourceCreated

/** Probni kod za kontrolni test A3: Real-time prima File događaj i čita njegova polja, što je dozvoljeno. */
class CitaFileDogadjaj {
  fun on(dogadjaj: ResourceCreated): String = "${dogadjaj.resourceId} ${dogadjaj.component1()} $dogadjaj"
}
