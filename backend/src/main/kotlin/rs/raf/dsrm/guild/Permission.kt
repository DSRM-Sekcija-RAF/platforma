package rs.raf.dsrm.guild

/**
 * Dozvole iz MVP_arhitektura §7.2. Svaka ima svoj bit u bitmaski `guild.role.permissions` (`bigint`, §6.5);
 * dozvole člana su ILI bitmaski njegovih uloga.
 *
 * Vrednosti bitova određuje implementacija (§7.2). Kad su upisane u bazu, ne menjaju se bez migracije.
 */
enum class Permission(val bit: Long) {
  READ(1L shl 0),
  WRITE(1L shl 1),
  MESSAGE_MANAGE(1L shl 2),
  CHANNEL_CREATE(1L shl 3),
  CHANNEL_MANAGE(1L shl 4),
  MEMBER_MANAGE(1L shl 5),
  INVITE_CREATE(1L shl 6),
  FILES_READ(1L shl 7),
  FILES_WRITE(1L shl 8),
  FILES_MANAGE(1L shl 9),
}
