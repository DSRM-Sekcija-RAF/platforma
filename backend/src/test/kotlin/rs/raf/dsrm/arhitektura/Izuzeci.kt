package rs.raf.dsrm.arhitektura

import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate
import java.time.format.DateTimeParseException

/** Jedan red iz `arch/allowlist.txt`: privremeni izuzetak od arhitektonske provere (MVP_arhitektura §10.1). */
data class Izuzetak(val vrsta: String, val sta: String, val razlog: String, val istice: LocalDate)

/**
 * Čita izuzetke arhitektonskih provera. Format i pravila su opisani u zaglavlju `arch/allowlist.txt`.
 * Istekao ili nepotpun izuzetak ruši proveru, da prečica ne postane trajna (§10.1).
 */
object Izuzeci {
  const val PUTANJA = "arch/allowlist.txt"
  private val VRSTE = setOf("zavisnost", "fk")
  private val ZAVISNOST = Regex("""^([a-z]+) -> ([a-z]+)$""")

  fun procitaj(tekst: String, danas: LocalDate): List<Izuzetak> =
    tekst.lines().withIndex()
      .filter { (_, red) -> red.isNotBlank() && !red.trimStart().startsWith("#") }
      .map { (indeks, red) -> procitajRed(indeks + 1, red, danas) }

  /** Fajl iz repoa; Gradle pokreće testove iz foldera `backend/`. */
  fun izFajla(danas: LocalDate = LocalDate.now()): List<Izuzetak> =
    procitaj(Files.readString(Path.of(PUTANJA)), danas)

  fun zavisnosti(izuzeci: List<Izuzetak>): Set<Pair<String, String>> =
    izuzeci.filter { it.vrsta == "zavisnost" }
      .map { ZAVISNOST.matchEntire(it.sta)!!.destructured.let { (izvor, cilj) -> izvor to cilj } }
      .toSet()

  fun fk(izuzeci: List<Izuzetak>): Set<String> =
    izuzeci.filter { it.vrsta == "fk" }.map { it.sta }.toSet()

  private fun procitajRed(broj: Int, red: String, danas: LocalDate): Izuzetak {
    fun greska(poruka: String): Nothing = throw IllegalStateException("$PUTANJA, red $broj: $poruka: \"$red\"")

    val polja = red.split("|").map { it.trim() }
    if (polja.size != 4) greska("očekivana su četiri polja odvojena sa | (vrsta | šta | razlog | ističe)")
    val (vrsta, sta, razlog, istice) = polja

    if (vrsta !in VRSTE) greska("nepoznata vrsta \"$vrsta\", dozvoljeno: ${VRSTE.joinToString()}")
    if (sta.isEmpty()) greska("nedostaje šta se izuzima")
    if (vrsta == "zavisnost" && !ZAVISNOST.matches(sta)) greska("zavisnost se piše kao izvor -> cilj, npr. file -> message")
    if (razlog.isEmpty()) greska("nedostaje razlog")
    val datum = try {
      LocalDate.parse(istice)
    } catch (e: DateTimeParseException) {
      greska("datum isteka mora biti u obliku GGGG-MM-DD")
    }
    if (datum.isBefore(danas)) greska("izuzetak je istekao $datum; ukloni ga ili ispravi uzrok")

    return Izuzetak(vrsta, sta, razlog, datum)
  }
}
