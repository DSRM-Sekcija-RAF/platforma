package rs.raf.dsrm.realtime.internal

internal sealed interface ConnectionState {
  data object WaitingForAuth : ConnectionState
  data object Authenticating : ConnectionState
  data object Active : ConnectionState
  data object PingPending : ConnectionState
  data object WaitingForPong : ConnectionState

  sealed interface Terminal : ConnectionState
  data class Closed(val code: Int) : Terminal
  data class Stopped(val cause: Throwable?) : Terminal
}
