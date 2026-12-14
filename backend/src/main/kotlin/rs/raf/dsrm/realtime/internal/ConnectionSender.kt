package rs.raf.dsrm.realtime.internal

import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** Jedna korutina po vezi. Samo ona poziva suspendujući izlaz [send]. */
internal class ConnectionSender<T>(
  scope: CoroutineScope,
  clock: TimeSource,
  capacity: Int = 256,
  onPing: () -> Unit,
  onFinish: (ConnectionState.Terminal) -> Unit,
  send: suspend (T) -> Unit,
) {
  private val buffer = OutboundBuffer<T>(capacity)
  val lifecycle = ConnectionLifecycle(clock, onPing) { reason ->
    cancelDelivery()
    onFinish(reason)
  }
  private val worker = scope.launch {
    try {
      drain(send)
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (failure: Exception) {
      lifecycle.stop(failure)
    }
  }

  init {
    worker.invokeOnCompletion { cause -> lifecycle.stop(cause) }
  }

  private suspend fun drain(send: suspend (T) -> Unit) {
    val frames = buffer.iterator()
    // hasNext može da suspenduje i izdvoji okvir iz kanala. On još čeka odobrenje.
    while (frames.hasNext()) {
      val frame = synchronized(lifecycle) {
        if (lifecycle.state is ConnectionState.Terminal) return
        // next preuzima spreman okvir za obradu pod istim monitorom kao transition.
        frames.next()
      }
      currentCoroutineContext().ensureActive()
      send(frame)
    }
  }

  private fun cancelDelivery() {
    worker.cancel()
    buffer.cancel()
  }

  fun trySend(frame: T): Boolean {
    if (!worker.isActive || lifecycle.state is ConnectionState.Terminal) return false
    val result = buffer.trySend(frame)
    if (result.isFailure && !result.isClosed) lifecycle.bufferOverflow()
    return result.isSuccess
  }
}
