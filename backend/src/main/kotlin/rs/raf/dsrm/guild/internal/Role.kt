package rs.raf.dsrm.guild.internal

/**
 * Tri fiksne uloge svake zajednice: Vlasnik, Administrator i Član (MVP_arhitektura §6.5 `guild.role`, odluka 23).
 * [label] je `guild.role.name` i naziv uloge u JSON-u.
 */
enum class Role(val label: String) {
  OWNER("Vlasnik"),
  ADMINISTRATOR("Administrator"),
  MEMBER("Član"),
  ;

  companion object {
    fun byLabel(label: String): Role = entries.single { it.label == label }
  }
}
