# Prvi implementacioni tiket uz LLM

Za novi rad primeni [pravila za razumljive testove](razumljivi-testovi.md). Već izložene delove ne izlažeš ponovo.

Počni od tiketa. Pročitaj ga i svojim rečima dovrši rečenicu „Kada korisnik uradi ___, treba da vidi ___, a u sistemu treba da se promeni ___.” Ako ti nedostaje deo odgovora, to je prvo pitanje za razgovor sa alatom. Cilj je da na kraju samostalno pokažeš ponašanje, objasniš odluku u kodu i ponoviš proveru.

## 1. Otvori repo i daj alatu kontekst

Za prvi klon, izbor alata i primere komandi pogledaj [lokalni početak i nedeljnu sinhronizaciju](lokalni-pocetak.md).

U tiketu pronađi kriterijume prihvatanja i zavisnosti. Pri nedeljnom izboru pogledaj [tabelu tiketa u roadmapu](roadmap-mvp.md). Za osnovni nedeljni zadatak svi prethodnici su već na `dev` na početku sesije. Ako završiš ranije, možeš uzeti dodatnu karticu čim su njeni prethodnici spojeni. Kreni od ažurnog `dev` i ne oslanjaj se na tuđu nespojenu granu. Za ponašanje pročitaj odgovarajući odeljak [arhitekture MVP-a](MVP_arhitektura.md), povezane [odluke](odluke.md) i [granice MVP-a](obim.md). Ako tiket menja ono što korisnik vidi, pogledaj i [slučajeve upotrebe](slucajevi-upotrebe-mvp.md).

Otvori terminal u svom klonu repozitorijuma. Ako si u deljenom direktorijumu `DSRM Sekcija`, prvo ukucaj `cd platforma`. Proveri lokaciju i stanje grane:

```sh
git rev-parse --show-toplevel
git status --short --branch
```

Prva komanda treba da prikaže putanju do tvog klona projekta `platforma`. Druga prikazuje granu i lokalne izmene. Za tiket pripremi svoju granu prema [uputstvu za doprinos](../CONTRIBUTING.md). Ako već koristiš Codex CLI, iz korena repoa ukucaj `codex` i u otvorenu sesiju nalepi prompt ispod. U grafičkom alatu otvori taj isti direktorijum kao radni prostor i započni nov razgovor. Ako alat ne može da pročita tiket, nalepi ceo tekst sa kriterijumima. Zameni tekst u uglastim zagradama svojim podacima.

```text
Radimo na tiketu [broj i tekst ili link]. Za sada samo čitaj. Pronađi
relevantne odeljke specifikacije, odluke, postojeći kod i testove.
Navedi putanje koje si pročitao. Objasni cilj, granice i zavisnosti.
Pročitaj docs/razumljivi-testovi.md. Prvo navedi postojeće provere koje
možemo da upotrebimo. Predloži najmanji skup novih primera u tabeli
„početno stanje | radnja | očekivani rezultat | zašto je važno”.
Kreni od glavnog toka, tipične greške ako postoji i bitne granice.
Bez kvote i kombinovanja svih varijanti. Za svaki dodatni primer navedi
koji dogovoreni kvar jedino on otkriva. Izdvoji obavezne složene provere,
razlog, ko ih pokriva i šta još nedostaje. Označi otvorena pitanja.
Za svaku nedoumicu ponudi opcije, posledicu svake i svoju preporuku.
Sačekaj da se usaglasimo i da izričito odobrim početak TDD-a.
```

### Kada više studenata radi isti tiket

Obično radiš sam. Ako delite nedeljiv tok, radite u paru ili, po potrebi, utroje. Odredite jednog nosioca i u tiket upišite ko preuzima koji scenario, fajlove i provere. Svakom agentu dajte isti ugovor i njegov spisak fajlova. Ako dva koraka menjaju isti fajl, prvi član završava izmenu i predaje komit i rezultat testa pre nego što drugi pokrene svog agenta na toj verziji. Svako proverava i objašnjava svoj deo. Nosilac usklađuje redosled, objedinjuje izmene i daje ceo diff svežem agentu na pregled.

## 2. Dogovorite scenarije pre prvog testa

Pre rada primeni [pravilo o završetku tiketa](nacin-rada.md#kada-je-tiket-završen). Kada se pojavi dodatna ideja, prvo proveri da li je uopšte deo dogovora.

Prođi kroz predlog kao korisnik i kao autor testa. Za svaki scenario pitaj „Šta bih izmerio da razlikujem ispravno ponašanje od greške?” Dogovorite i šta izlazi iz obima. Ako već postoji odgovor u specifikaciji, primenite ga. Ako je u pitanju lokalna implementaciona odluka, ti biraš između obrazloženih opcija. Ako izbor određuje novo obećanje prema korisniku ili drugom modulu, menja drugi tiket ili su dva izvora u sukobu, primeni odeljak 5. Neslaganje između tiketa i usvojene arhitekture rešava se postupkom iz odeljka 5.

### Primer dogovora

Pogledaj [tri primera za slanje poruke](razumljivi-testovi.md#pre-pisanja-koda). Ako je zahtev stigao do servera, ali se odgovor izgubio, korisnik će pokušati ponovo. Zato u trećem primeru ponavljamo isti zahtev sa istim identifikatorom. Sa novim identifikatorom proveravali bismo slanje druge poruke.

Ako ti kod testa deluje komplikovano, možeš u svakom trenutku da kažeš agentu sledeće.

```text
Ovde sam se izgubio [deo testa]. Prvo pojednostavi pripremu i proveru
bez slabljenja očekivanja. Koristi jedan konkretan primer, jasna imena
i što manje pomoćnih funkcija. Zatim mi ukratko objasni nepoznati korak.
Pokaži šta bi palo da se greška vrati. Ne dodaj nove slučajeve.
```

**Jedno eksplicitno odobrenje pokreće TDD** (razvoj vođen testovima). Tek kada postoji konsenzus, pošalji sledeće:

```text
Odobravam TDD za dogovorene scenarije [navedi ih]. Kreni od [scenario].
Za svaki test koristi jednu jasnu priču, kratku pripremu, radnju i proveru
vidljivog ishoda. Izbegni ispitivanje privatnih funkcija, suvišne zamene
zavisnosti, tajmere i skrivenu pripremu. Ne dodaj druge varijante.
Samostalno radi u malim red/green/refactor ciklusima. Posle svakog ciklusa
sačuvaj stvarni dokaz i pokreni relevantnu regresiju. Nastavi na sledeći
dogovoreni scenario. Za nove slučajeve van obima primeni pravilo iz
docs/nacin-rada.md. Obične primedbe samo izdvoj za zapis, bez dodatnih
testova i popravki. Ako dogovoreni scenario zahteva promenu ugovora, stani,
objasni zašto, ponudi opcije i sačekaj moju odluku.
```

## 3. Jedan ciklus, jedan dokaz

1. **Red — pokaži kvar.** Napiši test „Ponovljeno slanje iste poruke ne pravi duplikat”. Pripremi jednu poslatu poruku i ponovi zahtev sa istim `client_id`. Proveri identitet, broj poruke i koliko je poruka u istoriji. Pokreni taj test. Ako očekuješ jednu poruku, a vidiš dve, otkrio si duplikat. Zapiši stvarni rezultat i komandu. Ako test već prolazi, proveri putanju i iskoristi postojeći dokaz. Nemoj veštački izazivati pad. Greška pri pokretanju baze ne dokazuje kvar funkcionalnosti.
2. **Green — popravi taj slučaj.** Implementiraj vraćanje postojeće poruke za ponovljeni zahtev prema ugovoru. Pokreni isti test istom komandom i sačuvaj rezultat.
3. **Refactor — pojednostavi ako ima razloga.** Ukloni suvišnu pripremu ili duplirani kod. Ponovi test i povezane ranije provere, uključujući prvo slanje. Razreši pad pre sledećeg ciklusa.

Komandu za test uzmi iz aktuelnog README-a, konfiguracije za izgradnju ili CI-ja na svojoj grani. Ako zavisiš od drugog dela tek pri integraciji, izdvoj rani tiket sa samostalnim testovima koji izvršavaju stvarno ponašanje. Povezivanje i proveru zajedničkog toka stavi u poseban integracioni tiket koji zavisi od ranog tiketa i ostalih potrebnih delova. Ako nedostaje osnova za funkcionalnu ili integracionu proveru iz obima tekućeg tiketa, zabeleži blokadu. Tiket ostaje otvoren dok provera ne prođe. Oznaku „prošlo” upiši tek kad vidiš stvarni izlaz. Ako predložena popravka zahteva slabiju proveru, drugi status ili drugačiji sporedni efekat, alat vraća pitanje tebi pre izmene testa.

**Integraciju biraj prema riziku.** Za ponovljeni zahtev prati rezultat u istoriji. Posebnu proveru istovremenih upisa traži kada je deo ugovora, kao u T12. [Kako razdvojiti ove provere](razumljivi-testovi.md#kada-je-potrebna-složenija-provera).

<details>
<summary>Za T18 i druge tikete koji moraju dokazati broj trajnih objava</summary>

Registruj kontrolisanog testnog slušaoca i zadrži njegovu obradu pre završetka. Posle potvrde poslovnih zahteva prebroj zapise registra za tog slušaoca, tip događaja i konkretan objekat. Zatim pusti obradu i potvrdi završetak. Za deset istovremenih zahteva `complete` istog otpremanja očekuje se jedna potvrđena objava `upload.completed`. Registar briše uspešno obrađene zapise, pa prazna tabela na kraju ne otkriva duplikate.

</details>

## 4. Održavaj implementacioni zapis

U istom zapisu uz tiket ili PR čuvaj dogovorenu tabelu, granice i linkove ka postojećim proverama. Za svaki novi primer dopiši komandu, stvarni pad ako ga je bilo, izmenu, prolaz i povezanu regresiju. Jedan link na isti izlaz je dovoljan. Za posebnu proveru navedi rizik, nosioca i rezultat. Dodaj ishod pregleda. Kad postoji važna odluka ili problem, u projektnoj dokumentaciji zabeleži razmotrene opcije, razlog izbora, uzrok i način ponavljanja rešenja.

## 5. Traži svež arhitektonski pregled

Kad prođu dogovorene provere, pokreni nov razgovor ili nezavisnog agenta u istoj radnoj grani. Daj mu tiket, specifikaciju, osnovnu granu i pristup izmeni sa testovima. Izostavi prethodni razgovor i zaključke autora da bi recenzent sam izveo očekivanja. Prvi pregled neka bude samo za čitanje.

```text
Nezavisno pregledaj izmenu za [tiket] prema [aktuelni origin/dev].
Pročitaj tiket i usvojene ugovore, pa pregledaj ceo diff i testove,
uključujući lokalne izmene. Prati podatke kroz granice modula,
transakcije, ovlašćenja i događaje koji su relevantni za ovaj tiket.
Prema docs/razumljivi-testovi.md proveri da li su novi primeri jasni,
da li se ponavljaju i šta zaista nedostaje prema dogovoru. Predloži
pojednostavljenje uz očuvan dokaz. Ne zahtevaj više testova radi broja.
Primeni „Kada je tiket završen” iz docs/nacin-rada.md. Pregledaj jednom.
Za blokadu navedi koji dogovoreni kriterijum ili obavezna provera ne prolazi,
gde je problem i kako ga pokazati. Van obima prijavi kao izuzetak samo
konkretnu ozbiljnu posledicu po osnovni rad aplikacije. Ostalo sažmi
za evidenciju bez daljeg istraživanja. Ne proširuj kriterijume.
Ako nema blokada, jasno reci da je pregled završen. Samo izvesti.
```

Ako se ponovljeni zahtev prikaže dva puta u istoriji, već dogovoreni primer otkriva kvar. Ispravi ga i pokreni isti test. [Dodatne nalaze](nacin-rada.md#odloženi-nalazi) van obima samo evidentiraj, osim kritičnog izuzetka iz pravila. Posle ispravke daj recenzentu sledeći prompt.

```text
Proveri samo ispravke blokada [spisak] i njihove neposredne posledice.
Za svaku reci da li sada prolazi dogovoreni scenario. Nemoj ponovo
pregledati ceo tiket, dodavati scenarije ni tražiti nova poboljšanja.
Ako blokada ostaje, opiši je za razgovor sa mentorom. Završi pregled.
```

**Ako je opravdana promena dizajna, javi mentoru odmah.** Zaustavi rad koji zavisi od promene. Pošalji važeći ugovor, konkretan slučaj u kome pravi problem, razmotrene opcije i posledice po druge tikete. Na sesiji sekcije raspravite predlog i zabeležite odluku. Ako je promena prihvaćena, prvo međusobno usaglasite arhitekturu, dnevnik odluka, pogođene ugovore, tikete i scenarije. Kada pregled dokumentacije potvrdi da su svi pogođeni ugovori usaglašeni, nastavi zavisnu implementaciju prema očekivanjima dogovorenim sa tobom. Ako postojeći dizajn ostaje na snazi, ispravite implementaciju prema njemu.

## 6. Predaj PR i demonstriraj rezultat

Otvori pull request (PR) za svoj tiket i popuni [šablon](../.github/pull_request_template.md). Poveži tiket i implementacioni zapis. Navedi šta je promenjeno, kako drugi član može da ponovi provere, stvarne rezultate i ishod nezavisnog pregleda. Ukratko opiši gde je alat pomogao i šta si lično proverio. Kao nosilac, uskladi granu tiketa sa aktuelnim `dev`, proveri konačnu verziju i spoji PR u `dev` prema uputstvu za doprinos. Ljudsko odobrenje PR-a tiketa je dobrovoljno. Za izdanje mentor bira SHA sa `dev`, proverava tog kandidata i spaja ga u `main`. Ako usklađivanje promeni već pregledani kod, ponovi pogođene provere i vrati izmenjeni deo nezavisnom agentu.

Pred spajanje daj agentu ovaj prompt. Otvori **Checks** na PR-u i proveri rezultat prema [uputstvu za završnu proveru](../CONTRIBUTING.md#završna-provera-pre-spajanja).

```text
Proveri da grana mog tiketa uključuje aktuelni origin/dev. Pronađi komande
za sve postojeće testove projekta, uključujući druge module i samostalne
testove iz ranijih tiketa. Za konačnu kombinovanu verziju navedi šta je
pokrenuto, šta je prošlo, palo ili preskočeno i gde se vidi rezultat.
Proveri najnovije CI izvršavanje na PR-u i, ako tiket traži dodatnu proveru, njen rezultat. Ako nemaš pristup, navedi šta da proverim u Checks i koje dokaze treba da potvrdim za isti SHA.
Ako je neki obavezan test izostao ili pao, ostavi PR otvoren i predloži
kako da utvrdimo uzrok. Ako se grana tiketa ili dev promene, ponovi proveru.
```

Na sesiji [pokaži samo novi deo](razumljivi-testovi.md#na-sesiji). Za ponovljeno slanje prikaži isti identifikator u oba zahteva i jednu poruku u istoriji. Objasni šta bi se videlo da je napravljena kopija. Pokaži odgovarajuće mesto u kodu i komandu za ponavljanje. Već održana izlaganja se ne ponavljaju.
