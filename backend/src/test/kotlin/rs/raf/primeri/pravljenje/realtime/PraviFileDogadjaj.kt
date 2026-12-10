package rs.raf.primeri.pravljenje.realtime

import rs.raf.primeri.pravljenje.file.ResourceCreated

/** Pravi File događaj, a ne objavljuje ga: konstruktor klase događaja sam ruši proveru. */
class PraviFileDogadjaj {
  fun napravi() = ResourceCreated("r1")
}
