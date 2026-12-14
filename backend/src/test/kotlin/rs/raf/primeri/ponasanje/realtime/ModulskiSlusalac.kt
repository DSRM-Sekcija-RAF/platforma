package rs.raf.primeri.ponasanje.realtime

import org.springframework.transaction.event.TransactionalEventListener

/** Zamena za `@ApplicationModuleListener` (Modulith), koji je kao i ova anotacija zasnovan na `@TransactionalEventListener`. */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
@TransactionalEventListener
annotation class ModulskiSlusalac
