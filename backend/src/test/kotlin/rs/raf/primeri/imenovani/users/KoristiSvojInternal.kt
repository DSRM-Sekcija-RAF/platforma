package rs.raf.primeri.imenovani.users

import rs.raf.primeri.imenovani.users.internal.OtvorenaUsers

class KoristiSvojInternal {
  fun ime() = OtvorenaUsers().ime()
}
