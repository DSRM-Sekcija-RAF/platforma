package rs.raf.dsrm.guild.internal

import org.springframework.context.ApplicationEventPublisher
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import rs.raf.dsrm.guild.ChannelCreated
import rs.raf.dsrm.guild.CreatedGuild
import rs.raf.dsrm.guild.Guild
import rs.raf.dsrm.guild.GuildPage
import rs.raf.dsrm.guild.GuildSummary
import rs.raf.dsrm.guild.Permission
import java.util.UUID
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

@Service
class GuildServis(
  private val jdbc: JdbcTemplate,
  private val dogadjaji: ApplicationEventPublisher,
) : Guild {

  @Transactional(propagation = Propagation.MANDATORY)
  override fun create(ownerId: UUID, name: String): CreatedGuild {
    val guildId = noviId()
    jdbc.update("insert into guild.guild (id, name, owner_id) values (?, ?, ?)", guildId, name, ownerId)
    val vlasnik = dodajUlogu(guildId, Role.OWNER, "Vlasnik")
    dodajUlogu(guildId, Role.ADMINISTRATOR, "Administrator")
    dodajUlogu(guildId, Role.MEMBER, "Član")
    jdbc.update(
      "insert into guild.member (guild_id, user_id, status, joined_at) values (?, ?, 'active', now())",
      guildId, ownerId,
    )
    jdbc.update(
      "insert into guild.member_role (guild_id, user_id, role_id) values (?, ?, ?)",
      guildId, ownerId, vlasnik,
    )
    val kanal = ChannelCreated(guildId, noviId(), "opšte", 0)
    jdbc.update(
      "insert into guild.channel (id, guild_id, type, name, position) values (?, ?, 'text', ?, ?)",
      kanal.channelId, guildId, kanal.name, kanal.position,
    )
    dogadjaji.publishEvent(kanal)
    return CreatedGuild(guildId, kanal.channelId)
  }

  override fun list(userId: UUID, before: UUID?, limit: Int): GuildPage {
    require(limit in 1..100)
    val redovi = jdbc.query(
      """select g.id, g.name from guild.guild g join guild.member m on m.guild_id = g.id
         where m.user_id = ? and m.status = 'active' and (?::uuid is null or g.id < ?)
         order by g.id desc limit ?""",
      { row, _ -> GuildSummary(row.getObject("id", UUID::class.java), row.getString("name")) },
      userId, before, before, limit + 1,
    )
    val stavke = redovi.take(limit)
    val sledeci = if (redovi.size > limit) stavke.last().guildId else null
    return GuildPage(stavke, sledeci)
  }

  override fun resolve(userId: UUID, guildId: UUID, action: Permission): Boolean {
    val odluke = jdbc.query(
      """select m.status, coalesce(bit_or(r.permissions), 0) as permissions
         from guild.member m
         left join guild.member_role mr using (guild_id, user_id)
         left join guild.role r on r.guild_id = mr.guild_id and r.id = mr.role_id
         where m.guild_id = ? and m.user_id = ?
         group by m.status""",
      { red, _ ->
        val status = MembershipStatus.valueOf(red.getString("status").uppercase())
        RolePolicy.isAllowed(status, red.getLong("permissions"), action)
      },
      guildId, userId,
    )
    return odluke.singleOrNull() ?: false
  }

  @Transactional(propagation = Propagation.MANDATORY)
  override fun resolveForWrite(userId: UUID, guildId: UUID, action: Permission): Boolean {
    val clan = jdbc.queryForList(
      "select user_id from guild.member where guild_id = ? and user_id = ? for share",
      UUID::class.java, guildId, userId,
    )
    // Posle čekanja na bravu tek nova naredba vidi potvrđenu promenu uloge (READ COMMITTED, §7.2).
    return clan.isNotEmpty() && resolve(userId, guildId, action)
  }

  private fun dodajUlogu(guildId: UUID, role: Role, name: String): UUID {
    val id = noviId()
    jdbc.update(
      "insert into guild.role (id, guild_id, name, permissions, is_default) values (?, ?, ?, ?, ?)",
      id, guildId, name, RolePolicy.permissionsOf(role), role == Role.MEMBER,
    )
    return id
  }

  @OptIn(kotlin.uuid.ExperimentalUuidApi::class)
  private fun noviId(): UUID = Uuid.generateV7().toJavaUuid()
}
