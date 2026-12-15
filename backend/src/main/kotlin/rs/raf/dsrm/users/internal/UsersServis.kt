package rs.raf.dsrm.users.internal

import java.util.UUID
import org.springframework.stereotype.Service
import rs.raf.dsrm.users.Profil
import rs.raf.dsrm.users.Users

/** Kostur (§8.1): zrno diže context i rute, a ponašanje uvodi crveno→zeleno ciklus (T06/T07). */
@Service
class UsersServis : Users {

  override fun createProfile(userId: UUID, displayName: String) =
    throw UnsupportedOperationException("T06 (R1, R4): create_profile se uvodi pod failing test")

  override fun getProfiles(userIds: List<UUID>): List<Profil> =
    throw UnsupportedOperationException("T07/Users: get_profiles se uvodi pod failing test")
}
