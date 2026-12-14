package rs.raf.primeri.imenovani.guild

import rs.raf.primeri.imenovani.users.internal.OtvorenaUsers

/** Guild sme da zove Users (§4.3), ali ne njegov `internal` paket. */
class KoristiOtvorenu {
  fun ime() = OtvorenaUsers().ime()
}
