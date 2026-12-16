package rs.raf.dsrm.auth

import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import io.jsonwebtoken.Jwts
import java.util.Base64
import java.util.Date
import java.util.UUID
import javax.crypto.spec.SecretKeySpec

/**
 * Zajedničke pomoći testova za issue #22. HTTP pozivi idu pravim klijentom na RANDOM_PORT,
 * isto kao postojeći S3/S4 testovi; JSON se gradi direktnim maperom, bez podrazumevanih
 * Spring-ovih vrednosti.
 */
object T06Pomocno {

  val JSON = JsonMapper.builder().build()

  /**
   * Testna HMAC tajna od tačno 32 bajta (jjwt odbija kraće HS256 ključeve) i njen kid.
   * Aplikacija čita iste vrednosti iz svojstava `dsrm.auth.jwt.*`.
   */
  const val TAJNA_SIROVO = "t06-testna-tajna-32-bajta-ABCDEF"
  val TAJNA: ByteArray = TAJNA_SIROVO.toByteArray(Charsets.UTF_8)
  const val KID = "test-kid"
  const val TAJNA_B64 = "dDA2LXRlc3RuYS10YWpuYS0zMi1iYWp0YS1BQkNERUY="

  /** Svojstva za @SpringBootTest: aplikacija potpisuje i verifikuje istom tajnom i kid-om (compile-time konstante, jer anotacija to zahteva). */
  const val SVOJSTVO_KID = "dsrm.auth.jwt.kid-aktivni=$KID"
  const val SVOJSTVO_TAJNA = "dsrm.auth.jwt.kljuci.$KID=$TAJNA_B64"

  data class Odgovor(val status: Int, val telo: String, val headeri: Map<String, List<String>>) {
    fun glava(naziv: String): List<String> =
      headeri.entries.filter { it.key.equals(naziv, ignoreCase = true) }.flatMap { it.value }

    val json: JsonNode get() = JSON.readTree(telo)

    /** Mašinski kod iz problem+json tela (§9.1) — prazan string ako polja `code` nema. */
    val kod: String get() = runCatching { json.path("code").asString() }.getOrDefault("")
  }

  private val klinet = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()

  /** POST sa JSON telom; dodatna zaglavlja kao parovi (isto ime sme više puta). Ne prati preusmerenja. */
  fun post(port: Int, putanja: String, telo: String, vararg zaglavlja: Pair<String, String>): Odgovor {
    var builder = HttpRequest.newBuilder(URI.create("http://localhost:$port$putanja"))
      .timeout(Duration.ofSeconds(30))
      .header("Content-Type", "application/json")
    zaglavlja.forEach { (k, v) -> builder = builder.header(k, v) }
    val odgovor = klinet.send(builder.POST(HttpRequest.BodyPublishers.ofString(telo)).build(),
      HttpResponse.BodyHandlers.ofString())
    return Odgovor(odgovor.statusCode(), odgovor.body(), odgovor.headers().map())
  }

  fun postJson(port: Int, putanja: String, polja: Map<String, Any?>, vararg zaglavlja: Pair<String, String>): Odgovor =
    post(port, putanja, JSON.writeValueAsString(polja), *zaglavlja)

  /** Registracija sa ispravnim JSON telom; za sirove, namerno nevalidne ulaze (R8) koristi se direktno [post]. */
  fun register(port: Int, email: String, lozinka: String, ime: String): Odgovor =
    postJson(port, "/api/v1/auth/register", mapOf("email" to email, "password" to lozinka, "display_name" to ime))

  fun login(port: Int, email: String, lozinka: String, vararg zaglavlja: Pair<String, String>): Odgovor =
    postJson(port, "/api/v1/auth/login", mapOf("email" to email, "password" to lozinka), *zaglavlja)

  /** Vrednost navedenog kolačića iz Set-Cookie zaglavlja (poslednje postavljanje). */
  fun kolacic(odgovor: Odgovor, ime: String): String? =
    odgovor.glava("set-cookie").lastOrNull { it.trimStart().startsWith("$ime=") }
      ?.substringAfter("=")?.substringBefore(";")

  /** Gradi JWT po izboru: kid, tajnu, subjekat, sid i istek — za validne ulaze i za očekivana odbijanja (T2/T3). */
  fun napraviJwt(
    kid: String,
    tajna: ByteArray,
    sub: UUID,
    sid: UUID,
    exp: Date,
    algZamenjen: Boolean = false,
  ): String {
    val kljuc = SecretKeySpec(tajna, "HmacSHA256")
    val builder = Jwts.builder().header().keyId(kid).and()
      .subject(sub.toString()).claim("sid", sid.toString()).expiration(exp)
    return if (algZamenjen) {
      // potpisano tajnom koju aplikacija ne poznaje: struktura i kid su validni,
      // ali provera potpisa mora pasti (T2, ulaz br. 2)
      builder.signWith(SecretKeySpec("drugi-kljuc-koji-aplikacija-ne-pozna-32b".toByteArray(), "HmacSHA256")).compact()
    } else {
      builder.signWith(kljuc).compact()
    }
  }
}

/**
 * Lažni sat za jedinične testove ograničivača: test proverava klizni prozor u fiksnim
 * vremenskim koracima, bez spavanja.
 */
class LazniSat(var trenutak: java.time.Instant) : java.time.Clock() {
  override fun getZone(): java.time.ZoneId = java.time.ZoneOffset.UTC
  override fun withZone(zona: java.time.ZoneId): java.time.Clock = this
  override fun instant(): java.time.Instant = trenutak
  fun pomeri(sekundi: Long) { trenutak = trenutak.plusSeconds(sekundi) }
}
