package rs.raf.dsrm.guild

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

/**
 * T08a, scenario S1b: bitovi dozvola iz MVP_arhitektura §7.2 („Vrednosti bitova određuje implementacija”).
 * T08 ih upisuje u `guild.role.permissions` (`bigint`, §6.5), pa svaka dozvola mora imati svoj bit.
 */
class PermissionTest {

  @ParameterizedTest
  @EnumSource(Permission::class)
  fun `S1b dozvola ima tacno jedan postavljen bit koji staje u bigint`(dozvola: Permission) {
    assertThat(java.lang.Long.bitCount(dozvola.bit)).`as`("broj postavljenih bitova za %s", dozvola).isEqualTo(1)
    // `bigint` prima i negativne vrednosti; bit 63 (znak) ostaje slobodan po našem izboru, pa važe bitovi 0–62.
    assertThat(dozvola.bit).`as`("bit za %s", dozvola).isPositive()
  }

  @Test
  fun `S1b deset dozvola iz paragrafa 7_2 imaju deset razlicitih bitova`() {
    assertThat(Permission.entries).hasSize(10)
    assertThat(Permission.entries.map { it.bit }).doesNotHaveDuplicates()
  }
}
