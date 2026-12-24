package rs.raf.dsrm.guild

import java.time.Instant
import java.util.UUID

/**
 * Zajednice, kanali, članstvo, uloge, dozvole i pozivi (§7.2, §8.1). Metode koje menjaju podatke traže transakciju koju je
 * otvorio API sloj posle brave sesije (§7.2 „Konkurentnost”). Odbijen zahtev baca grešku iz `Greske.kt`.
 */
interface Guild {
  /** Trajno briše zajednicu aktivnog vlasnika nakon provere potvrde u API sloju. */
  fun deleteGuild(userId: UUID, guildId: UUID)

  /** Trajno uklanja kanal i zatvara prazninu u rasporedu. */
  fun deleteChannel(userId: UUID, channelId: UUID)

  /** Menja kanal uz channel.manage u zajednici koja ga sadrži. */
  fun updateChannel(userId: UUID, channelId: UUID, name: String?, position: Int?): ChannelSummary

  /** Dodaje tekstualni kanal na kraj uz pravo channel.create. */
  fun createChannel(userId: UUID, guildId: UUID, name: String): ChannelSummary

  /** Kanali zajednice po rastućoj poziciji, posle isključive granice. */
  fun listChannels(userId: UUID, guildId: UUID, before: Int?, limit: Int): ChannelPage

  /** Osnovni podaci za čitanje kanala bez brave. Pravo proverava pozivalac (§8.1). */
  fun getChannel(channelId: UUID): ChannelResult<ChannelInfo>

  /** Drži kanal do kraja transakcije pozivaoca. Obrisani kanal je očekivan za zakasnelog slušaoca. */
  fun lockChannelForWrite(channelId: UUID): ChannelResult<UUID>

  /** API prethodno potvrđuje identitet i zaključava sesiju u istoj transakciji. */
  fun create(ownerId: UUID, name: String): CreatedGuild

  /** Aktivna članstva, od novijih ka starijim. Kursor izostavlja granični red. */
  fun list(userId: UUID, before: UUID?, limit: Int): GuildPage

  /** Trenutno pravo za čitanje, bez zaključavanja. */
  fun resolve(userId: UUID, guildId: UUID, action: Permission): Boolean

  /** Posle brave sesije. Drži deljenu bravu člana do kraja transakcije zaštićenog upisa (§7.2). */
  fun resolveForWrite(userId: UUID, guildId: UUID, action: Permission): Boolean

  /** Nov poziv (§7.2), traži `invite.create`; [expiresAt] `null` znači bez roka. Inače [Forbidden]. */
  fun createInvite(userId: UUID, guildId: UUID, expiresAt: Instant?): Invite

  /**
   * Opoziv poziva (§7.2), traži `invite.create` u zajednici poziva. Nepostojeći kod daje [InviteInvalid]. Ponovljen
   * opoziv i opoziv isteklog poziva uspevaju, a prvo vreme opoziva ostaje.
   */
  fun revokeInvite(userId: UUID, code: String)

  /** Ulazak preko poziva (§7.2 „Pridruživanje”), posle brave sesije. Nevažeći poziv daje [InviteInvalid]. */
  fun join(userId: UUID, code: String): JoinResult

  /** Napuštanje (§7.2), posle brave sesije. Neaktivan član daje [Forbidden], Vlasnik [OwnerCannotLeave]. */
  fun leave(userId: UUID, guildId: UUID)

  /**
   * Uklanjanje člana (§7.2), traži `member.manage`. Zajednica koja ne postoji daje [GuildNotFound]. Cilj koji nije
   * aktivan član ne menja ništa.
   */
  fun removeMember(actorId: UUID, guildId: UUID, targetId: UUID)

  /**
   * Dodela uloge (§7.2), posle brave sesije. [role] je `Administrator` ili `Član` (naziv iz `guild.role.name`);
   * vraća ulogu iz baze. Ista uloga ne menja ništa. Cilj koji nije aktivan član daje [Forbidden].
   */
  fun changeRole(actorId: UUID, guildId: UUID, targetId: UUID, role: String): String

  /** Oba korisnika su aktivni članovi bar jedne iste zajednice (§7.1). Zove ga samo API sloj (§10.1). */
  fun sharesGuild(userIdA: UUID, userIdB: UUID): Boolean
}

data class CreatedGuild(val guildId: UUID, val channelId: UUID)

data class Invite(val code: String, val expiresAt: Instant?)

/** [created] je `true` za nov ulazak i povratak iz `left` (201), a `false` za već aktivnog člana (200). */
data class JoinResult(val guildId: UUID, val role: String, val created: Boolean)

/** member.joined (§5.7). */
data class MemberJoined(val guildId: UUID, val userId: UUID)

/** member.left (§5.7); [reason] je `left` ili `removed`. */
data class MemberLeft(val guildId: UUID, val userId: UUID, val reason: String)

/** member.role_changed (§5.7). */
data class MemberRoleChanged(val guildId: UUID, val userId: UUID)

data class GuildSummary(val guildId: UUID, val name: String)

data class GuildPage(val items: List<GuildSummary>, val nextBefore: UUID?)

/** channel.created (§5.7). */
data class ChannelCreated(val guildId: UUID, val channelId: UUID, val name: String, val position: Int)

data class ChannelInfo(val channelId: UUID, val guildId: UUID, val type: String, val name: String)

/** NotFound dopušta zakasnelom slušaocu da uspešno završi bez upisa (§5.9). */
sealed interface ChannelResult<out T> {
  data class Found<T>(val value: T) : ChannelResult<T>
  data object NotFound : ChannelResult<Nothing>
}

data class ChannelSummary(val channelId: UUID, val guildId: UUID, val type: String, val name: String, val position: Int)

data class ChannelPage(val items: List<ChannelSummary>, val nextBefore: Int?)

/** channel.updated (§5.7). */
data class ChannelUpdated(val guildId: UUID, val channelId: UUID, val name: String, val position: Int)

/** channel.deleted (§5.7). */
data class ChannelDeleted(val guildId: UUID, val channelId: UUID)

/** guild.deleted (§5.7). */
data class GuildDeleted(val guildId: UUID)
