package rs.raf.dsrm.message.internal

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.transaction.IllegalTransactionStateException
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate
import kotlin.test.assertFailsWith

class MessageTransactionTest : MessageDatabaseTest() {
  @Autowired private lateinit var messages: MessageRepository
  @Autowired private lateinit var readState: ReadStateRepository

  // Posmatrač zadržava svoju vezu dok se upis na drugoj vezi poništava.
  private fun <T> verifyRollback(snapshot: () -> T, writeAndCheck: () -> Unit) {
    fun pid() = requireNotNull(jdbc.queryForObject("select pg_backend_pid()", Int::class.java))
    val writer = TransactionTemplate(requireNotNull(tx.transactionManager)).apply {
      propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW
    }
    tx.executeWithoutResult {
      val observer = pid()
      val before = snapshot()
      writer.executeWithoutResult { status ->
        assertThat(pid()).isNotEqualTo(observer)
        writeAndCheck()
        status.setRollbackOnly()
      }
      assertThat(pid()).isEqualTo(observer)
      assertThat(snapshot()).isEqualTo(before)
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = [true, false])
  fun s15RollbackMessage(delete: Boolean) {
    prepareMessage()
    verifyRollback(::message) {
      if (delete) messages.delete(id, author) else messages.edit(id, author, "Izmena")
      assertThat(message()).containsEntry("revision", 1L).containsEntry("body", if (delete) "" else "Izmena")
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = [true, false])
  fun s15RollbackRead(existing: Boolean) {
    if (existing) tx.executeWithoutResult { readState.markRead(author, channel, 3) }
    assertThat(reads()).hasSize(if (existing) 1 else 0)
    verifyRollback(::reads) {
      readState.markRead(author, channel, 7)
      assertThat(reads().single()).containsEntry("last_read_seq", 7L)
    }
  }

  @Test
  fun s15RequiresCallerTransaction() {
    prepareMessage()
    val before = message()
    assertFailsWith<IllegalTransactionStateException> { messages.edit(id, author, "Izmena") }
    assertFailsWith<IllegalTransactionStateException> { messages.delete(id, author) }
    assertFailsWith<IllegalTransactionStateException> { readState.markRead(author, channel, 7) }
    assertThat(message()).isEqualTo(before)
    assertThat(reads()).isEmpty()
  }
}
