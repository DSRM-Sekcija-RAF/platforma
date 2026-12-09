package rs.raf.primeri.imenovani.users.internal

import org.springframework.modulith.NamedInterface

/** `internal` je privatan (§4.4); `@NamedInterface` ga za Spring Modulith otvara, ali ne i za pravilo A3. */
@NamedInterface("otvorena")
class OtvorenaUsers {
  fun ime() = "otvorena"
}
