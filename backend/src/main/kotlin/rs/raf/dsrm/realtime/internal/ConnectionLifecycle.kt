package rs.raf.dsrm.realtime.internal

import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Jedan životni ciklus po vezi (§7.5). Transport prosleđuje događaje i proverava rokove.
 * Promene stanja su serijalizovane po vezi. Signali se izvršavaju sinhrono van monitora,
 * mogu stići sa različitih niti i moraju biti kratki, bez čekanja i bacanja izuzetaka.
 * Vlasnik pri obradi zahteva za ping proverava da li je veza i dalje u PingPending.
 */
internal class ConnectionLifecycle(
  private val clock: TimeSource,
  private val onPing: () -> Unit,
  private val onFinish: (ConnectionState.Terminal) -> Unit,
) {
  // Otvaranje, zatim aktivacija, pa poslednji poslati ping. Pong ne pomera sledeći otkucaj.
  private var intervalStart = clock.markNow()

  @Volatile
  var state: ConnectionState = ConnectionState.WaitingForAuth
    private set

  fun checkTimeouts() = transition {
    when (state) {
      ConnectionState.WaitingForAuth ->
        if (intervalStart.elapsedNow() >= AUTH_TIMEOUT) ConnectionState.Closed(AUTH_TIMEOUT_CODE) else return
      ConnectionState.Active ->
        if (intervalStart.elapsedNow() >= PING_INTERVAL) ConnectionState.PingPending else return
      ConnectionState.WaitingForPong ->
        if (intervalStart.elapsedNow() >= PONG_TIMEOUT) ConnectionState.Closed(PONG_TIMEOUT_CODE) else return
      ConnectionState.Authenticating, ConnectionState.PingPending, is ConnectionState.Terminal -> return
    }
  }

  fun authReceived() = transition {
    if (state != ConnectionState.WaitingForAuth) return
    // Pri istom vremenu redosled ulaza (okvir ili tajmer) određuje pozivalac.
    if (intervalStart.elapsedNow() > AUTH_TIMEOUT) ConnectionState.Closed(AUTH_TIMEOUT_CODE)
    else ConnectionState.Authenticating
  }

  fun authAccepted() = transition {
    if (state != ConnectionState.Authenticating) return
    intervalStart = clock.markNow()
    ConnectionState.Active
  }

  fun pingSent() = transition {
    if (state != ConnectionState.PingPending) return
    intervalStart = clock.markNow()
    ConnectionState.WaitingForPong
  }

  fun pongReceived() = transition {
    if (state != ConnectionState.WaitingForPong) return
    if (intervalStart.elapsedNow() > PONG_TIMEOUT) ConnectionState.Closed(PONG_TIMEOUT_CODE)
    else ConnectionState.Active
  }

  fun bufferOverflow() = transition { ConnectionState.Closed(SLOW_CONSUMER_CODE) }

  fun stop(cause: Throwable? = null) = transition { ConnectionState.Stopped(cause) }

  // Isti monitor koristi ConnectionSender pri preuzimanju sledećeg okvira za obradu.
  private inline fun transition(next: () -> ConnectionState) {
    val changed = synchronized(this) {
      if (state is ConnectionState.Terminal) return
      next().also { state = it }
    }
    when (changed) {
      ConnectionState.PingPending -> if (state == changed) onPing()
      is ConnectionState.Terminal -> onFinish(changed)
      else -> Unit
    }
  }

  private companion object {
    val AUTH_TIMEOUT = 5.seconds
    val PING_INTERVAL = 30.seconds
    val PONG_TIMEOUT = 10.seconds
    const val AUTH_TIMEOUT_CODE = 4001
    const val PONG_TIMEOUT_CODE = 4003
    const val SLOW_CONSUMER_CODE = 4007
  }
}
