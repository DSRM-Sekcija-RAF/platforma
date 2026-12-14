package rs.raf.primeri.ponasanje.realtime

import rs.raf.primeri.ponasanje.file.ResourceCreated

/** Probni kod za kontrolni test A3: slušalac sa anotacijom zasnovanom na `@EventListener` vraća vrednost. */
class VracaIzModulskogSlusaoca {
  @ModulskiSlusalac
  fun on(dogadjaj: ResourceCreated): String = dogadjaj.resourceId
}
