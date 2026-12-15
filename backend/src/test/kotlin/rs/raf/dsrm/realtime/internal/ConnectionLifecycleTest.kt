package rs.raf.dsrm.realtime.internal

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/** T14a, S1–S4: rokovi veze i kodovi zatvaranja uz kontrolisani sat (MVP_arhitektura §7.5, §8.3 i §9.4). */
class ConnectionLifecycleTest {

  private val clock = TestTimeSource()
  private val closeCodes = mutableListOf<Int>()
  private var pings = 0
  private val connection = ConnectionLifecycle(clock, onPing = { pings++ }) { reason ->
    closeCodes.add((reason as ConnectionState.Closed).code)
  }

  @Test
  fun `S1 veza bez auth okvira posle 5 sekundi zatvara se samo jednom kodom 4001`() {
    assertThat(connection.state).isEqualTo(ConnectionState.WaitingForAuth)
    clock += 4999.milliseconds
    connection.checkTimeouts()
    assertThat(connection.state).isEqualTo(ConnectionState.WaitingForAuth)
    assertThat(closeCodes).isEmpty()

    clock += 1.milliseconds
    connection.checkTimeouts()
    assertThat(connection.state).isEqualTo(ConnectionState.Closed(4001))
    assertThat(closeCodes).containsExactly(4001)

    clock += 60.seconds
    connection.checkTimeouts()
    connection.authReceived()
    assertThat(connection.state).isEqualTo(ConnectionState.Closed(4001))
    assertThat(closeCodes).containsExactly(4001)
    assertThat(pings).isZero()
  }

  @Test
  fun `S2 blagovremeni auth aktivira vezu i kada se provera zavrsi posle roka`() {
    clock += 4999.milliseconds
    connection.authReceived()
    assertThat(connection.state).isEqualTo(ConnectionState.Authenticating)
    clock += 2.milliseconds
    connection.checkTimeouts()
    assertThat(connection.state).isEqualTo(ConnectionState.Authenticating)

    connection.authAccepted()
    connection.checkTimeouts()
    assertThat(connection.state).isEqualTo(ConnectionState.Active)
    assertThat(closeCodes).isEmpty()
  }

  @Test
  fun `S2 zakasneli auth zatvara vezu kodom 4001 i kada provera roka kasni`() {
    clock += 5001.milliseconds
    connection.authReceived()
    connection.authAccepted()
    assertThat(connection.state).isEqualTo(ConnectionState.Closed(4001))
    assertThat(closeCodes).containsExactly(4001)
  }

  @Test
  fun `S3 izostanak pong odgovora 10 sekundi posle pinga zatvara vezu kodom 4003`() {
    clock += 2.seconds
    connection.authReceived()
    connection.authAccepted()
    clock += 29999.milliseconds
    connection.checkTimeouts()
    assertThat(pings).isZero()

    clock += 1.milliseconds
    connection.checkTimeouts()
    connection.checkTimeouts()
    assertThat(pings).isEqualTo(1)
    connection.pingSent()
    clock += 9999.milliseconds
    connection.checkTimeouts()
    assertThat(connection.state).isEqualTo(ConnectionState.WaitingForPong)
    assertThat(closeCodes).isEmpty()

    clock += 1.milliseconds
    connection.checkTimeouts()
    assertThat(connection.state).isEqualTo(ConnectionState.Closed(4003))
    assertThat(closeCodes).containsExactly(4003)

    clock += 60.seconds
    connection.checkTimeouts()
    assertThat(pings).isEqualTo(1)
    assertThat(closeCodes).containsExactly(4003)
  }

  @Test
  fun `S4 blagovremeni pong cuva vezu i raspored narednog otkucaja`() {
    connection.authReceived()
    connection.authAccepted()
    clock += 30.seconds
    connection.checkTimeouts()
    connection.pingSent()
    clock += 9999.milliseconds
    connection.pongReceived()
    assertThat(connection.state).isEqualTo(ConnectionState.Active)

    clock += 1.milliseconds
    connection.checkTimeouts()
    assertThat(closeCodes).isEmpty()
    clock += 19999.milliseconds
    connection.checkTimeouts()
    assertThat(pings).isEqualTo(1)
    clock += 1.milliseconds
    connection.checkTimeouts()
    assertThat(pings).isEqualTo(2)
    connection.pingSent()
    assertThat(connection.state).isEqualTo(ConnectionState.WaitingForPong)
    assertThat(closeCodes).isEmpty()

    clock += 10.seconds
    connection.checkTimeouts()
    assertThat(closeCodes).containsExactly(4003)
  }

  @Test
  fun `S4 zakasneli pong ne moze da obnovi vezu zatvorenu kodom 4003`() {
    connection.authReceived()
    connection.authAccepted()
    clock += 30.seconds
    connection.checkTimeouts()
    connection.pingSent()
    clock += 10001.milliseconds
    connection.pongReceived()
    assertThat(connection.state).isEqualTo(ConnectionState.Closed(4003))
    connection.pongReceived()
    connection.checkTimeouts()
    assertThat(connection.state).isEqualTo(ConnectionState.Closed(4003))
    assertThat(closeCodes).containsExactly(4003)
  }

  @ParameterizedTest(name = "S9 ping poslat u 37 s, pong u 44 s = {0}")
  @ValueSource(booleans = [false, true])
  fun `S9 rok za pong tece od potvrde slanja odlozenog pinga`(odgovor: Boolean) {
    connection.authReceived()
    connection.authAccepted()
    clock += 30.seconds
    connection.checkTimeouts()
    clock += 6.seconds
    connection.checkTimeouts()
    assertThat(connection.state).isEqualTo(ConnectionState.PingPending)
    assertThat(pings).isEqualTo(1)

    clock += 1.seconds
    connection.pingSent()
    clock += 3.seconds
    connection.checkTimeouts()
    assertThat(connection.state).isEqualTo(ConnectionState.WaitingForPong)
    clock += 4.seconds
    if (odgovor) connection.pongReceived()
    clock += 2999.milliseconds
    connection.checkTimeouts()
    assertThat(closeCodes).isEmpty()
    clock += 1.milliseconds
    connection.checkTimeouts()
    if (odgovor) {
      assertThat(connection.state).isEqualTo(ConnectionState.Active)
      assertThat(closeCodes).isEmpty()
    } else {
      assertThat(connection.state).isEqualTo(ConnectionState.Closed(4003))
      assertThat(closeCodes).containsExactly(4003)
    }
    assertThat(pings).isEqualTo(1)
  }

  @Test
  fun `S14 prerani dogadjaji i duple potvrde ne pomeraju rokove`() {
    connection.authAccepted()
    connection.pingSent()
    connection.pongReceived()
    assertThat(connection.state).isEqualTo(ConnectionState.WaitingForAuth)
    connection.authReceived()
    connection.authReceived()
    connection.pongReceived()
    assertThat(connection.state).isEqualTo(ConnectionState.Authenticating)
    connection.authAccepted()
    clock += 29.seconds
    connection.authReceived()
    connection.authAccepted()
    connection.pongReceived()
    connection.pingSent()
    assertThat(connection.state).isEqualTo(ConnectionState.Active)
    assertThat(pings).isZero()
    clock += 1.seconds
    connection.checkTimeouts()
    assertThat(connection.state).isEqualTo(ConnectionState.PingPending)
    assertThat(pings).isEqualTo(1)
    connection.pingSent()
    clock += 9.seconds
    connection.pingSent()
    connection.authAccepted()
    assertThat(closeCodes).isEmpty()
    clock += 1.seconds
    connection.checkTimeouts()
    assertThat(closeCodes).containsExactly(4003)
  }

  @Test
  fun `S18 dogadjaji posle zatvaranja ne obnavljaju vezu niti menjaju prvi kod`() {
    clock += 5.seconds
    connection.checkTimeouts()
    connection.authReceived()
    connection.authAccepted()
    connection.pingSent()
    connection.pongReceived()
    connection.bufferOverflow()
    connection.stop()
    clock += 30.seconds
    connection.checkTimeouts()
    assertThat(connection.state).isEqualTo(ConnectionState.Closed(4001))
    assertThat(closeCodes).containsExactly(4001)
    assertThat(pings).isZero()
  }
}
