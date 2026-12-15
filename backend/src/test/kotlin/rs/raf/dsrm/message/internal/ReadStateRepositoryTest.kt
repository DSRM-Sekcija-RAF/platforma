package rs.raf.dsrm.message.internal

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import java.sql.Timestamp
import java.util.UUID

class ReadStateRepositoryTest : MessageDatabaseTest() {
  @Autowired private lateinit var readState: ReadStateRepository

  private fun read(seq: Long) = tx.execute { readState.markRead(author, channel, seq) }

  @Test
  fun s10InsertAndAdvanceToLastSeq() {
    val state = channelState()
    assertThat(reads()).isEmpty()
    for (seq in listOf(4L, 7L, 10L)) {
      assertThat(read(seq)).isEqualTo(ReadResult.Saved(guild, seq))
      assertThat(reads().single()).containsEntry("user_id", author).containsEntry("channel_id", channel)
        .containsEntry("guild_id", guild).containsEntry("last_read_seq", seq)
      assertThat(channelState()).isEqualTo(state)
    }
  }

  @Test
  fun d1AdvanceUpdatesOnlyModificationTime() {
    jdbc.update(
      """insert into message.read_state (user_id, channel_id, guild_id, last_read_seq, created_at, updated_at)
         values (?, ?, ?, 4, now() - interval '2 days', now() - interval '1 day')""",
      author, channel, guild,
    )
    val before = reads().single()
    val startedAt = requireNotNull(tx.execute {
      val timestamp = jdbc.queryForObject("select transaction_timestamp()", Timestamp::class.java)
      assertThat(readState.markRead(author, channel, 7)).isEqualTo(ReadResult.Saved(guild, 7))
      timestamp
    })
    assertThat(startedAt).isAfter(before["updated_at"] as Timestamp)
    assertThat(reads().single()).isEqualTo(before + mapOf("last_read_seq" to 7L, "updated_at" to startedAt))
  }

  @ParameterizedTest
  @ValueSource(longs = [3, 8, 0])
  fun s11LateOrRepeated(seq: Long) {
    assertThat(read(8)).isEqualTo(ReadResult.Saved(guild, 8))
    val before = reads().single()
    assertThat(read(seq)).isEqualTo(ReadResult.Saved(guild, 8))
    assertThat(reads().single()).isEqualTo(before)
  }

  @ParameterizedTest
  @CsvSource("11,true", "-1,true", "11,false", "-1,false")
  fun s12RejectOutOfRange(seq: Long, existing: Boolean) {
    if (existing) assertThat(read(6)).isEqualTo(ReadResult.Saved(guild, 6))
    val before = reads()
    val state = channelState()
    assertThat(read(seq)).isEqualTo(ReadResult.Invalid(10))
    assertThat(reads()).isEqualTo(before)
    assertThat(channelState()).isEqualTo(state)
  }

  @ParameterizedTest
  @CsvSource("false,0", "false,1", "false,-1", "true,0", "true,1", "true,-1")
  fun s14EmptyChannel(hasState: Boolean, seq: Long) {
    if (hasState) {
      jdbc.update("update message.channel_state set last_seq=0, last_message_at=null where channel_id=?", channel)
    } else {
      jdbc.update("delete from message.channel_state where channel_id=?", channel)
    }
    fun channels() = jdbc.queryForList("select * from message.channel_state where channel_id=?", channel)
    val before = channels()
    val expected = when {
      seq != 0L -> ReadResult.Invalid(0)
      hasState -> ReadResult.Saved(guild, 0)
      else -> ReadResult.EmptyChannel
    }
    assertThat(read(seq)).isEqualTo(expected)
    assertThat(channels()).isEqualTo(before)
    if (hasState && seq == 0L) {
      assertThat(reads().single()).containsEntry("last_read_seq", 0L)
    } else {
      assertThat(reads()).isEmpty()
    }
  }

  @ParameterizedTest
  @CsvSource("true,9,4", "true,4,9", "false,9,4", "false,4,9")
  fun s13ConcurrentReads(existing: Boolean, first: Long, second: Long) {
    val state = channelState()
    if (existing) assertThat(read(2)).isEqualTo(ReadResult.Saved(guild, 2))
    val (a, b) = concurrent(
      { readState.markRead(author, channel, first) },
      { readState.markRead(author, channel, second) },
    )
    assertThat(a).isEqualTo(ReadResult.Saved(guild, first))
    assertThat(b).isEqualTo(ReadResult.Saved(guild, 9))
    assertThat(reads().single()).containsEntry("last_read_seq", 9L)
    assertThat(channelState()).isEqualTo(state)
  }

  @Test
  fun d4RollbackFirstReadInsert() {
    val state = channelState()
    assertThat(reads()).isEmpty()
    val (a, b) = concurrent(
      { readState.markRead(author, channel, 9) },
      { readState.markRead(author, channel, 4) },
      rollbackFirst = true,
    )
    assertThat(a).isEqualTo(ReadResult.Saved(guild, 9))
    assertThat(b).isEqualTo(ReadResult.Saved(guild, 4))
    assertThat(reads().single()).containsEntry("user_id", author).containsEntry("guild_id", guild)
      .containsEntry("last_read_seq", 4L)
    assertThat(channelState()).isEqualTo(state)
  }

  @Test
  fun s20BigInt(@Autowired messages: MessageRepository) {
    val big = Int.MAX_VALUE.toLong() + 10
    jdbc.update("update message.channel_state set last_seq=? where channel_id=?", big, channel)
    prepareMessage(revision = big, seq = big)
    val change = tx.execute { messages.edit(id, author, "Izmena") }
    assertThat(change?.seq).isEqualTo(big)
    assertThat(change?.revision).isEqualTo(big + 1)
    assertThat(message()).containsEntry("seq", big).containsEntry("revision", big + 1)
    assertThat(read(big)).isEqualTo(ReadResult.Saved(guild, big))
    assertThat(read(big - 1)).isEqualTo(ReadResult.Saved(guild, big))
    assertThat(read(big + 1)).isEqualTo(ReadResult.Invalid(big))
    assertThat(reads().single()).containsEntry("last_read_seq", big)
  }

  @Test
  fun s16IsolateUsersAndChannels() {
    val otherUser = UUID.randomUUID()
    val otherChannel = UUID.randomUUID()
    val otherGuild = UUID.randomUUID()
    jdbc.update("insert into message.channel_state (channel_id, guild_id, last_seq) values (?, ?, 10)", otherChannel, otherGuild)
    tx.executeWithoutResult {
      readState.markRead(author, channel, 3)
      readState.markRead(otherUser, channel, 7)
      readState.markRead(author, otherChannel, 5)
      readState.markRead(otherUser, otherChannel, 2)
    }
    fun others() = jdbc.queryForList(
      """select * from message.read_state
         where channel_id = ? or (channel_id = ? and user_id <> ?) order by channel_id, user_id""",
      otherChannel, channel, author,
    )
    val before = others()
    assertThat(before).hasSize(3)
    assertThat(read(9)).isEqualTo(ReadResult.Saved(guild, 9))
    assertThat(others()).isEqualTo(before)
    assertThat(reads().single { it["user_id"] == author }).containsEntry("last_read_seq", 9L).containsEntry("guild_id", guild)
  }
}
