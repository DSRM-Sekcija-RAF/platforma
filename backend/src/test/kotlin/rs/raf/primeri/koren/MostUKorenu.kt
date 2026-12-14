package rs.raf.primeri.koren

import rs.raf.primeri.koren.guild.ClanstvoKoren

/** Klasa u osnovnom paketu nije ni u jednom modulu, pa bi prenela poziv koji tabela §4.3 zabranjuje (users → guild). */
object MostUKorenu {
  fun clanstvo() = ClanstvoKoren().ime()
}
