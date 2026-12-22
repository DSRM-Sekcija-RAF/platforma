package rs.raf.dsrm.arhitektura

import com.tngtech.archunit.base.DescribedPredicate
import com.tngtech.archunit.core.domain.JavaAccess
import com.tngtech.archunit.core.domain.JavaClass
import com.tngtech.archunit.core.domain.JavaClasses
import com.tngtech.archunit.core.domain.JavaConstructorCall
import com.tngtech.archunit.core.domain.JavaConstructorReference
import com.tngtech.archunit.core.domain.JavaMethod
import com.tngtech.archunit.core.domain.JavaMethodCall
import com.tngtech.archunit.core.domain.JavaMethodReference
import com.tngtech.archunit.lang.ArchCondition
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.ConditionEvents
import com.tngtech.archunit.lang.SimpleConditionEvent
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import kotlin.reflect.jvm.kotlinFunction
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.context.event.EventListener

/**
 * Tabela dozvoljenih poziva iz MVP_arhitektura §4.3, na nivou paketa modula (§4.4: `<osnova>.<modul>`).
 * Pravilo za modul važi čim njegov paket dobije prvu klasu; dotle nema šta da proveri (`allowEmptyShould`).
 *
 * Paket API sloja u §4.4 nije naveden; ovde je `api`. Tabela §4.3 nabraja sve dozvoljene pozive: Platform (§4.1, outbox)
 * u njoj nije ni pozivalac ni cilj, pa ga niko ne zove i on ne zove nikoga.
 * Svaki paket neposredno ispod osnove je modul (§4.4), pa paket koji nije u tabeli ruši proveru: nov modul traži
 * promenu §4.1 i §4.3. Kod van modula (van osnove, ili u samoj osnovi osim klase aplikacije) nije u tabeli, pa bi
 * preneo poziv koji ona zabranjuje; zato ruši proveru. `internal` paket modula (§4.4) proverava se i ovde, nezavisno
 * od Spring Modulith-a, kome ga `@NamedInterface` ili otvoren modul otvaraju.
 *
 * §4.3 uređuje sinhrone pozive; slušanje događaja uređuje katalog §5.7 (§4.2, tačka 3: „Sve ostalo ide događajem”).
 * Slušalac sme da zavisi od klase događaja koji mu katalog namenjuje i kad mu §4.3 ne dozvoljava poziv tog modula.
 * Uske tačke (npr. `Users.create_profile` zove samo Auth) dodaju se uz prve pozivaoce (issue #17).
 */
object PravilaZavisnosti {

  /** Pozivalac → moduli koje sme da zove. */
  val DOZVOLJENO: Map<String, Set<String>> = linkedMapOf(
    "api" to setOf("auth", "users", "guild", "realtime"),
    "realtime" to setOf("auth", "guild", "message"),
    "message" to setOf("users", "guild", "file", "auth"),
    "file" to setOf("users", "guild", "auth"),
    "auth" to setOf("users"),
    "guild" to setOf("users"),
    "users" to emptySet(),
    "platform" to emptySet(),
  )

  /**
   * Slušalac → izvor → klase događaja iz kataloga §5.7 (`objekat.radnja` → Kotlin `data class`, npr. `MessagePosted`).
   * Upisani su samo parovi koje §4.3 već ne dozvoljava; ostali slušaoci iz kataloga zavise od izvora i po §4.3.
   * Slušalac događaj samo prima: pravi ga i objavljuje izvor (§5.7). Za slušaoca upisanog ovde (Real-time, koji u §5.7
   * nije izvor nijednog događaja) ruše proveru konstruktor klase događaja, svaka objava (`publishEvent`, `multicastEvent`
   * na bilo kom tipu), i kao poziv i kao referenca (`bus::publishEvent`), i slušalac koji vraća vrednost (Spring je
   * objavljuje kao nov događaj; za `suspend` se gleda Kotlin povratni tip). Čitanje svojstva prolazi pod bilo kojim JVM imenom.
   * Granice: objava preko refleksije (`Method.invoke`) i predaja događaja drugom modulu koji ga objavi.
   */
  val DOGADJAJI: Map<String, Map<String, Set<String>>> = mapOf(
    "realtime" to mapOf("file" to setOf("UploadRejected", "ResourceCreated", "ResourceDeleted", "FolderChanged")),
  )

  /** @param izuzeci parovi (izvor, cilj) iz `arch/allowlist.txt`, vrsta `zavisnost` */
  fun pravila(osnova: String, izuzeci: Set<Pair<String, String>> = emptySet()): List<ArchRule> {
    val nepoznati = izuzeci.flatMap { it.toList() }.filter { it !in DOZVOLJENO }
    check(nepoznati.isEmpty()) {
      "${Izuzeci.PUTANJA}: nepoznat modul u izuzetku: ${nepoznati.joinToString()}; moduli iz §4.3: ${DOZVOLJENO.keys.joinToString()}"
    }

    val samoModuli = classes().that().resideInAPackage("$osnova.*..")
      .should().resideInAnyPackage(*DOZVOLJENO.keys.map { "$osnova.$it.." }.toTypedArray())
      .`as`("svaki paket ispod $osnova je modul iz tabele §4.3 (${DOZVOLJENO.keys.joinToString()}); nov modul traži promenu §4.1 i §4.3")
      .allowEmptyShould(true)

    // Klasa van modula nije ni pozivalac ni cilj u tabeli, pa bi prenela poziv koji §4.3 zabranjuje.
    val uOsnovi = classes().should().resideInAPackage("$osnova..")
      .`as`("sav produkcioni kod je u paketu $osnova (§4.4), jer pravila vide samo njega")
      .allowEmptyShould(true)
    val samoAplikacijaUOsnovi = classes().that().resideInAPackage(osnova)
      .should(KLASA_APLIKACIJE)
      .`as`("u paketu $osnova je samo klasa aplikacije (@SpringBootApplication) i ono što je u njenom fajlu; ostali kod je u modulu iz tabele §4.3")
      .allowEmptyShould(true)
    // I fajl klase aplikacije (npr. funkcija pored `main`) bi preneo poziv koji §4.3 zabranjuje.
    val osnovaBezModula = noClasses().that().resideInAPackage(osnova)
      .should().dependOnClassesThat().resideInAnyPackage(*DOZVOLJENO.keys.map { "$osnova.$it.." }.toTypedArray())
      .`as`("paket $osnova (klasa aplikacije i njen fajl) ne zavisi od modula; poziv između modula ide samo po tabeli §4.3")
      .allowEmptyShould(true)

    // §4.4: `internal` je privatan. Ne oslanja se na Spring Modulith, kome ga `@NamedInterface` ili otvoren modul otvaraju.
    val samoSvojInternal = DOZVOLJENO.keys.map { modul ->
      noClasses().that().resideOutsideOfPackage("$osnova.$modul..")
        .should().dependOnClassesThat().resideInAPackage("$osnova.$modul.internal..")
        .`as`("internal paket modula $modul (§4.4) koriste samo klase modula $modul, i kad je otvoren za Spring Modulith (@NamedInterface)")
        .allowEmptyShould(true)
    }

    val samoPrijem = DOGADJAJI.flatMap { (slusalac, dogadjaji) ->
      val opis = "modul $slusalac samo prima događaje iz §5.7 (" +
        dogadjaji.entries.joinToString("; ") { (cilj, imena) -> "$cilj: ${imena.joinToString()}" } + ")"
      val jeDogadjaj = { klasa: JavaClass -> dogadjaji.any { (cilj, imena) -> uModulu(klasa, osnova, cilj) && klasa.simpleName in imena } }
      listOf(
        noClasses().that().resideInAPackage("$osnova.$slusalac..")
          .should().accessTargetWhere(
            DescribedPredicate.describe<JavaAccess<*>>("pravi ili objavljuje događaj (poziv ili referenca)") { pristup ->
              when (pristup) {
                is JavaConstructorCall, is JavaConstructorReference -> jeDogadjaj(pristup.targetOwner)
                is JavaMethodCall, is JavaMethodReference -> pristup.name in OBJAVA
                else -> false
              }
            },
          )
          .`as`(
            "$opis: pravi ih i objavljuje izvor, pa su zabranjeni konstruktor klase događaja i svaka objava " +
              "(${OBJAVA.joinToString()}, na bilo kom tipu), kao poziv ili referenca",
          )
          .allowEmptyShould(true),
        methods().that(SLUSALAC).and().areDeclaredInClassesThat().resideInAPackage("$osnova.$slusalac..")
          .should(NE_VRACA_VREDNOST)
          .`as`("$opis: slušalac ne vraća vrednost, jer Spring ne-null povratnu vrednost objavljuje kao nov događaj")
          .allowEmptyShould(true),
      )
    }

    // Uska tačka §8.1: Users.createProfile sme zvati samo Auth (§4.3, issue #17).
    // Tabela §4.3 dozvoljava api → users (za get_profiles), pa bez ovog pravila API sloj sme zvati createProfile.
    val createProfileSamoAuth = noClasses().that().resideOutsideOfPackage("$osnova.auth..")
      .should().accessTargetWhere(
        DescribedPredicate.describe<JavaAccess<*>>("poziva ${osnova}.users.Users.createProfile") { pristup ->
          (pristup is JavaMethodCall || pristup is JavaMethodReference) &&
            pristup.targetOwner.name == "$osnova.users.Users" && pristup.name == "createProfile"
        },
      )
      .`as`("Users.createProfile sme zvati samo Auth (§8.1, §4.3; uska tačka issue #17)")
      .allowEmptyShould(true)

    // Uska tačka §10.1: Guild.shares_guild zove samo API sloj (§7.1, §8.1), jer on spaja proveru sa Users.get_profiles.
    // Tabela §4.3 dozvoljava pozive Guild-a i iz Message-a, File-a i Real-time-a, pa bez ovog pravila i oni smeju.
    val sharesGuildSamoApi = noClasses().that().resideOutsideOfPackage("$osnova.api..")
      .should().accessTargetWhere(
        DescribedPredicate.describe<JavaAccess<*>>("poziva ${osnova}.guild.Guild.sharesGuild") { pristup ->
          (pristup is JavaMethodCall || pristup is JavaMethodReference) &&
            pristup.targetOwner.name == "$osnova.guild.Guild" && pristup.name == "sharesGuild"
        },
      )
      .`as`("Guild.sharesGuild sme zvati samo API sloj (§10.1 „Uske tačke poziva”, §7.1, §8.1)")
      .allowEmptyShould(true)

    return listOf(samoModuli, uOsnovi, samoAplikacijaUOsnovi, osnovaBezModula, createProfileSamoAuth, sharesGuildSamoApi) + samoSvojInternal + samoPrijem + DOZVOLJENO.map { (izvor, dozvoljeni) ->
      val izuzetiCiljevi = izuzeci.filter { it.first == izvor }.map { it.second }.toSet()
      val zabranjeni = DOZVOLJENO.keys - izvor - dozvoljeni - izuzetiCiljevi
      val dogadjaji = DOGADJAJI[izvor].orEmpty()
      val opisDogadjaja = dogadjaji.entries.joinToString("; ") { (cilj, imena) -> "$cilj: ${imena.joinToString()}" }
      noClasses().that().resideInAPackage("$osnova.$izvor..")
        .should().dependOnClassesThat(nedozvoljenCilj(osnova, zabranjeni, dogadjaji))
        .`as`(
          "modul $izvor sme da zove samo: ${dozvoljeni.ifEmpty { setOf("nijedan modul") }.joinToString()} (tabela §4.3)" +
            if (dogadjaji.isEmpty()) "" else "; od ostalih prima samo događaje iz §5.7 ($opisDogadjaja)",
        )
        .allowEmptyShould(true)
    }
  }

  /**
   * Metode za objavu događaja u Spring-u, prepoznate po imenu na bilo kom tipu: ista imena imaju
   * `ApplicationEventPublisher`, `ApplicationContext`, `ApplicationEventMulticaster` i reaktivni `TransactionalEventPublisher`.
   * Sopstvena metoda istog imena u slušaocu lažno ruši proveru; tada je treba preimenovati.
   */
  private val OBJAVA = setOf("publishEvent", "multicastEvent")

  /** Klasa sa `@SpringBootApplication` i sve iz njenog izvornog fajla (npr. `PlatformaApplicationKt` sa `main`). */
  private val KLASA_APLIKACIJE = object : ArchCondition<JavaClass>("biti klasa aplikacije ili u njenom fajlu") {
    override fun check(klasa: JavaClass, dogadjaji: ConditionEvents) {
      val fajloviAplikacije = klasa.getPackage().classes
        .filter { it.isAnnotatedWith(SpringBootApplication::class.java) }
        .map { it.sourceCodeLocation.sourceFileName }
        .toSet()
      if (klasa.sourceCodeLocation.sourceFileName !in fajloviAplikacije) {
        dogadjaji.add(
          SimpleConditionEvent.violated(
            klasa,
            "${klasa.name} je u osnovnom paketu, a nije klasa aplikacije ni u njenom fajlu (${klasa.sourceCodeLocation})",
          ),
        )
      }
    }
  }

  /** Slušalac ne vraća vrednost; za `suspend` metodu JVM vraća `Object`, pa se pravi povratni tip čita iz Kotlin opisa. */
  private val NE_VRACA_VREDNOST = object : ArchCondition<JavaMethod>("ne vraćaju vrednost") {
    override fun check(metoda: JavaMethod, dogadjaji: ConditionEvents) {
      if (vracaVrednost(metoda)) {
        dogadjaji.add(SimpleConditionEvent.violated(metoda, "${metoda.description} vraća vrednost u ${metoda.sourceCodeLocation}"))
      }
    }
  }

  private fun vracaVrednost(metoda: JavaMethod): Boolean {
    if (metoda.rawReturnType.name == "void") return false
    val parametri = metoda.rawParameterTypes
    if (parametri.lastOrNull()?.name != "kotlin.coroutines.Continuation") return true
    // Kotlin funkcija tačno ove JVM metode (prati @JvmName i preopterećenja). Uz `open suspend fun` Kotlin pravi i
    // statičku `ime$suspendImpl(vlasnik, …)`, koja nosi anotaciju: njena funkcija je metoda `ime` bez prvog parametra.
    val jvmMetoda = if (metoda.name.endsWith("\$suspendImpl")) {
      metoda.owner.tryGetMethod(metoda.name.removeSuffix("\$suspendImpl"), *parametri.drop(1).map { it.name }.toTypedArray())
        .orElse(null)
    } else {
      metoda
    }
    val funkcija = jvmMetoda?.let { runCatching { it.reflect().kotlinFunction }.getOrNull() }
    return funkcija == null || funkcija.returnType.classifier != Unit::class
  }

  /** Metoda slušaoca: `@EventListener` ili anotacija zasnovana na njoj (`@TransactionalEventListener`, `@ApplicationModuleListener`). */
  private val SLUSALAC = DescribedPredicate.describe<JavaMethod>("slušaoci događaja (@EventListener i anotacije zasnovane na njoj)") {
    it.isAnnotatedWith(EventListener::class.java) || it.isMetaAnnotatedWith(EventListener::class.java)
  }

  private fun uModulu(klasa: JavaClass, osnova: String, modul: String) =
    klasa.packageName == "$osnova.$modul" || klasa.packageName.startsWith("$osnova.$modul.")

  /** Klasa iz zabranjenog modula, osim klase događaja koji katalog §5.7 namenjuje ovom slušaocu. */
  private fun nedozvoljenCilj(osnova: String, zabranjeni: Set<String>, dogadjaji: Map<String, Set<String>>) =
    DescribedPredicate.describe<JavaClass>("pripadaju modulu ${zabranjeni.joinToString()}") { klasa ->
      val modul = zabranjeni.firstOrNull { uModulu(klasa, osnova, it) }
      modul != null && klasa.simpleName !in dogadjaji[modul].orEmpty()
    }

  /** Proverava sva pravila i prijavljuje samo prekršena, sa klasama koje ih krše. */
  fun proveri(osnova: String, klase: JavaClasses, izuzeci: Set<Pair<String, String>> = emptySet()) {
    val povrede = pravila(osnova, izuzeci)
      .map { it.evaluate(klase) }
      .filter { it.hasViolation() }
      .map { it.failureReport.toString() }
    if (povrede.isNotEmpty()) {
      throw AssertionError(
        povrede.joinToString("\n\n") +
          "\n\nAko je poziv potreban, predloži promenu tabele §4.3 ili privremeni izuzetak u ${Izuzeci.PUTANJA}.",
      )
    }
  }
}
