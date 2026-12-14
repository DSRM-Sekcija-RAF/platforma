package rs.raf.primeri.reference.realtime

import java.util.function.Function
import rs.raf.primeri.reference.file.ResourceCreated

/** Probni kod za kontrolni test A3: Real-time pravi File događaj preko reference na konstruktor. */
class ReferencaNaKonstruktor {
  fun napravi(id: String): ResourceCreated = Function<String, ResourceCreated>(::ResourceCreated).apply(id)
}
