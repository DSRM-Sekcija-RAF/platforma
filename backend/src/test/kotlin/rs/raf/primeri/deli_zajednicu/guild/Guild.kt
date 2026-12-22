package rs.raf.primeri.deli_zajednicu.guild

import java.util.UUID

/** Probni kod za kontrolni test uske tačke `shares_guild` (T09, §10.1): javni API Guild modula (§8.1). */
interface Guild {
  fun sharesGuild(userIdA: UUID, userIdB: UUID): Boolean
}
