package rs.raf.dsrm.guild.internal

import rs.raf.dsrm.guild.Permission

/** Pravila tri uloge (MVP_arhitektura §7.2, odluke 23–25). */
object RolePolicy {

  private val ALL_PERMISSIONS = Permission.entries.fold(0L) { bits, permission -> bits or permission.bit }

  private val MEMBER_PERMISSIONS =
    Permission.READ.bit or Permission.WRITE.bit or Permission.FILES_READ.bit or Permission.FILES_WRITE.bit

  /**
   * Jedinstvena tabela dozvola (odluka 23): bitmaska koju uloga ima u `guild.role.permissions` (§6.5).
   * Vlasnik i Administrator imaju iste bitove; razlikuju ih vlasništvo i ograničenje nad ciljem.
   */
  fun permissionsOf(role: Role): Long = when (role) {
    Role.OWNER -> ALL_PERMISSIONS
    Role.ADMINISTRATOR -> ALL_PERMISSIONS
    Role.MEMBER -> MEMBER_PERMISSIONS
  }

  /**
   * `resolve` iz §7.2 nad već pročitanim podacima: [status] je `null` kad korisnik nema red u `guild.member`,
   * a [permissions] su ILI bitmaski njegovih uloga.
   * 1. nema članstva ili je status `left` → odbijeno, bez obzira na bitove;
   * 2.–3. dozvoljeno ako je bit za [permission] postavljen.
   */
  fun isAllowed(status: MembershipStatus?, permissions: Long, permission: Permission): Boolean =
    status == MembershipStatus.ACTIVE && (permissions and permission.bit) != 0L

  /**
   * Uklanjanje člana (§7.2, tok „Uklanjanje člana”): traži `member.manage`, koje ne važi nad Vlasnikom i nad drugim
   * Administratorom. Vlasnika ne može niko da ukloni; Administratora može samo Vlasnik.
   */
  fun canRemoveMember(actorStatus: MembershipStatus?, actor: Role, target: Role): Boolean =
    isAllowed(actorStatus, permissionsOf(actor), Permission.MEMBER_MANAGE) && when (target) {
      Role.OWNER -> false
      Role.ADMINISTRATOR -> actor == Role.OWNER
      Role.MEMBER -> true
    }

  /**
   * Dodela uloge (§7.2, tok „Dodela uloge”): traži `member.manage`; samo Vlasnik dodeljuje i oduzima Administratora.
   * Uloga Vlasnika se ne menja i ne dodeljuje: zahtev prima `{role: Administrator | Član}`, a prenosa vlasništva
   * nema u MVP-u (`obim.md`).
   */
  fun canChangeRole(actorStatus: MembershipStatus?, actor: Role, currentRole: Role, newRole: Role): Boolean =
    isAllowed(actorStatus, permissionsOf(actor), Permission.MEMBER_MANAGE) && when {
      currentRole == Role.OWNER || newRole == Role.OWNER -> false
      currentRole == Role.ADMINISTRATOR || newRole == Role.ADMINISTRATOR -> actor == Role.OWNER
      else -> true
    }

  /**
   * Brisanje zajednice (§7.2, tok „Brisanje zajednice”): radnja traži vlasništvo, a ne bit, pa je Administrator nema
   * iako ima iste bitove kao Vlasnik. Kao i svaka zaštićena radnja, traži i aktivno članstvo (§8.2 konvencije:
   * vlasništvo nije izuzetak).
   */
  fun canDeleteGuild(actorStatus: MembershipStatus?, actor: Role): Boolean =
    actorStatus == MembershipStatus.ACTIVE && actor == Role.OWNER
}
