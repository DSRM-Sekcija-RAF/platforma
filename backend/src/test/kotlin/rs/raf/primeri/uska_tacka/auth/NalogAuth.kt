package rs.raf.primeri.uska_tacka.auth

import java.util.UUID
import rs.raf.primeri.uska_tacka.users.Users

/** Probni kod za kontrolni test uske tačke A1: Auth zove Users.createProfile, što §8.1 dozvoljava. */
class NalogAuth(private val users: Users) {
  fun registruj() {
    users.createProfile(UUID.randomUUID(), "ime")
  }
}
