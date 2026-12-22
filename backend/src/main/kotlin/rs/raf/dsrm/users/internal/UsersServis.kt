package rs.raf.dsrm.users.internal

import java.text.Normalizer
import java.util.UUID
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import rs.raf.dsrm.users.Invalid
import rs.raf.dsrm.users.Profil
import rs.raf.dsrm.users.Users

/** Implementacija javnog API-ja Users modula (§8.1, §7.1). */
@Service
class UsersServis(private val jdbc: JdbcTemplate) : Users {

  override fun createProfile(userId: UUID, displayName: String) {
    val validnoIme = validirajDisplayName(displayName)
    jdbc.update(
      "insert into users.profile (user_id, display_name) values (?, ?)",
      userId,
      validnoIme,
    )
  }

  /** Jedan upit po primarnom ključu (§7.1); nepostojeći id se izostavlja. Uveden uz `GET /users/{id}` (T09). */
  override fun getProfiles(userIds: List<UUID>): List<Profil> {
    val ids = userIds.distinct()
    if (ids.isEmpty()) return emptyList()
    return jdbc.query(
      "select user_id, display_name from users.profile where user_id in (${ids.joinToString { "?" }})",
      { red, _ -> Profil(red.getObject("user_id", UUID::class.java), red.getString("display_name")) },
      *ids.toTypedArray(),
    )
  }

  /**
   * Pravila za `display_name` (§7.1): bez kontrolnih znakova i preloma reda (i na krajevima),
   * zatim uklanjanje spoljnih razmaka, NFC normalizacija i 1–80 Unicode kodnih tačaka.
   */
  private fun validirajDisplayName(ulaz: String): String {
    if (ulaz.codePoints().anyMatch(Character::isISOControl)) {
      throw Invalid("display_name sadrži kontrolne znakove")
    }
    val nfc = Normalizer.normalize(ulaz.trim(), Normalizer.Form.NFC)
    val tacaka = nfc.codePointCount(0, nfc.length)
    if (tacaka !in 1..80) {
      throw Invalid("display_name mora imati 1–80 kodnih tačaka")
    }
    return nfc
  }
}
