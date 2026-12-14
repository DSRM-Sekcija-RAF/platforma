package rs.raf.dsrm.realtime.internal

import kotlinx.coroutines.channels.Channel

internal class OutboundBuffer<T>(capacity: Int) {
  init {
    require(capacity in 1 until Channel.UNLIMITED) { "Kapacitet mora biti pozitivan i ograničen" }
  }

  private val frames = Channel<T>(capacity)

  fun trySend(frame: T) = frames.trySend(frame)

  fun cancel() = frames.cancel()

  operator fun iterator() = frames.iterator()
}
