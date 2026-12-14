package rs.raf.primeri.van.pomoc

import rs.raf.primeri.van.dsrm.guild.ClanstvoVan

/** Kod van osnovnog paketa (ovde `rs.raf.primeri.van.dsrm`) ne vidi nijedno pravilo, pa bi preneo zabranjen poziv. */
object PomocSpolja {
  fun clanstvo() = ClanstvoVan().ime()
}
