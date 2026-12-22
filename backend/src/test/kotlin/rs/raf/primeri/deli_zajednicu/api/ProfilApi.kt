package rs.raf.primeri.deli_zajednicu.api

import rs.raf.primeri.deli_zajednicu.guild.Guild
import java.util.UUID

/** Probni kod za kontrolni test uske tačke `shares_guild`: API sloj zove Guild.sharesGuild, što §7.1 i §8.1 traže. */
class ProfilApi(private val guild: Guild) {
  fun vidi(pozivalac: UUID, id: UUID): Boolean = guild.sharesGuild(pozivalac, id)
}
