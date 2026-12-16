package rs.raf.dsrm.message.internal

import org.junit.jupiter.api.BeforeEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import rs.raf.dsrm.TestcontainersConfiguration
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

@SpringBootTest
@Import(TestcontainersConfiguration::class)
abstract class MessageDatabaseTest {
  @Autowired protected lateinit var jdbc: JdbcTemplate
  @Autowired protected lateinit var tx: TransactionTemplate

  protected val channel = UUID.randomUUID()
  protected val guild = UUID.randomUUID()
  protected val author = UUID.randomUUID()
  protected val id = UUID.randomUUID()

  @BeforeEach
  fun prepareChannel() {
    jdbc.update(
      "insert into message.channel_state (channel_id, guild_id, last_seq, last_message_at) values (?, ?, 10, now())",
      channel, guild,
    )
  }

  protected fun prepareMessage(revision: Long = 0, seq: Long = 7) {
    jdbc.update(
      """insert into message.message (id, channel_id, guild_id, seq, author_id, client_id, body, revision)
         values (?, ?, ?, ?, ?, ?, 'Prvi tekst', ?)""",
      id, channel, guild, seq, author, UUID.randomUUID(), revision,
    )
  }

  protected fun message() = jdbc.queryForMap("select * from message.message where id=?", id)

  protected fun channelState() = jdbc.queryForMap("select * from message.channel_state where channel_id=?", channel)

  protected fun reads() = jdbc.queryForList("select * from message.read_state where channel_id=? order by user_id", channel)

  // A drži bravu dok PostgreSQL ne potvrdi da baš A blokira B. Pauza samo ograničava učestalost upita.
  protected fun <T> concurrent(
    first: () -> T,
    second: () -> T,
    rollbackFirst: Boolean = false,
  ): Pair<T?, T?> {
    val worker = Executors.newSingleThreadExecutor()
    try {
      val pid = CompletableFuture<Int>()
      lateinit var pending: Future<T?>
      val a = tx.execute { status ->
        val result = first()
        pending = worker.submit<T?> {
          tx.execute {
            jdbc.execute("set local lock_timeout = '12s'")
            pid.complete(requireNotNull(jdbc.queryForObject("select pg_backend_pid()", Int::class.java)))
            second()
          }
        }
        val other = pid.get(5, TimeUnit.SECONDS)
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8)
        while (jdbc.queryForObject("select pg_backend_pid() = any(pg_blocking_pids(?))", Boolean::class.java, other) != true) {
          if (pending.isDone) error("B je završio bez čekanja na A: ${pending.get()}")
          check(System.nanoTime() < deadline) { "PostgreSQL nije potvrdio da A blokira B" }
          Thread.sleep(10)
        }
        if (rollbackFirst) status.setRollbackOnly()
        result
      }
      return a to pending.get(15, TimeUnit.SECONDS)
    } finally {
      worker.shutdownNow()
      worker.awaitTermination(15, TimeUnit.SECONDS)
    }
  }
}
