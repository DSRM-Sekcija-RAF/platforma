package rs.raf.dsrm.auth.internal

import java.security.SecureRandom
import java.text.Normalizer
import java.util.UUID
import rs.raf.dsrm.auth.Invalid

/**
 * Validacija i normalizacija ulaznih polja za registraciju i prijavu (MVP_arhitektura §7.1, odluka 61).
 */
internal object ValidacijaUnosa {

  private val slucajno = SecureRandom()

  /**
   * Pravila za `email` (§7.1): bez kontrolnih znakova, uklonjeni spoljni razmaci,
   * tačno jedan `@`, neprazan lokalni deo i domen, bez unutrašnjih razmaka, najviše 254 kodne tačke.
   */
  fun normalizujEmail(ulaz: String): String {
    if (ulaz.codePoints().anyMatch(Character::isISOControl)) {
      throw Invalid("email sadrži kontrolne znakove")
    }
    val ocisceno = ulaz.trim()
    val tacaka = ocisceno.codePointCount(0, ocisceno.length)
    if (tacaka == 0 || tacaka > 254) {
      throw Invalid("email je van dozvoljene dužine")
    }
    if (ocisceno.codePoints().anyMatch(Character::isWhitespace)) {
      throw Invalid("email ne sme sadržati unutrašnje razmake")
    }
    val at = ocisceno.indexOf('@')
    if (at <= 0 || at != ocisceno.lastIndexOf('@') || at == ocisceno.length - 1) {
      throw Invalid("neispravan format email adrese")
    }
    return ocisceno
  }

  /**
   * Pravila za `password` (§7.1, odluka 61): Unicode NFC pre brojanja, heširanja i provere;
   * opseg 15–128 pri registraciji, 1–128 pri prijavi; svi razmaci i veličina slova se čuvaju.
   */
  fun normalizujLozinku(ulaz: String, minTacaka: Int): String {
    val nfc = Normalizer.normalize(ulaz, Normalizer.Form.NFC)
    val tacaka = nfc.codePointCount(0, nfc.length)
    if (tacaka !in minTacaka..128) {
      throw Invalid("lozinka je van dozvoljene dužine")
    }
    return nfc
  }

  /** Generiše UUIDv7 (RFC 9562) u skladu sa §8.2 konvencijom za id-eve. */
  fun noviUuidV7(): UUID {
    val ms = System.currentTimeMillis()
    val bajtovi = ByteArray(16)
    slucajno.nextBytes(bajtovi)
    // Prvih 48 bita nosi Unix vreme u milisekundama.
    bajtovi[0] = (ms shr 40).toByte()
    bajtovi[1] = (ms shr 32).toByte()
    bajtovi[2] = (ms shr 24).toByte()
    bajtovi[3] = (ms shr 16).toByte()
    bajtovi[4] = (ms shr 8).toByte()
    bajtovi[5] = ms.toByte()
    // Verzija 7 i RFC 4122 varijanta.
    bajtovi[6] = ((bajtovi[6].toInt() and 0x0F) or 0x70).toByte()
    bajtovi[8] = ((bajtovi[8].toInt() and 0x3F) or 0x80).toByte()
    var msb = 0L
    var lsb = 0L
    for (i in 0..7) msb = (msb shl 8) or (bajtovi[i].toLong() and 0xFF)
    for (i in 8..15) lsb = (lsb shl 8) or (bajtovi[i].toLong() and 0xFF)
    return UUID(msb, lsb)
  }
}
