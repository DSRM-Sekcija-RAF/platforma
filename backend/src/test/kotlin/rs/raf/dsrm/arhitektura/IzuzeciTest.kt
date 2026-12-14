package rs.raf.dsrm.arhitektura

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.LocalDate

class IzuzeciTest {

  private val danas = LocalDate.of(2026, 12, 8)

  @Test
  fun `L1 ispravan red je prihvacen, a komentari i prazni redovi se preskacu`() {
    val tekst = """
      # komentar

      zavisnost | file -> message | privremeno, do događaja attachment.removed | 2027-01-31
      fk | users.profile.profile_user_id_fkey | migracija iz T06a, ispravka u T07 | 2026-12-08
    """.trimIndent()

    val izuzeci = Izuzeci.procitaj(tekst, danas)

    assertThat(izuzeci).containsExactly(
      Izuzetak("zavisnost", "file -> message", "privremeno, do događaja attachment.removed", LocalDate.of(2027, 1, 31)),
      Izuzetak("fk", "users.profile.profile_user_id_fkey", "migracija iz T06a, ispravka u T07", LocalDate.of(2026, 12, 8)),
    )
    assertThat(Izuzeci.zavisnosti(izuzeci)).containsExactly("file" to "message")
    assertThat(Izuzeci.fk(izuzeci)).containsExactly("users.profile.profile_user_id_fkey")
  }

  @Test
  fun `L1 istekao izuzetak rusi proveru`() {
    assertThatThrownBy { Izuzeci.procitaj("zavisnost | file -> message | razlog | 2026-12-07", danas) }
      .hasMessageContaining("red 1")
      .hasMessageContaining("istekao")
      .hasMessageContaining("2026-12-07")
  }

  @Test
  fun `L1 red bez razloga rusi proveru`() {
    assertThatThrownBy { Izuzeci.procitaj("# zaglavlje\nfk | users.profile.x_fkey |  | 2027-01-31", danas) }
      .hasMessageContaining("red 2")
      .hasMessageContaining("razlog")
  }

  @Test
  fun `L1 los datum, nepoznata vrsta i pogresan broj polja ruse proveru`() {
    assertThatThrownBy { Izuzeci.procitaj("fk | users.profile.x_fkey | razlog | 31.01.2027.", danas) }
      .hasMessageContaining("red 1").hasMessageContaining("GGGG-MM-DD")
    assertThatThrownBy { Izuzeci.procitaj("paket | file -> message | razlog | 2027-01-31", danas) }
      .hasMessageContaining("red 1").hasMessageContaining("vrsta")
    assertThatThrownBy { Izuzeci.procitaj("zavisnost | file -> message | 2027-01-31", danas) }
      .hasMessageContaining("red 1").hasMessageContaining("četiri polja")
  }

  @Test
  fun `L1 zavisnost mora imati oblik izvor - strelica - cilj`() {
    assertThatThrownBy { Izuzeci.procitaj("zavisnost | file, message | razlog | 2027-01-31", danas) }
      .hasMessageContaining("red 1").hasMessageContaining("izvor -> cilj")
  }

  @Test
  fun `L1 fajl u repou je ispravan`() {
    assertThat(Izuzeci.izFajla()).isNotNull()
  }
}
