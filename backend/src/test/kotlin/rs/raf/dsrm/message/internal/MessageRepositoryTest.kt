package rs.raf.dsrm.message.internal

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import java.sql.Timestamp
import java.util.UUID

class MessageRepositoryTest : MessageDatabaseTest() {
  @Autowired private lateinit var messages: MessageRepository

  @Test
  fun s3Edit() {
    prepareMessage()
    val before = message()
    val state = channelState()
    val result = tx.execute { messages.edit(id, author, "Novi tekst") }
    assertThat(result).describedAs("edit returns the saved change").isNotNull()
    val change = requireNotNull(result)
    assertThat(change.seq).isEqualTo(7)
    assertThat(change.revision).isEqualTo(1)
    assertThat(message()).isEqualTo(
      before + mapOf("body" to "Novi tekst", "revision" to 1L, "edited_at" to Timestamp.from(change.changedAt)),
    )
    assertThat(channelState()).isEqualTo(state)
    assertThat(reads()).isEmpty()
  }

  @ParameterizedTest
  @ValueSource(booleans = [false, true])
  fun d3ChangeOnlyTargetMessage(delete: Boolean) {
    prepareMessage()
    val neighbor = UUID.randomUUID()
    jdbc.update(
      """insert into message.message (id, channel_id, guild_id, seq, author_id, client_id, body)
         values (?, ?, ?, 8, ?, ?, 'Drugi tekst')""",
      neighbor, channel, guild, author, UUID.randomUUID(),
    )
    fun otherMessage() = jdbc.queryForMap("select * from message.message where id=?", neighbor)
    val before = otherMessage()
    val state = channelState()
    val change = tx.execute {
      if (delete) messages.delete(id, author) else messages.edit(id, author, "Novi tekst")
    }
    assertThat(change?.seq).isEqualTo(7L)
    assertThat(change?.revision).isEqualTo(1L)
    assertThat(message()).containsEntry("revision", 1L).containsEntry("body", if (delete) "" else "Novi tekst")
    assertThat(otherMessage()).isEqualTo(before)
    assertThat(channelState()).isEqualTo(state)
  }

  @Test
  fun s9WrongAuthorAndMissingMessage() {
    prepareMessage()
    val before = message()
    val state = channelState()
    assertThat(tx.execute { messages.edit(id, UUID.randomUUID(), "Tuđi tekst") }).isNull()
    assertThat(tx.execute { messages.edit(UUID.randomUUID(), author, "Nepostojeća") }).isNull()
    assertThat(jdbc.queryForList("select * from message.message where channel_id=?", channel)).containsExactly(before)
    assertThat(channelState()).isEqualTo(state)
  }

  @Test
  fun s4ConcurrentEdits() {
    prepareMessage()
    val state = channelState()
    val (a, b) = concurrent({ messages.edit(id, author, "A") }, { messages.edit(id, author, "B") })
    assertThat(a?.revision).isEqualTo(1L)
    assertThat(b?.revision).isEqualTo(2L)
    assertThat(message()).containsEntry("body", "B").containsEntry("revision", 2L).containsEntry("seq", 7L)
    assertThat(channelState()).isEqualTo(state)
  }

  @Test
  fun s18RollbackFirstEdit() {
    prepareMessage()
    val (a, b) = concurrent(
      { messages.edit(id, author, "A") },
      { messages.edit(id, author, "B") },
      rollbackFirst = true,
    )
    assertThat(a?.revision).isEqualTo(1L)
    assertThat(b?.revision).isEqualTo(1L)
    assertThat(message()).containsEntry("body", "B").containsEntry("revision", 1L)
  }

  @ParameterizedTest
  @ValueSource(booleans = [false, true])
  fun d5RollbackFirstDelete(deleteAgain: Boolean) {
    prepareMessage()
    val before = message()
    val state = channelState()
    val otherActor = UUID.randomUUID()
    val (a, b) = concurrent(
      { messages.delete(id, author) },
      { if (deleteAgain) messages.delete(id, otherActor) else messages.edit(id, author, "B") },
      rollbackFirst = true,
    )
    assertThat(a?.revision).isEqualTo(1L)
    val change = requireNotNull(b)
    assertThat(change.revision).isEqualTo(1L)
    assertThat(change.seq).isEqualTo(7L)
    val time = Timestamp.from(change.changedAt)
    val fields = if (deleteAgain) {
      mapOf("body" to "", "deleted_by" to otherActor, "deleted_at" to time)
    } else {
      mapOf("body" to "B", "edited_at" to time)
    }
    assertThat(message()).isEqualTo(before + fields + ("revision" to 1L))
    assertThat(channelState()).isEqualTo(state)
  }

  @Test
  fun s19RepeatSameText() {
    prepareMessage()
    repeat(2) { index ->
      val change = tx.execute { messages.edit(id, author, "Isti tekst") }
      assertThat(change?.revision).isEqualTo(index + 1L)
    }
    assertThat(message()).containsEntry("body", "Isti tekst").containsEntry("revision", 2L).containsEntry("seq", 7L)
  }

  @ParameterizedTest
  @ValueSource(booleans = [true, false])
  fun s5DeleteByAuthorOrModerator(byAuthor: Boolean) {
    prepareMessage(revision = 1)
    val actor = if (byAuthor) author else UUID.randomUUID()
    val before = message()
    val state = channelState()
    val result = tx.execute { messages.delete(id, actor) }
    assertThat(result).describedAs("first delete returns the saved change").isNotNull()
    val change = requireNotNull(result)
    assertThat(change.seq).isEqualTo(7)
    assertThat(change.revision).isEqualTo(2)
    assertThat(message()).isEqualTo(
      before + mapOf(
        "body" to "", "revision" to 2L, "deleted_by" to actor, "deleted_at" to Timestamp.from(change.changedAt),
      ),
    )
    assertThat(channelState()).isEqualTo(state)
    assertThat(reads()).isEmpty()
  }

  @ParameterizedTest
  @ValueSource(booleans = [true, false])
  fun s6RepeatDelete(sameActor: Boolean) {
    prepareMessage(revision = 1)
    assertThat(tx.execute { messages.delete(id, author) }?.revision).isEqualTo(2L)
    val deleted = message()
    val actor = if (sameActor) author else UUID.randomUUID()
    assertThat(tx.execute { messages.delete(id, actor) }).isNull()
    assertThat(message()).isEqualTo(deleted)
  }

  @Test
  fun s9MissingDelete() {
    prepareMessage()
    val before = message()
    assertThat(tx.execute { messages.delete(UUID.randomUUID(), author) }).isNull()
    assertThat(jdbc.queryForList("select * from message.message where channel_id=?", channel)).containsExactly(before)
  }

  @Test
  fun s7DeletedMessageCannotBeEdited() {
    prepareMessage(revision = 1)
    val moderator = UUID.randomUUID()
    assertThat(tx.execute { messages.delete(id, moderator) }?.revision).isEqualTo(2L)
    val deleted = message()
    assertThat(tx.execute { messages.edit(id, author, "Kasna izmena") }).isNull()
    assertThat(message()).isEqualTo(deleted)
    assertThat(deleted).containsEntry("body", "").containsEntry("deleted_by", moderator)
  }

  @ParameterizedTest
  @ValueSource(booleans = [false, true])
  fun s8EditAndDelete(deleteFirst: Boolean) {
    prepareMessage()
    val state = channelState()
    val edit = { messages.edit(id, author, "Izmena") }
    val delete = { messages.delete(id, author) }
    val (a, b) = if (deleteFirst) concurrent(delete, edit) else concurrent(edit, delete)
    assertThat(a?.revision).isEqualTo(1L)
    if (deleteFirst) assertThat(b).isNull() else assertThat(b?.revision).isEqualTo(2L)
    val after = message()
    assertThat(after).containsEntry("body", "").containsEntry("seq", 7L).containsEntry("deleted_by", author)
      .containsEntry("revision", if (deleteFirst) 1L else 2L)
    assertThat(after["deleted_at"]).isNotNull()
    assertThat(channelState()).isEqualTo(state)
    assertThat(reads()).isEmpty()
  }

  @Test
  fun s17ConcurrentDeletes() {
    prepareMessage()
    val secondActor = UUID.randomUUID()
    val (a, b) = concurrent({ messages.delete(id, author) }, { messages.delete(id, secondActor) })
    assertThat(a?.revision).isEqualTo(1L)
    assertThat(b).isNull()
    assertThat(message()).containsEntry("revision", 1L).containsEntry("deleted_by", author)
      .containsEntry("deleted_at", Timestamp.from(requireNotNull(a).changedAt)).containsEntry("body", "")
  }
}
