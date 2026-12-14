package rs.raf.dsrm.message.internal

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

data class MessageChange(val seq: Long, val revision: Long, val changedAt: Instant)

@Repository
@Transactional(propagation = Propagation.MANDATORY)
class MessageRepository(private val jdbc: JdbcTemplate) {
  private val changeMapper = RowMapper { row, _ ->
    MessageChange(row.getLong("seq"), row.getLong("revision"), row.getTimestamp("changed_at").toInstant())
  }

  /**
   * Menja aktivnu poruku samo ako je [author] njen autor. Pozivalac u istoj transakciji
   * proverava sesiju, aktivno članstvo, autorstvo, pravo `write` i kanal uz brave iz §7.2–7.3.
   * Vraća [MessageChange] za izmenu u tekućoj transakciji ili `null` ako red nije izmenjen.
   * Pozivalac razlikuje nepostojeću poruku, tuđeg autora i obrisanu poruku
   * prema stanju cilja posle mogućeg čekanja. Bez izmene nema događaja.
   */
  fun edit(id: UUID, author: UUID, body: String): MessageChange? =
    jdbc.query(
      """update message.message
         set body = ?, edited_at = now(), revision = revision + 1
         where id = ? and author_id = ? and deleted_at is null
         returning seq, revision, edited_at as changed_at""",
      changeMapper,
      body, id, author,
    ).singleOrNull()

  /**
   * Prazni tekst aktivne poruke i beleži [actor] kao izvršioca. Pozivalac u istoj
   * transakciji proverava sesiju, aktivno članstvo, dozvole i kanal uz brave iz §7.2–7.3.
   * Za brisanje je potrebno autorstvo uz `write` ili pravo `message.manage`.
   * Vraća [MessageChange] u tekućoj transakciji ili `null` ako nema novog brisanja.
   * Pozivalac razlikuje nepostojeću poruku od ponovljenog brisanja i objavljuje
   * događaj samo za novo brisanje.
   */
  fun delete(id: UUID, actor: UUID): MessageChange? =
    jdbc.query(
      """update message.message
         set body = '', deleted_at = now(), deleted_by = ?, revision = revision + 1
         where id = ? and deleted_at is null
         returning seq, revision, deleted_at as changed_at""",
      changeMapper,
      actor, id,
    ).singleOrNull()
}
