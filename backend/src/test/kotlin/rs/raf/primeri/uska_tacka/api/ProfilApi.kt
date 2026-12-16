package rs.raf.primeri.uska_tacka.api

import java.util.UUID
import rs.raf.primeri.uska_tacka.users.Users

/** Probni kod za kontrolni test uske tačke A1: API sloj zove Users.createProfile, što §8.1 zabranjuje. */
class ProfilApi(private val users: Users) {
  fun napravi() {
    users.createProfile(UUID.randomUUID(), "ime")
  }
}
