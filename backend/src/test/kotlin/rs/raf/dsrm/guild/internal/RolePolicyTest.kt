package rs.raf.dsrm.guild.internal

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import rs.raf.dsrm.guild.Permission

/**
 * T08a: pravila tri uloge kao čista funkcija (MVP_arhitektura §7.2, odluke 23–25), bez servera i baze.
 * Očekivanja u S1 su prepisana iz tabela u §7.2. Ostala su izvedena iz ugovora navedenih uz svaki scenario, a gde
 * ugovor ne odlučuje, to piše uz red. Nijedno se ne računa iz produkcionog koda.
 */
class RolePolicyTest {

  @ParameterizedTest(name = "[{index}] aktivan {0}, {1} -> {2}")
  @CsvSource(
    // Vlasnik: sve dozvole (§7.2, tabela uloga).
    "OWNER, READ, true",
    "OWNER, WRITE, true",
    "OWNER, MESSAGE_MANAGE, true",
    "OWNER, CHANNEL_CREATE, true",
    "OWNER, CHANNEL_MANAGE, true",
    "OWNER, MEMBER_MANAGE, true",
    "OWNER, INVITE_CREATE, true",
    "OWNER, FILES_READ, true",
    "OWNER, FILES_WRITE, true",
    "OWNER, FILES_MANAGE, true",
    // Administrator: sve dozvole iz tabele (ograničenje nad ciljem je u S3 i S4).
    "ADMINISTRATOR, READ, true",
    "ADMINISTRATOR, WRITE, true",
    "ADMINISTRATOR, MESSAGE_MANAGE, true",
    "ADMINISTRATOR, CHANNEL_CREATE, true",
    "ADMINISTRATOR, CHANNEL_MANAGE, true",
    "ADMINISTRATOR, MEMBER_MANAGE, true",
    "ADMINISTRATOR, INVITE_CREATE, true",
    "ADMINISTRATOR, FILES_READ, true",
    "ADMINISTRATOR, FILES_WRITE, true",
    "ADMINISTRATOR, FILES_MANAGE, true",
    // Član: read, write, files.read, files.write.
    "MEMBER, READ, true",
    "MEMBER, WRITE, true",
    "MEMBER, MESSAGE_MANAGE, false",
    "MEMBER, CHANNEL_CREATE, false",
    "MEMBER, CHANNEL_MANAGE, false",
    "MEMBER, MEMBER_MANAGE, false",
    "MEMBER, INVITE_CREATE, false",
    "MEMBER, FILES_READ, true",
    "MEMBER, FILES_WRITE, true",
    "MEMBER, FILES_MANAGE, false",
  )
  fun `S1 aktivan clan ima tacno dozvole svoje uloge`(uloga: Role, dozvola: Permission, ocekivano: Boolean) {
    val dozvole = RolePolicy.permissionsOf(uloga)

    assertThat(RolePolicy.isAllowed(MembershipStatus.ACTIVE, dozvole, dozvola)).isEqualTo(ocekivano)
  }

  // §7.2 „Razrešavanje dozvola”, korak 3: „bit za action postavljen → allow”. Uloge iz tabele uvek imaju više bitova
  // zajedno, pa se ovde svaki bit proverava sam.
  @ParameterizedTest(name = "[{index}] aktivan samo sa {0} -> dozvoljeno samo {0}")
  @EnumSource(Permission::class)
  fun `S1 bit jedne dozvole dozvoljava samo tu radnju`(postavljena: Permission) {
    val dozvoljene = Permission.entries.filter { RolePolicy.isAllowed(MembershipStatus.ACTIVE, postavljena.bit, it) }

    assertThat(dozvoljene).containsExactly(postavljena)
  }

  // S2: §7.2 „Razrešavanje dozvola”, korak 1 — nema članstva ili je status `left` → deny, pre gledanja bitova.
  // Funkcija namerno dobija bitove sa svim dozvolama, da se vidi da odluku donosi status, a ne bitovi.

  @ParameterizedTest(name = "[{index}] left sa bitovima Administratora, {0} -> odbijeno")
  @EnumSource(Permission::class)
  fun `S2 clan koji je izasao nema nijednu dozvolu`(dozvola: Permission) {
    val dozvole = RolePolicy.permissionsOf(Role.ADMINISTRATOR)

    assertThat(RolePolicy.isAllowed(MembershipStatus.LEFT, dozvole, dozvola)).isFalse()
  }

  @ParameterizedTest(name = "[{index}] bez clanstva sa bitovima Vlasnika, {0} -> odbijeno")
  @EnumSource(Permission::class)
  fun `S2 korisnik bez clanstva nema nijednu dozvolu`(dozvola: Permission) {
    val dozvole = RolePolicy.permissionsOf(Role.OWNER)

    assertThat(RolePolicy.isAllowed(null, dozvole, dozvola)).isFalse()
  }

  // Izlazak briše `member_role` (§7.2 „Napuštanje”), pa bivši član nema nijedan bit, kao ni korisnik bez članstva.
  @ParameterizedTest(name = "[{index}] status {0} bez ijednog bita -> sve odbijeno")
  @CsvSource(nullValues = ["BEZ_CLANSTVA"], value = ["ACTIVE", "LEFT", "BEZ_CLANSTVA"])
  fun `S2 bez ijednog bita nije dozvoljena nijedna radnja`(status: MembershipStatus?) {
    assertThat(Permission.entries.filter { RolePolicy.isAllowed(status, 0L, it) }).isEmpty()
  }

  // Svih 1024 skupa od 10 dozvola: aktivan član sme tačno radnje iz skupa, a bez aktivnog članstva nijednu.
  @ParameterizedTest(name = "[{index}] status {0}, svaki skup dozvola")
  @CsvSource(nullValues = ["BEZ_CLANSTVA"], value = ["ACTIVE, true", "LEFT, false", "BEZ_CLANSTVA, false"])
  fun `S2 za svaki skup dozvola odlucuju clanstvo i bit radnje`(status: MembershipStatus?, aktivan: Boolean) {
    for (broj in 0 until (1 shl Permission.entries.size)) {
      val skup = Permission.entries.filterIndexed { i, _ -> (broj shr i) and 1 == 1 }
      val maska = skup.fold(0L) { bitovi, dozvola -> bitovi or dozvola.bit }

      val dozvoljene = Permission.entries.filter { RolePolicy.isAllowed(status, maska, it) }

      assertThat(dozvoljene).`as`("status %s, skup %s", status, skup).isEqualTo(if (aktivan) skup else emptyList())
    }
  }

  // S3: §7.2 tabela uloga („member.manage ne važi nad Vlasnikom i drugim Administratorima”) i tok „Uklanjanje člana”
  // („Vlasnik se ne može ukloniti; Administrator ne može ukloniti drugog Administratora”); slučajevi upotrebe,
  // napomena 1.

  @ParameterizedTest(name = "[{index}] aktivan {0} uklanja {1} -> {2}")
  @CsvSource(
    "OWNER, OWNER, false",
    "OWNER, ADMINISTRATOR, true",
    "OWNER, MEMBER, true",
    "ADMINISTRATOR, OWNER, false",
    "ADMINISTRATOR, ADMINISTRATOR, false",
    "ADMINISTRATOR, MEMBER, true",
    "MEMBER, OWNER, false",
    "MEMBER, ADMINISTRATOR, false",
    "MEMBER, MEMBER, false",
  )
  fun `S3 uklanjanje clana zavisi od uloge aktera i cilja`(akter: Role, cilj: Role, ocekivano: Boolean) {
    assertThat(RolePolicy.canRemoveMember(MembershipStatus.ACTIVE, akter, cilj)).isEqualTo(ocekivano)
  }

  @Test
  fun `S3 Administrator koji je izasao ne moze ukloniti Clana`() {
    assertThat(RolePolicy.canRemoveMember(MembershipStatus.LEFT, Role.ADMINISTRATOR, Role.MEMBER)).isFalse()
  }

  // Svaki red koji je aktivnom akteru dozvoljen, i Član koji to pravo nema: bez aktivnog članstva se odbija
  // (§7.2 `resolve`, korak 1).
  @ParameterizedTest(name = "[{index}] status {0}: {1} uklanja {2} -> odbijeno")
  @CsvSource(
    nullValues = ["BEZ_CLANSTVA"],
    value = [
      "LEFT, OWNER, ADMINISTRATOR",
      "LEFT, OWNER, MEMBER",
      "LEFT, ADMINISTRATOR, MEMBER",
      "BEZ_CLANSTVA, OWNER, ADMINISTRATOR",
      "BEZ_CLANSTVA, OWNER, MEMBER",
      "BEZ_CLANSTVA, ADMINISTRATOR, MEMBER",
      "LEFT, MEMBER, MEMBER",
      "BEZ_CLANSTVA, MEMBER, MEMBER",
    ],
  )
  fun `S3 akter bez aktivnog clanstva ne moze ukloniti nikoga`(status: MembershipStatus?, akter: Role, cilj: Role) {
    assertThat(RolePolicy.canRemoveMember(status, akter, cilj)).isFalse()
  }

  @ParameterizedTest(name = "[{index}] status {0}, sve uloge aktera i cilja -> odbijeno")
  @CsvSource(nullValues = ["BEZ_CLANSTVA"], value = ["LEFT", "BEZ_CLANSTVA"])
  fun `S3 bez aktivnog clanstva uklanjanje je odbijeno za sve uloge`(status: MembershipStatus?) {
    val dozvoljeno = Role.entries.flatMap { akter -> Role.entries.map { cilj -> akter to cilj } }
      .filter { (akter, cilj) -> RolePolicy.canRemoveMember(status, akter, cilj) }

    assertThat(dozvoljeno).isEmpty()
  }

  // S4: §7.2 tok „Dodela uloge” (`{role: Administrator | Član}`, `member.manage`; „samo Vlasnik dodeljuje i oduzima
  // Administratora”); slučajevi upotrebe: Vlasniku se ne može oduzeti uloga; obim.md: nema prenosa vlasništva.

  @ParameterizedTest(name = "[{index}] aktivan {0} menja {1} u {2} -> {3}")
  @CsvSource(
    "OWNER, MEMBER, ADMINISTRATOR, true",
    "OWNER, ADMINISTRATOR, MEMBER, true",
    "ADMINISTRATOR, MEMBER, ADMINISTRATOR, false",
    "ADMINISTRATOR, ADMINISTRATOR, MEMBER, false",
    // Cilj je Vlasnik: njegova uloga se ne menja.
    "OWNER, OWNER, ADMINISTRATOR, false",
    "OWNER, OWNER, MEMBER, false",
    "ADMINISTRATOR, OWNER, ADMINISTRATOR, false",
    "ADMINISTRATOR, OWNER, MEMBER, false",
    // Član nema `member.manage`.
    "MEMBER, MEMBER, ADMINISTRATOR, false",
    "MEMBER, ADMINISTRATOR, MEMBER, false",
    "MEMBER, MEMBER, MEMBER, false",
    // Član → Član: Administrator ima `member.manage` nad Članom, a uloga Administrator se ne dodeljuje ni ne oduzima.
    "ADMINISTRATOR, MEMBER, MEMBER, true",
    // Nova uloga Vlasnik nije dozvoljena vrednost: zahtev prima samo `Administrator | Član`.
    "OWNER, MEMBER, OWNER, false",
    "OWNER, ADMINISTRATOR, OWNER, false",
    "ADMINISTRATOR, MEMBER, OWNER, false",
    "MEMBER, MEMBER, OWNER, false",
    // Preostale kombinacije, do svih 27 (akter × sadašnja × nova uloga).
    "OWNER, OWNER, OWNER, false",
    // Vlasnik i za istu ulogu: §7.2 to ne navodi posebno, pa važi isto pravilo kao za promenu uloge.
    "OWNER, ADMINISTRATOR, ADMINISTRATOR, true",
    "OWNER, MEMBER, MEMBER, true",
    "ADMINISTRATOR, OWNER, OWNER, false",
    "ADMINISTRATOR, ADMINISTRATOR, OWNER, false",
    "ADMINISTRATOR, ADMINISTRATOR, ADMINISTRATOR, false",
    "MEMBER, OWNER, OWNER, false",
    "MEMBER, OWNER, ADMINISTRATOR, false",
    "MEMBER, OWNER, MEMBER, false",
    "MEMBER, ADMINISTRATOR, OWNER, false",
    "MEMBER, ADMINISTRATOR, ADMINISTRATOR, false",
  )
  fun `S4 promena uloge zavisi od uloge aktera i obe uloge cilja`(
    akter: Role,
    sadasnja: Role,
    nova: Role,
    ocekivano: Boolean,
  ) {
    assertThat(RolePolicy.canChangeRole(MembershipStatus.ACTIVE, akter, sadasnja, nova)).isEqualTo(ocekivano)
  }

  // §7.2 `resolve`, korak 1.
  @Test
  fun `S4 Vlasnik koji je izasao ne moze promeniti ulogu Clana`() {
    assertThat(
      RolePolicy.canChangeRole(MembershipStatus.LEFT, Role.OWNER, Role.MEMBER, Role.ADMINISTRATOR),
    ).isFalse()
  }

  // Svaki red koji je aktivnom akteru dozvoljen, i Član koji to pravo nema: bez aktivnog članstva se odbija
  // (§7.2 `resolve`, korak 1).
  @ParameterizedTest(name = "[{index}] status {0}: {1} menja {2} u {3} -> odbijeno")
  @CsvSource(
    nullValues = ["BEZ_CLANSTVA"],
    value = [
      "LEFT, OWNER, MEMBER, ADMINISTRATOR",
      "LEFT, OWNER, ADMINISTRATOR, MEMBER",
      "LEFT, OWNER, ADMINISTRATOR, ADMINISTRATOR",
      "LEFT, OWNER, MEMBER, MEMBER",
      "LEFT, ADMINISTRATOR, MEMBER, MEMBER",
      "BEZ_CLANSTVA, OWNER, MEMBER, ADMINISTRATOR",
      "BEZ_CLANSTVA, OWNER, ADMINISTRATOR, MEMBER",
      "BEZ_CLANSTVA, OWNER, ADMINISTRATOR, ADMINISTRATOR",
      "BEZ_CLANSTVA, OWNER, MEMBER, MEMBER",
      "BEZ_CLANSTVA, ADMINISTRATOR, MEMBER, MEMBER",
      "LEFT, MEMBER, MEMBER, MEMBER",
      "BEZ_CLANSTVA, MEMBER, MEMBER, MEMBER",
    ],
  )
  fun `S4 akter bez aktivnog clanstva ne moze promeniti ulogu`(
    status: MembershipStatus?,
    akter: Role,
    sadasnja: Role,
    nova: Role,
  ) {
    assertThat(RolePolicy.canChangeRole(status, akter, sadasnja, nova)).isFalse()
  }

  @ParameterizedTest(name = "[{index}] status {0}, sve uloge aktera, sadasnja i nova -> odbijeno")
  @CsvSource(nullValues = ["BEZ_CLANSTVA"], value = ["LEFT", "BEZ_CLANSTVA"])
  fun `S4 bez aktivnog clanstva promena uloge je odbijena za sve uloge`(status: MembershipStatus?) {
    val dozvoljeno = Role.entries.flatMap { akter ->
      Role.entries.flatMap { sadasnja -> Role.entries.map { nova -> Triple(akter, sadasnja, nova) } }
    }.filter { (akter, sadasnja, nova) -> RolePolicy.canChangeRole(status, akter, sadasnja, nova) }

    assertThat(dozvoljeno).isEmpty()
  }

  // S5: §7.2 tabela uloga („radnje koje traže vlasništvo (brisanje zajednice)”) i tok „Brisanje zajednice”
  // („samo Vlasnik može da nastavi”); slučajevi upotrebe, napomena 3. Aktivno članstvo: §8.2 konvencije
  // („Sve zaštićene radnje nad sadržajem zajednice zahtevaju aktivno članstvo … vlasništvo … nisu izuzeci”).

  @ParameterizedTest(name = "[{index}] aktivan {0} brise zajednicu -> {1}")
  @CsvSource(
    "OWNER, true",
    "ADMINISTRATOR, false",
    "MEMBER, false",
  )
  fun `S5 samo Vlasnik brise zajednicu`(akter: Role, ocekivano: Boolean) {
    assertThat(RolePolicy.canDeleteGuild(MembershipStatus.ACTIVE, akter)).isEqualTo(ocekivano)
  }

  @Test
  fun `S5 Vlasnik koji je izasao ne moze obrisati zajednicu`() {
    assertThat(RolePolicy.canDeleteGuild(MembershipStatus.LEFT, Role.OWNER)).isFalse()
  }

  @Test
  fun `S5 Vlasnik bez clanstva ne moze obrisati zajednicu`() {
    assertThat(RolePolicy.canDeleteGuild(null, Role.OWNER)).isFalse()
  }

  @ParameterizedTest(name = "[{index}] status {0}: {1} brise zajednicu -> odbijeno")
  @CsvSource(
    nullValues = ["BEZ_CLANSTVA"],
    value = [
      "LEFT, ADMINISTRATOR",
      "LEFT, MEMBER",
      "BEZ_CLANSTVA, ADMINISTRATOR",
      "BEZ_CLANSTVA, MEMBER",
    ],
  )
  fun `S5 Administrator i Clan bez aktivnog clanstva ne mogu obrisati zajednicu`(status: MembershipStatus?, akter: Role) {
    assertThat(RolePolicy.canDeleteGuild(status, akter)).isFalse()
  }
}
