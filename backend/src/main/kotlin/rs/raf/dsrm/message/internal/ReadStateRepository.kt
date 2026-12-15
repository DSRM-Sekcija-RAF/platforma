package rs.raf.dsrm.message.internal

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

sealed interface ReadResult {
  data class Saved(val guildId: UUID, val lastReadSeq: Long) : ReadResult
  data class Invalid(val lastSeq: Long) : ReadResult
  data object EmptyChannel : ReadResult
}

@Repository
@Transactional(propagation = Propagation.MANDATORY)
class ReadStateRepository(private val jdbc: JdbcTemplate) {
  // Validacija i odgovor koriste isti snimak brojača, čak i ako u međuvremenu stigne poruka.
  fun markRead(user: UUID, channel: UUID, seq: Long): ReadResult =
    jdbc.query(
      """with channel as (
           select channel_id, guild_id, last_seq, ?::bigint as requested
           from message.channel_state where channel_id = ?
         ), saved as (
           insert into message.read_state (user_id, channel_id, guild_id, last_read_seq)
           select ?, channel_id, guild_id, requested from channel
           where requested between 0 and last_seq
           on conflict (user_id, channel_id) do update
             set last_read_seq = greatest(read_state.last_read_seq, excluded.last_read_seq),
                 updated_at = case when excluded.last_read_seq > read_state.last_read_seq
                                   then now() else read_state.updated_at end
           returning guild_id, last_read_seq
         )
         select saved.guild_id, saved.last_read_seq, channel.last_seq
         from channel left join saved on true""",
      { row, _ ->
        val guild = row.getObject("guild_id", UUID::class.java)
        if (guild == null) ReadResult.Invalid(row.getLong("last_seq"))
        else ReadResult.Saved(guild, row.getLong("last_read_seq"))
      },
      seq, channel, user,
    ).singleOrNull() ?: if (seq == 0L) ReadResult.EmptyChannel else ReadResult.Invalid(0)
}
