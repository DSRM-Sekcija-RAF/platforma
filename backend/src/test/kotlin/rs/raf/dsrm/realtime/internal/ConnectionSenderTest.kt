package rs.raf.dsrm.realtime.internal

import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatIllegalArgumentException
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/** T14a, ograničen bafer i nezavisna dostava po vezi (MVP_arhitektura §7.5, §9.4 i §10.3). */
@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionSenderTest {

  private fun recordCodes(codes: MutableList<Int>): (ConnectionState.Terminal) -> Unit = { reason ->
    when (reason) {
      is ConnectionState.Closed -> codes.add(reason.code)
      // runTest na kraju otkazuje i veze koje su ostale aktivne.
      is ConnectionState.Stopped -> assertThat(reason.cause).isInstanceOf(CancellationException::class.java)
    }
  }

  @Test
  fun `S5 prelivanje bafera zatvara samo sporu vezu kodom 4007 dok druga prima okvire redom`() = runTest {
    val clock = TestTimeSource()
    val slowGate = CompletableDeferred<Unit>()
    val slowStarted = mutableListOf<Int>()
    val slowClosed = mutableListOf<Int>()
    val fastDelivered = mutableListOf<Int>()
    val fastClosed = mutableListOf<Int>()
    val slow = ConnectionSender<Int>(
      backgroundScope, clock, capacity = 2, onPing = {}, onFinish = recordCodes(slowClosed),
    ) { frame ->
      slowStarted.add(frame)
      slowGate.await()
    }
    val fast = ConnectionSender<Int>(
      backgroundScope, clock, capacity = 2, onPing = {}, onFinish = recordCodes(fastClosed),
    ) { frame ->
      fastDelivered.add(frame)
    }

    for (sender in listOf(slow, fast)) {
      sender.lifecycle.authReceived()
      sender.lifecycle.authAccepted()
      assertThat(sender.trySend(1)).isTrue()
    }
    runCurrent()
    assertThat(slowStarted).containsExactly(1)
    assertThat(fastDelivered).containsExactly(1)

    // Prvi okvir je već preuzet. Oba mesta u redu su slobodna.
    for (frame in 2..3) {
      assertThat(slow.trySend(frame)).isTrue()
      assertThat(fast.trySend(frame)).isTrue()
    }
    runCurrent()
    assertThat(slow.lifecycle.state).isEqualTo(ConnectionState.Active)
    assertThat(slowClosed).isEmpty()
    assertThat(fastDelivered).containsExactly(1, 2, 3)

    assertThat(slow.trySend(4)).isFalse()
    assertThat(slow.lifecycle.state).isEqualTo(ConnectionState.Closed(4007))
    assertThat(slow.trySend(5)).isFalse()
    assertThat(slowClosed).containsExactly(4007)
    assertThat(fast.trySend(4)).isTrue()
    runCurrent()
    assertThat(slowGate.isCompleted).isFalse()
    assertThat(fastDelivered).containsExactly(1, 2, 3, 4)
    assertThat(fast.lifecycle.state).isEqualTo(ConnectionState.Active)
    assertThat(fastClosed).isEmpty()

    slowGate.complete(Unit)
    runCurrent()
    assertThat(slowStarted).containsExactly(1)
    assertThat(slowClosed).containsExactly(4007)
  }

  @Test
  fun `S5 posle prelivanja bafera od 256 okvira istek roka za pong ne menja kod 4007`() = runTest {
    val clock = TestTimeSource()
    val closed = mutableListOf<Int>()
    val delivered = mutableListOf<Int>()
    val sender = ConnectionSender<Int>(backgroundScope, clock, onPing = {}, onFinish = recordCodes(closed)) {
      delivered.add(it)
    }
    val connection = sender.lifecycle
    connection.authReceived()
    connection.authAccepted()
    clock += 30.seconds
    connection.checkTimeouts()
    connection.pingSent()
    assertThat(connection.state).isEqualTo(ConnectionState.WaitingForPong)

    // Raspoređivač još nije pokrenuo potrošača. Svi okviri su u redu.
    for (frame in 1..256) assertThat(sender.trySend(frame)).isTrue()
    assertThat(closed).isEmpty()
    assertThat(sender.trySend(257)).isFalse()
    clock += 10.seconds
    connection.checkTimeouts()
    connection.pongReceived()
    runCurrent()
    assertThat(connection.state).isEqualTo(ConnectionState.Closed(4007))
    assertThat(closed).containsExactly(4007)
    assertThat(delivered).isEmpty()
  }

  @Test
  fun `S6 prelivanje otkazuje suspendovano slanje pre oslobadjanja prepreke`() = runTest {
    val gate = CompletableDeferred<Unit>()
    val events = mutableListOf<String>()
    val closed = mutableListOf<Int>()
    val sender = ConnectionSender<Int>(
      backgroundScope, TestTimeSource(), capacity = 1, onPing = {}, onFinish = recordCodes(closed),
    ) { frame ->
      events.add("početak $frame")
      try {
        gate.await()
        events.add("uspeh")
      } catch (cancelled: CancellationException) {
        events.add("otkazano")
        throw cancelled
      } finally {
        events.add("kraj")
      }
    }
    sender.lifecycle.authReceived()
    sender.lifecycle.authAccepted()
    assertThat(sender.trySend(1)).isTrue()
    runCurrent()
    assertThat(events).containsExactly("početak 1")

    assertThat(sender.trySend(2)).isTrue()
    assertThat(sender.trySend(3)).isFalse()
    runCurrent()
    assertThat(gate.isCompleted).isFalse()
    assertThat(events).containsExactly("početak 1", "otkazano", "kraj")
    assertThat(closed).containsExactly(4007)
  }

  @Test
  fun `S7 greska slanja zavrsava vezu i zaustavlja otkucaj`() = runTest {
    val clock = TestTimeSource()
    val parent = SupervisorJob()
    val errors = mutableListOf<Throwable>()
    val handler = CoroutineExceptionHandler { _, e -> errors.add(e) }
    val scope = CoroutineScope(parent + StandardTestDispatcher(testScheduler) + handler)
    val failure = IOException("prekid slanja")
    val started = mutableListOf<Int>()
    val reasons = mutableListOf<ConnectionState.Terminal>()
    var pings = 0
    try {
      val sender = ConnectionSender<Int>(scope, clock, onPing = { pings++ }, onFinish = reasons::add) {
        started.add(it)
        throw failure
      }
      sender.lifecycle.authReceived()
      sender.lifecycle.authAccepted()
      assertThat(sender.trySend(1)).isTrue()
      assertThat(sender.trySend(2)).isTrue()
      runCurrent()
      assertThat(parent.children.toList()).isEmpty()
      assertThat(errors).isEmpty()
      assertThat(sender.trySend(3)).isFalse()
      assertThat(started).containsExactly(1)
      clock += 30.seconds
      sender.lifecycle.checkTimeouts()
      assertThat(pings).isZero()
      sender.lifecycle.stop()
      assertThat(reasons).containsExactly(ConnectionState.Stopped(failure))
      assertThat(sender.lifecycle.state).isEqualTo(reasons.single())
    } finally {
      parent.cancel()
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = [true, false])
  fun `S8 otkazivanje roditelja zaustavlja vezu i pre pokretanja slanja`(prePokretanja: Boolean) = runTest {
    val parent = Job()
    val clock = TestTimeSource()
    val scope = CoroutineScope(parent + StandardTestDispatcher(testScheduler))
    val reasons = mutableListOf<ConnectionState.Terminal>()
    val started = mutableListOf<Int>()
    var pings = 0
    if (prePokretanja) parent.cancel()
    val sender = ConnectionSender<Int>(scope, clock, onPing = { pings++ }, onFinish = reasons::add) {
      started.add(it)
    }
    sender.lifecycle.authReceived()
    sender.lifecycle.authAccepted()
    if (!prePokretanja) {
      runCurrent()
      assertThat(sender.trySend(1)).isTrue()
      parent.cancel()
    }
    runCurrent()
    assertThat(parent.isCompleted).isTrue()
    assertThat(sender.trySend(2)).isFalse()
    assertThat(started).isEmpty()
    clock += 30.seconds
    sender.lifecycle.checkTimeouts()
    assertThat(pings).isZero()
    assertThat(reasons).hasSize(1)
    assertThat((reasons.single() as ConnectionState.Stopped).cause).isInstanceOf(CancellationException::class.java)
    assertThat(sender.lifecycle.state).isEqualTo(reasons.single())
  }

  @ParameterizedTest
  @ValueSource(ints = [4001, 4003])
  fun `S17 istek roka prazni red i S18 kasniji pokusaji ne menjaju razlog`(code: Int) = runTest {
    val clock = TestTimeSource()
    val codes = mutableListOf<Int>()
    val started = mutableListOf<Int>()
    val sender = ConnectionSender<Int>(backgroundScope, clock, capacity = 1, onPing = {}, onFinish = recordCodes(codes)) {
      started.add(it)
    }
    val connection = sender.lifecycle
    if (code == 4003) {
      connection.authReceived()
      connection.authAccepted()
      clock += 30.seconds
      connection.checkTimeouts()
      connection.pingSent()
    }
    assertThat(sender.trySend(1)).isTrue()
    clock += if (code == 4001) 5.seconds else 10.seconds
    connection.checkTimeouts()
    assertThat(sender.trySend(2)).isFalse()
    connection.bufferOverflow()
    runCurrent()
    assertThat(started).isEmpty()
    assertThat(codes).containsExactly(code)
    assertThat(connection.state).isEqualTo(ConnectionState.Closed(code))
  }

  @Test
  fun `S18 vlasnik prekida aktivnu vezu sa punim redom samo jednom`() = runTest {
    val reasons = mutableListOf<ConnectionState.Terminal>()
    val started = mutableListOf<Int>()
    val gate = CompletableDeferred<Unit>()
    val sender = ConnectionSender<Int>(
      backgroundScope, TestTimeSource(), capacity = 1, onPing = {}, onFinish = reasons::add,
    ) {
      started.add(it)
      gate.await()
    }
    sender.lifecycle.authReceived()
    sender.lifecycle.authAccepted()
    assertThat(sender.trySend(1)).isTrue()
    runCurrent()
    assertThat(sender.trySend(2)).isTrue()
    sender.lifecycle.stop()
    sender.lifecycle.stop(IOException())
    sender.lifecycle.bufferOverflow()
    runCurrent()
    assertThat(gate.isCompleted).isFalse()
    assertThat(started).containsExactly(1)
    assertThat(sender.trySend(3)).isFalse()
    assertThat(reasons).containsExactly(ConnectionState.Stopped(null))
    assertThat(sender.lifecycle.state).isEqualTo(reasons.single())
  }

  @Test
  fun `S10 greska jedne veze ne otkazuje drugu pod istim roditeljem`() = runTest {
    val parent = Job()
    val errors = mutableListOf<Throwable>()
    val handler = CoroutineExceptionHandler { _, e -> errors.add(e) }
    val scope = CoroutineScope(parent + StandardTestDispatcher(testScheduler) + handler)
    val clock = TestTimeSource()
    val failure = IOException("prekid A")
    val reasonsA = mutableListOf<ConnectionState.Terminal>()
    val reasonsB = mutableListOf<ConnectionState.Terminal>()
    val delivered = mutableListOf<Int>()
    try {
      val a = ConnectionSender<Int>(scope, clock, onPing = {}, onFinish = reasonsA::add) { throw failure }
      val b = ConnectionSender<Int>(scope, clock, onPing = {}, onFinish = reasonsB::add) { delivered.add(it) }
      for (sender in listOf(a, b)) {
        sender.lifecycle.authReceived()
        sender.lifecycle.authAccepted()
      }
      assertThat(b.trySend(1)).isTrue()
      runCurrent()
      assertThat(a.trySend(1)).isTrue()
      runCurrent()
      assertThat(parent.isActive).isTrue()
      assertThat(errors).isEmpty()
      assertThat(reasonsA).containsExactly(ConnectionState.Stopped(failure))
      assertThat(b.trySend(2)).isTrue()
      runCurrent()
      assertThat(delivered).containsExactly(1, 2)
      assertThat(reasonsB).isEmpty()
      parent.cancel()
      runCurrent()
      assertThat(parent.isCompleted).isTrue()
      assertThat(b.trySend(3)).isFalse()
      assertThat(reasonsB).hasSize(1)
      assertThat((reasonsB.single() as ConnectionState.Stopped).cause).isInstanceOf(CancellationException::class.java)
      assertThat(reasonsA).containsExactly(ConnectionState.Stopped(failure))
    } finally {
      parent.cancel()
    }
  }

  @Test
  fun `S11 ping i zavrsetak ne drze monitor veze`() = runTest {
    val clock = TestTimeSource()
    val locks = mutableListOf<Boolean>()
    lateinit var sender: ConnectionSender<Int>
    sender = ConnectionSender(
      backgroundScope, clock, capacity = 1,
      onPing = { locks.add(Thread.holdsLock(sender.lifecycle)) },
      onFinish = { locks.add(Thread.holdsLock(sender.lifecycle)) },
    ) {}
    sender.lifecycle.authReceived()
    sender.lifecycle.authAccepted()
    clock += 30.seconds
    sender.lifecycle.checkTimeouts()
    assertThat(sender.trySend(1)).isTrue()
    assertThat(sender.trySend(2)).isFalse()
    assertThat(locks).containsExactly(false, false)
  }

  @Test
  fun `S11 zadrzan signal na drugoj niti ne sprecava proizvodjaca da nastavi ka B`() = runTest {
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    val clock = TestTimeSource()
    val delivered = mutableListOf<Int>()
    val a = ConnectionSender<Int>(backgroundScope, clock, capacity = 1, onPing = {}, onFinish = {
      entered.countDown()
      release.await(5, TimeUnit.SECONDS)
    }) {}
    val b = ConnectionSender<Int>(backgroundScope, clock, onPing = {}, onFinish = {}) { delivered.add(it) }
    for (sender in listOf(a, b)) {
      sender.lifecycle.authReceived()
      sender.lifecycle.authAccepted()
    }
    assertThat(a.trySend(1)).isTrue()
    Executors.newSingleThreadExecutor().use { pool ->
      val overflow = pool.submit<Boolean> { a.trySend(2) }
      try {
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue()
        assertThat(a.trySend(3)).isFalse()
        assertThat(b.trySend(3)).isTrue()
        runCurrent()
        assertThat(delivered).containsExactly(3)
        assertThat(overflow.isDone).isFalse()
      } finally {
        release.countDown()
      }
      assertThat(overflow.get(5, TimeUnit.SECONDS)).isFalse()
    }
  }

  @Test
  fun `S11 istovremeni istek i prelivanje cuvaju samo prvi razlog`() = runTest {
    val clock = TestTimeSource()
    val reasons = ConcurrentLinkedQueue<ConnectionState.Terminal>()
    val started = mutableListOf<Int>()
    val sender = ConnectionSender<Int>(backgroundScope, clock, capacity = 1, onPing = {}, onFinish = reasons::add) {
      started.add(it)
    }
    val connection = sender.lifecycle
    connection.authReceived()
    connection.authAccepted()
    clock += 30.seconds
    connection.checkTimeouts()
    connection.pingSent()
    assertThat(sender.trySend(1)).isTrue()
    clock += 10.seconds
    val results = simultaneously(2) {
      if (it == 0) {
        connection.checkTimeouts()
        false
      } else sender.trySend(2)
    }
    assertThat(results.last()).isEqualTo(false)
    runCurrent()
    assertThat(reasons).hasSize(1)
    assertThat(reasons.single()).isIn(ConnectionState.Closed(4003), ConnectionState.Closed(4007))
    assertThat(connection.state).isEqualTo(reasons.single())
    assertThat(started).isEmpty()
  }

  @Test
  fun `S16d otvoren bafer bez potrosaca prihvata tacno dva od osam konkurentnih upisa`() {
    val buffer = OutboundBuffer<Int>(2)
    try {
      val results = simultaneously(8) { buffer.trySend(it) }

      assertThat(results.count { it.isSuccess }).isEqualTo(2)
      assertThat(results.count { it.isFailure && !it.isClosed }).isEqualTo(6)
    } finally {
      buffer.cancel()
    }
  }

  @Test
  fun `S16a oba upisa uspevaju i veza ostaje aktivna do prelivanja`() = runTest {
    val connection = SlowConnection(backgroundScope)

    val results = simultaneously(2) { connection.sender.trySend(it) }

    assertThat(results).containsExactly(true, true)
    assertThat(connection.sender.lifecycle.state).isEqualTo(ConnectionState.Active)
    assertThat(connection.reasons).isEmpty()
    assertThat(connection.started).isEmpty()
  }

  @Test
  fun `S16b sest konkurentnih upisa u pun bafer zatvara vezu jednom kodom 4007`() = runTest {
    val connection = SlowConnection(backgroundScope)
    // Obe ponude moraju da se završe pre druge faze. Potrošač još ne dobija kontrolu.
    assertThat(simultaneously(2) { connection.sender.trySend(it) }).containsExactly(true, true)
    assertThat(connection.sender.lifecycle.state).isEqualTo(ConnectionState.Active)
    assertThat(connection.reasons).isEmpty()

    val results = simultaneously(6) { connection.sender.trySend(it + 2) }
    runCurrent()

    assertThat(results).hasSize(6).containsOnly(false)
    connection.assertClosedWithoutDelivery()
  }

  @Test
  fun `S16c konkurentni proizvodjaci ne prelaze kapacitet i zatvaraju jednom`() = runTest {
    val connection = SlowConnection(backgroundScope)

    val results = simultaneously(8) { connection.sender.trySend(it) }
    runCurrent()

    // Za razliku od S16b, otkazivanje može da prekine upis u već rezervisano mesto.
    assertThat(results).hasSize(8)
    assertThat(results.count { it }).isLessThanOrEqualTo(2)
    connection.assertClosedWithoutDelivery()
  }

  @Test
  fun `R5 otkazivanje u prvoj dostavi sprecava predaju sledeceg spremnog okvira`() = runTest {
    val parent = Job()
    val scope = CoroutineScope(parent + StandardTestDispatcher(testScheduler))
    val started = mutableListOf<Int>()
    val reasons = mutableListOf<ConnectionState.Terminal>()
    val sender = ConnectionSender<Int>(
      scope, TestTimeSource(), capacity = 2, onPing = {}, onFinish = reasons::add,
    ) { frame ->
      started.add(frame)
      if (frame == 1) parent.cancel()
    }
    sender.lifecycle.authReceived()
    sender.lifecycle.authAccepted()
    assertThat(sender.trySend(1)).isTrue()
    assertThat(sender.trySend(2)).isTrue()
    runCurrent()
    assertThat(started).containsExactly(1)
    assertThat(parent.isCompleted).isTrue()
    assertThat(reasons).hasSize(1)
    assertThat((reasons.single() as ConnectionState.Stopped).cause).isInstanceOf(CancellationException::class.java)
  }

  @ParameterizedTest(name = "N1 zatvaranje kodom {0}")
  @ValueSource(ints = [4007, 4003])
  fun `N1 drugi okvir ne zapocinje posle terminalnog prelaza`(code: Int) {
    val runs = 2000
    var lateStarts = 0
    val expected = ConnectionState.Closed(code)
    Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { dispatcher ->
      repeat(runs) {
        val clock = TestTimeSource()
        val parent = Job()
        val started = CountDownLatch(1)
        val done = CountDownLatch(1)
        val reasons = ConcurrentLinkedQueue<ConnectionState.Terminal>()
        var observed: ConnectionState? = null
        var sendingUnderLock = false
        parent.invokeOnCompletion { done.countDown() }
        lateinit var sender: ConnectionSender<Int>
        sender = ConnectionSender(
          CoroutineScope(parent + dispatcher), clock, capacity = 1, onPing = {}, onFinish = reasons::add,
        ) { frame ->
          if (frame == 1) {
            sendingUnderLock = Thread.holdsLock(sender.lifecycle)
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            started.countDown()
            // Čekamo objavu stanja, bez suspenzije koja bi već proverila otkazivanje.
            while (sender.lifecycle.state !is ConnectionState.Terminal) {
              if (System.nanoTime() - deadline >= 0) return@ConnectionSender
              Thread.onSpinWait()
            }
            observed = sender.lifecycle.state
          } else {
            lateStarts++
          }
        }
        try {
          val connection = sender.lifecycle
          connection.authReceived()
          connection.authAccepted()
          if (code == 4003) {
            clock += 30.seconds
            connection.checkTimeouts()
            connection.pingSent()
          }
          assertThat(sender.trySend(1)).isTrue()
          assertThat(started.await(5, TimeUnit.SECONDS)).isTrue()
          assertThat(sendingUnderLock).isFalse()
          assertThat(sender.trySend(2)).isTrue()
          if (code == 4007) {
            assertThat(sender.trySend(3)).isFalse()
          } else {
            clock += 10.seconds
            connection.checkTimeouts()
          }
          parent.complete()
          assertThat(done.await(5, TimeUnit.SECONDS)).isTrue()
          assertThat(observed).isEqualTo(expected)
          assertThat(connection.state).isEqualTo(expected)
          assertThat(reasons).containsExactly(expected)
        } finally {
          parent.cancel()
        }
      }
    }
    assertThat(lateStarts).describedAs("Početak drugog okvira posle $code u $runs pokušaja").isZero()
  }

  @ParameterizedTest
  @ValueSource(ints = [0, Channel.CONFLATED, Channel.BUFFERED, Channel.UNLIMITED])
  fun `S15 odbija nepozitivan ili neogranicen kapacitet`(capacity: Int) {
    assertThatIllegalArgumentException().isThrownBy { OutboundBuffer<Int>(capacity) }
  }

  @Test
  fun `N2 otkazani bafer odbacuje prihvacene okvire i odbija novi upis`() = runTest {
    val buffer = OutboundBuffer<Int>(2)
    assertThat(buffer.trySend(1).isSuccess).isTrue()
    assertThat(buffer.trySend(2).isSuccess).isTrue()

    buffer.cancel()

    assertThat(buffer.trySend(3).isClosed).isTrue()
    val read = runCatching { buffer.iterator().hasNext() }
    assertThat(read.exceptionOrNull()).isInstanceOf(CancellationException::class.java)
  }

  @Test
  fun `S15 najmanji dozvoljeni bafer prihvata jedan okvir`() {
    val buffer = OutboundBuffer<Int>(1)
    assertThat(buffer.trySend(1).isSuccess).isTrue()
    val result = buffer.trySend(2)
    assertThat(result.isFailure).isTrue()
    assertThat(result.isClosed).isFalse()
    buffer.cancel()
  }

  private class SlowConnection(scope: CoroutineScope) {
    val reasons = ConcurrentLinkedQueue<ConnectionState.Terminal>()
    val started = mutableListOf<Int>()
    val sender = ConnectionSender<Int>(
      scope, TestTimeSource(), capacity = 2, onPing = {}, onFinish = reasons::add,
    ) { started.add(it) }

    init {
      sender.lifecycle.authReceived()
      sender.lifecycle.authAccepted()
    }

    fun assertClosedWithoutDelivery() {
      assertThat(sender.lifecycle.state).isEqualTo(ConnectionState.Closed(4007))
      assertThat(sender.trySend(9)).isFalse()
      assertThat(reasons).containsExactly(ConnectionState.Closed(4007))
      assertThat(started).isEmpty()
    }
  }

  // Rok služi samo kao zaštita od zaglavljivanja testa. Sat veze se ne pomera.
  private fun <T> simultaneously(count: Int, action: (Int) -> T): List<T> {
    val barrier = CyclicBarrier(count)
    return Executors.newFixedThreadPool(count).use { pool ->
      val tasks = List(count) { index ->
        pool.submit<T> {
          barrier.await(5, TimeUnit.SECONDS)
          action(index)
        }
      }
      tasks.map { it.get(5, TimeUnit.SECONDS) }
    }
  }
}
