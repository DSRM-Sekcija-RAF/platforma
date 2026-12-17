package rs.raf.dsrm.guild

import java.util.UUID

/** Zajednice i dozvole (§7.2). */
interface Guild {
  /** API prethodno potvrđuje identitet i zaključava sesiju u istoj transakciji. */
  fun create(ownerId: UUID, name: String): CreatedGuild

  /** Aktivna članstva, od novijih ka starijim. Kursor izostavlja granični red. */
  fun list(userId: UUID, before: UUID?, limit: Int): GuildPage

  /** Trenutno pravo za čitanje, bez zaključavanja. */
  fun resolve(userId: UUID, guildId: UUID, action: Permission): Boolean

  /** Posle brave sesije. Drži deljenu bravu člana do kraja transakcije zaštićenog upisa (§7.2). */
  fun resolveForWrite(userId: UUID, guildId: UUID, action: Permission): Boolean
}

data class CreatedGuild(val guildId: UUID, val channelId: UUID)

data class GuildSummary(val guildId: UUID, val name: String)

data class GuildPage(val items: List<GuildSummary>, val nextBefore: UUID?)

/** channel.created (§5.7). */
data class ChannelCreated(val guildId: UUID, val channelId: UUID, val name: String, val position: Int)
