package rs.raf.dsrm.arhitektura

import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import rs.raf.dsrm.PlatformaApplication

/**
 * Dozvoljene zavisnosti između modula prema tabeli MVP_arhitektura §4.3 (§10.1 „Dozvoljene zavisnosti”).
 * Kontrolni testovi pokreću isto pravilo nad probnim kodom iz `rs.raf.primeri.zavisnosti`.
 */
class DozvoljeneZavisnostiTest {

  private val probniKod = ClassFileImporter().importPackages(PROBNI_PAKET)

  @Test
  fun `A3 stvarni kod postuje tabelu zavisnosti`() {
    val klase = ClassFileImporter()
      .withImportOption(ImportOption.DoNotIncludeTests())
      .importPackages("rs.raf.dsrm")

    PravilaZavisnosti.proveri("rs.raf.dsrm", klase, Izuzeci.zavisnosti(Izuzeci.izFajla()))
  }

  @Test
  fun `A3 poziv koji tabela ne dozvoljava rusi proveru, a dozvoljen poziv prolazi`() {
    assertThatThrownBy { PravilaZavisnosti.proveri(PROBNI_PAKET, probniKod) }
      .hasMessageContaining("modul users sme da zove samo: nijedan modul")
      .hasMessageContaining("ProfilUsers")
      .hasMessageContaining("ClanstvoGuild")
      .hasMessageNotContaining("NalogAuth")
  }

  @Test
  fun `A3 vazeci izuzetak propusta zavisnost`() {
    assertThatCode { PravilaZavisnosti.proveri(PROBNI_PAKET, probniKod, setOf("users" to "guild")) }
      .doesNotThrowAnyException()
  }

  @Test
  fun `A3 poziv modula platform i poziv iz njega rusi proveru`() {
    val klase = ClassFileImporter().importPackages(PAKET_PLATFORM)

    assertThatThrownBy { PravilaZavisnosti.proveri(PAKET_PLATFORM, klase) }
      .hasMessageContaining("modul users sme da zove samo: nijedan modul")
      .hasMessageContaining("ProfilKojiZovePlatform")
      .hasMessageContaining("modul platform sme da zove samo: nijedan modul")
      .hasMessageContaining("ObjavaPlatform")
  }

  @Test
  fun `A3 Real-time prima File dogadjaj iz kataloga, a direktan poziv File-a i tudji dogadjaj rusi proveru`() {
    val klase = ClassFileImporter().importPackages(PAKET_DOGADJAJI)

    assertThatThrownBy { PravilaZavisnosti.proveri(PAKET_DOGADJAJI, klase) }
      .hasMessageContaining("modul realtime sme da zove samo")
      .hasMessageContaining("PozivaFileServis")
      .hasMessageContaining("SlusaTudjiDogadjaj")
      .hasMessageNotContaining("SlusalacFajlova")
  }

  @Test
  fun `A3 Real-time samo prima File dogadjaj, a pravljenje i kopiranje dogadjaja rusi proveru`() {
    val klase = ClassFileImporter().importPackages(PAKET_OBJAVA)

    assertThatThrownBy { PravilaZavisnosti.proveri(PAKET_OBJAVA, klase) }
      .hasMessageContaining("modul realtime samo prima događaje")
      .hasMessageContaining("ObjavljujeFileDogadjaj")
      .hasMessageContaining("KopiraFileDogadjaj")
      .hasMessageNotContaining("CitaFileDogadjaj")
  }

  @Test
  fun `A3 Real-time ne objavljuje dogadjaje, a citanje svojstva prolazi bez obzira na JVM ime metode`() {
    val klase = ClassFileImporter().importPackages(PAKET_PONASANJE)

    assertThatThrownBy { PravilaZavisnosti.proveri(PAKET_PONASANJE, klase) }
      .hasMessageContaining("modul realtime samo prima događaje")
      .hasMessageContaining("ObjavljujeReviziju")
      .hasMessageContaining("ObjavljujePrekoKonteksta")
      .hasMessageContaining("VracaDogadjaj")
      .hasMessageContaining("VracaIzModulskogSlusaoca")
      .hasMessageNotContaining("CitaPrekoJvmName")
  }

  @Test
  fun `A3 Real-time ne objavljuje ni preko reference ni preko drugog tipa, a suspend slusalac bez vrednosti prolazi`() {
    val klase = ClassFileImporter().importPackages(PAKET_REFERENCE)

    assertThatThrownBy { PravilaZavisnosti.proveri(PAKET_REFERENCE, klase) }
      .hasMessageContaining("modul realtime samo prima događaje")
      .hasMessageContaining("ReferencaNaObjavu")
      .hasMessageContaining("ReferencaNaKonstruktor")
      .hasMessageContaining("ObjavaKrozDrugiTip")
      .hasMessageContaining("SuspendVracaDogadjaj")
      .hasMessageNotContaining("SuspendBezVrednosti")
  }

  @Test
  fun `A3 suspend slusalac se prepoznaje po Kotlin potpisu, i uz JvmName i uz preopterecenje`() {
    val klase = ClassFileImporter().importPackages(PAKET_SUSPEND)

    assertThatThrownBy { PravilaZavisnosti.proveri(PAKET_SUSPEND, klase) }
      .hasMessageContaining("slušalac ne vraća vrednost")
      .hasMessageContaining("SuspendVracaPreimenovan")
      .hasMessageNotContaining("SuspendJvmName")
      .hasMessageNotContaining("SuspendPreopterecen")
  }

  @Test
  fun `A3 paket koji nije modul iz tabele rusi proveru`() {
    val klase = ClassFileImporter().importPackages(PAKET_NEPOZNAT)

    assertThatThrownBy { PravilaZavisnosti.proveri(PAKET_NEPOZNAT, klase) }
      .hasMessageContaining("novi.Oznaka")
  }

  @Test
  fun `A3 izuzetak za nepoznat modul rusi proveru`() {
    assertThatThrownBy { PravilaZavisnosti.pravila(PROBNI_PAKET, setOf("users" to "obavestenja")) }
      .hasMessageContaining("obavestenja")
  }

  /** Uvoz celog produkcionog koda (i van `rs.raf.dsrm`, i Java izvori): samo folderi klasa, bez testova i biblioteka. */
  @Test
  fun `A3 sav produkcioni kod je u paketu rs dsrm`() {
    val klase = ClassFileImporter()
      .withImportOption(ImportOption.DoNotIncludeTests())
      .withImportOption(ImportOption.DoNotIncludeArchives())
      .importClasspath()

    assertThat(klase.contain(PlatformaApplication::class.java))
      .describedAs("uvoz produkcionog koda sadrži PlatformaApplication")
      .isTrue()
    PravilaZavisnosti.proveri("rs.raf.dsrm", klase, Izuzeci.zavisnosti(Izuzeci.izFajla()))
  }

  @Test
  fun `A3 kod van osnovnog paketa rusi proveru`() {
    val klase = ClassFileImporter().importPackages(PAKET_VAN)

    assertThatThrownBy { PravilaZavisnosti.proveri("$PAKET_VAN.dsrm", klase) }
      .hasMessageContaining("sav produkcioni kod je u paketu $PAKET_VAN.dsrm")
      .hasMessageContaining("PomocSpolja")
      .hasMessageNotContaining("ProfilSpolja")
  }

  @Test
  fun `A3 u osnovnom paketu je samo klasa aplikacije`() {
    val klase = ClassFileImporter().importPackages(PAKET_KOREN)

    assertThatThrownBy { PravilaZavisnosti.proveri(PAKET_KOREN, klase) }
      .hasMessageContaining("samo klasa aplikacije")
      .hasMessageContaining("MostUKorenu")
      .hasMessageNotContaining("ProbnaAplikacija")
  }

  @Test
  fun `A3 fajl klase aplikacije ne prenosi poziv izmedju modula`() {
    val klase = ClassFileImporter().importPackages(PAKET_APLIKACIJA)

    assertThatThrownBy { PravilaZavisnosti.proveri(PAKET_APLIKACIJA, klase) }
      .hasMessageContaining("ne zavisi od modula")
      .hasMessageContaining("AplikacijaSaFunkcijomKt")
      .hasMessageContaining("ClanstvoAplikacija")
  }

  @Test
  fun `A3 internal paket drugog modula rusi proveru i kad je oznacen sa NamedInterface`() {
    val klase = ClassFileImporter().importPackages(PAKET_IMENOVANI)

    assertThatThrownBy { PravilaZavisnosti.proveri(PAKET_IMENOVANI, klase) }
      .hasMessageContaining("internal paket modula users")
      .hasMessageContaining("KoristiOtvorenu")
      .hasMessageNotContaining("KoristiSvojInternal")
  }

  @Test
  fun `A3 Real-time ne pravi dogadjaj iz kataloga ni kad ga ne objavljuje`() {
    val klase = ClassFileImporter().importPackages(PAKET_PRAVLJENJE)

    assertThatThrownBy { PravilaZavisnosti.proveri(PAKET_PRAVLJENJE, klase) }
      .hasMessageContaining("modul realtime samo prima događaje")
      .hasMessageContaining("PraviFileDogadjaj")
      .hasMessageContaining("calls constructor")
  }

  @Test
  fun `A1 Users createProfile sme zvati samo Auth, poziv iz drugog modula rusi proveru`() {
    val klase = ClassFileImporter().importPackages(PAKET_USKA_TACKA)

    assertThatThrownBy { PravilaZavisnosti.proveri(PAKET_USKA_TACKA, klase) }
      .hasMessageContaining("Users.createProfile sme zvati samo Auth")
      .hasMessageContaining("ProfilApi")
      .hasMessageNotContaining("NalogAuth")
  }

  /** Test 13 (T09 #26): §10.1 „Uske tačke poziva”, Guild.shares_guild zove samo API sloj (§7.1, §8.1). */
  @Test
  fun `A1 Guild sharesGuild sme zvati samo API sloj, poziv iz drugog modula rusi proveru`() {
    val klase = ClassFileImporter().importPackages(PAKET_DELI_ZAJEDNICU)

    assertThatThrownBy { PravilaZavisnosti.proveri(PAKET_DELI_ZAJEDNICU, klase) }
      .hasMessageContaining("Guild.sharesGuild sme zvati samo API sloj")
      .hasMessageContaining("PorukaMessage")
      .hasMessageNotContaining("ProfilApi")
  }

  @Test
  fun `A3 AWS SDK je ogranicen na file internal blob s3 adapter`() {
    // §10.1 „Moduli ne zavise od implementacije skladišta": ArchUnit — AWS SDK
    // samo u file.internal.blob.s3; ostatak koda vidi samo BlobStore (internal).
    val klase = ClassFileImporter()
      .withImportOption(ImportOption.DoNotIncludeTests())
      .withImportOption(ImportOption.DoNotIncludeArchives())
      .importClasspath()

    noClasses()
      .that().resideOutsideOfPackage("rs.raf.dsrm.file.internal.blob.s3..")
      .should().dependOnClassesThat().resideInAnyPackage("software.amazon.awssdk..")
      .check(klase)
  }

  private companion object {
    const val PAKET_VAN = "rs.raf.primeri.van"
    const val PAKET_KOREN = "rs.raf.primeri.koren"
    const val PAKET_IMENOVANI = "rs.raf.primeri.imenovani"
    const val PAKET_PRAVLJENJE = "rs.raf.primeri.pravljenje"
    const val PAKET_APLIKACIJA = "rs.raf.primeri.aplikacija"
    const val PROBNI_PAKET = "rs.raf.primeri.zavisnosti"

    /** Poseban probni paket: povreda ovde ne utiče na kontrolni test važećeg izuzetka iznad. */
    const val PAKET_PLATFORM = "rs.raf.primeri.platforma"
    const val PAKET_DOGADJAJI = "rs.raf.primeri.dogadjaji"
    const val PAKET_NEPOZNAT = "rs.raf.primeri.nepoznat"
    const val PAKET_OBJAVA = "rs.raf.primeri.objava"
    const val PAKET_PONASANJE = "rs.raf.primeri.ponasanje"
    const val PAKET_REFERENCE = "rs.raf.primeri.reference"
    const val PAKET_SUSPEND = "rs.raf.primeri.suspendovani"
    const val PAKET_USKA_TACKA = "rs.raf.primeri.uska_tacka"
    const val PAKET_DELI_ZAJEDNICU = "rs.raf.primeri.deli_zajednicu"
  }
}
