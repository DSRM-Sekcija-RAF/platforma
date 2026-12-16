package rs.raf.primeri.uska_tacka.users

import java.util.UUID

/** Probni kod za kontrolni test uske tačke A1: javni API Users modula (§8.1). */
interface Users {
  fun createProfile(userId: UUID, displayName: String)
  fun getProfiles(userIds: List<UUID>): List<String>
}
