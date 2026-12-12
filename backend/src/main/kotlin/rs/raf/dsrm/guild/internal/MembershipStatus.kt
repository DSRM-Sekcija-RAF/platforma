package rs.raf.dsrm.guild.internal

/**
 * Status reda `guild.member` (MVP_arhitektura §6.5); u bazi je `text` sa vrednostima `active` i `left`.
 * Otišao ili uklonjen član ostaje kao red sa `left`.
 */
enum class MembershipStatus {
  ACTIVE,
  LEFT,
}
