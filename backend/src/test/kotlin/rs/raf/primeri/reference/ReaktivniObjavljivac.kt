package rs.raf.primeri.reference

/** Zamena za reaktivni `TransactionalEventPublisher` (Reactor nije u projektu): objava preko tipa koji nije `ApplicationEventPublisher`. */
class ReaktivniObjavljivac {
  fun publishEvent(dogadjaj: Any) = dogadjaj
}
