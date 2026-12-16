package rs.raf.dsrm.users

import java.util.UUID

/**
 * Javni API Users modula (MVP_arhitektura §8.1). Users ne zove nijedan modul (tabela §4.3) i ne razrešuje
 * dozvole (§7.1, odluka 22b/22c). `create_profile` sme zvati samo Auth, u transakciji registracije (odluka 22a)
 * — tu usku tačku čuva arhitektonska provera dodana uz prvog pozivaoca (A1).
 */
interface Users {

  /** Upis profila istim id-jem kao `auth.account.id`, u istoj transakciji (§6.4, §7.1). */
  fun createProfile(userId: UUID, displayName: String)

  /** Dopuna imena jednim upitom; dozvolu je razrešio pozivalac (§7.1 „Users”). */
  fun getProfiles(userIds: List<UUID>): List<Profil>
}

/** Red `users.profile` (§6.4): javni podaci, isti u svim zajednicama. */
data class Profil(val userId: UUID, val displayName: String)
