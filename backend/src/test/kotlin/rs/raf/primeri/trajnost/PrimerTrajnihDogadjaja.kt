package rs.raf.primeri.trajnost

import org.springframework.beans.factory.annotation.Value
import org.springframework.context.ApplicationEventPublisher
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.modulith.events.ApplicationModuleListener
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.event.TransactionalEventListener
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch

/**
 * Primer trajnog događaja (T04, MVP_arhitektura §5.2–§5.6): servis upisuje podatak i objavljuje događaj
 * u istoj transakciji, a dva slušaoca ga posle commit-a primaju, svaki u svojoj transakciji.
 * Posao slušaoca je idempotentan (§5.3), jer isti događaj može stići dva puta. Treći, običan slušalac
 * nema `@ApplicationModuleListener`, pa za njega registar ne upisuje red (§5.4).
 *
 * Nije deo aplikacije: paket je van `rs.raf.dsrm`, pa ga aplikacija ne učitava sama. Test ga dodaje
 * pri startu (`RegistarDogadjaja.pokreni(postgres, PrimerTrajnihDogadjaja::class.java)`).
 */
@Configuration(proxyBeanMethods = false)
@Import(ProbniServis::class, PrviSlusalac::class, DrugiSlusalac::class, ObicanSlusalac::class, KontrolaSlusalaca::class)
class PrimerTrajnihDogadjaja {

  companion object {
    /** Probne tabele postoje samo u test bazi; nisu deo migracija. */
    fun napraviTabele(jdbc: JdbcTemplate) {
      jdbc.execute("create table public.t04_podatak (oznaka text primary key)")
      jdbc.execute(
        "create table public.t04_obrada (slusalac text not null, oznaka text not null, primary key (slusalac, oznaka))",
      )
    }

    /** Podaci koje je upisao servis. */
    fun podaci(jdbc: JdbcTemplate): List<String?> =
      jdbc.queryForList("select oznaka from public.t04_podatak order by oznaka", String::class.java)

    /** Posao slušalaca, kao `slušalac:oznaka`. */
    fun obradjeno(jdbc: JdbcTemplate): List<String?> =
      jdbc.queryForList("select slusalac || ':' || oznaka from public.t04_obrada order by 1", String::class.java)
  }
}

/** Probni događaj. Pravi događaji su u katalogu §5.7. */
data class ProbaZapisana(val oznaka: String)

@Component
class ProbniServis(private val jdbc: JdbcTemplate, private val dogadjaji: ApplicationEventPublisher) {

  /**
   * Podatak i događaj u istoj transakciji (§5.6, pravilo 1): registar upisuje red za svakog slušaoca
   * u ovoj transakciji, a rollback briše i podatak i redove. [uTransakciji] radi pre commit-a.
   */
  @Transactional
  fun zapisi(oznaka: String, uTransakciji: () -> Unit = {}) {
    jdbc.update("insert into public.t04_podatak (oznaka) values (?)", oznaka)
    dogadjaji.publishEvent(ProbaZapisana(oznaka))
    uTransakciji()
  }

  /**
   * Pogrešno, samo da test pokaže posledicu: objava bez `@Transactional` (§5.6, pravilo 1 to zabranjuje).
   * Greške nema: registar ipak upiše redove, ali slušaoci ne dobiju događaj do sledećeg starta.
   */
  fun zapisiBezTransakcije(oznaka: String) {
    jdbc.update("insert into public.t04_podatak (oznaka) values (?)", oznaka)
    dogadjaji.publishEvent(ProbaZapisana(oznaka))
  }
}

@Component
class PrviSlusalac(private val jdbc: JdbcTemplate, private val kontrola: KontrolaSlusalaca) {

  @ApplicationModuleListener
  fun naProbu(dogadjaj: ProbaZapisana) {
    obradi(jdbc, kontrola, "prvi", dogadjaj)
  }
}

@Component
class DrugiSlusalac(private val jdbc: JdbcTemplate, private val kontrola: KontrolaSlusalaca) {

  @ApplicationModuleListener
  fun naProbu(dogadjaj: ProbaZapisana) {
    obradi(jdbc, kontrola, "drugi", dogadjaj)
  }
}

/**
 * Običan slušalac posle commit-a (npr. unutar modula), bez `@ApplicationModuleListener`. Registar ga ne beleži
 * (§5.4), pa za njega nema reda u `platform.event_publication`; S2 to proverava brojem redova.
 */
@Component
class ObicanSlusalac(private val kontrola: KontrolaSlusalaca) {

  @TransactionalEventListener
  fun naProbu(dogadjaj: ProbaZapisana) {
    kontrola.obicni += dogadjaj.oznaka
  }
}

/**
 * Posao slušaoca u njegovoj transakciji. `ON CONFLICT DO NOTHING` čini ga idempotentnim (§5.3):
 * ponovljena isporuka istog događaja ne pravi drugi red.
 */
private fun obradi(jdbc: JdbcTemplate, kontrola: KontrolaSlusalaca, slusalac: String, dogadjaj: ProbaZapisana) {
  kontrola.primljeno(slusalac, dogadjaj.oznaka)
  jdbc.update(
    "insert into public.t04_obrada (slusalac, oznaka) values (?, ?) on conflict do nothing",
    slusalac,
    dogadjaj.oznaka,
  )
  kontrola.upisano(slusalac)
}

/**
 * Samo za testove: beleži koje je događaje primio koji slušalac u ovoj aplikaciji i po potrebi zadržava
 * ili obara slušaoca pre posla, ili ga obara posle upisa. Svaka aplikacija ima svoju kontrolu, pa nova
 * aplikacija (restart) kreće bez kvara.
 */
@Component
class KontrolaSlusalaca(@Value("\${primer.trajnost.zadrzi-od-starta:false}") zadrziOdStarta: Boolean) {

  val prijemi: MutableList<String> = CopyOnWriteArrayList()

  /** Oznake događaja koje je primio [ObicanSlusalac]. */
  val obicni: MutableList<String> = CopyOnWriteArrayList()

  /** Slušaoci (`prvi`, `drugi`) koji bacaju izuzetak pre posla. */
  @Volatile
  var obara: Set<String> = emptySet()

  /** Slušaoci (`prvi`, `drugi`) koji bacaju izuzetak posle svog upisa, u istoj transakciji. */
  @Volatile
  var obaraPosleUpisa: Set<String> = emptySet()

  /**
   * Ako je postavljeno, slušaoci pre posla čekaju ovaj signal (aplikacija „stane” usred obrade).
   * Uz `primer.trajnost.zadrzi-od-starta=true` signal postoji od starta, pa čekaju i događaji
   * koje registar ponovo šalje pri startu, pre nego što test dobije aplikaciju.
   */
  @Volatile
  var zadrzava: CountDownLatch? = if (zadrziOdStarta) CountDownLatch(1) else null

  fun primljeno(slusalac: String, oznaka: String) {
    prijemi += "$slusalac:$oznaka"
    zadrzava?.await()
    check(slusalac !in obara) { "probni pad slušaoca $slusalac" }
  }

  fun upisano(slusalac: String) {
    check(slusalac !in obaraPosleUpisa) { "probni pad slušaoca $slusalac posle upisa" }
  }
}
