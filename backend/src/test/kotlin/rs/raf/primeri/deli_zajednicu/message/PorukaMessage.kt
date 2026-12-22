package rs.raf.primeri.deli_zajednicu.message

import rs.raf.primeri.deli_zajednicu.guild.Guild
import java.util.UUID

/**
 * Probni kod za kontrolni test uske tačke `shares_guild`: Message sme da zove Guild po tabeli §4.3, ali ne
 * Guild.sharesGuild, koji zove samo API sloj (§10.1).
 */
class PorukaMessage(private val guild: Guild) {
  fun proveri(autor: UUID, primalac: UUID): Boolean = guild.sharesGuild(autor, primalac)
}
