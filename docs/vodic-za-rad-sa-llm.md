# Prvi implementacioni tiket uz LLM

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
Predloži konkretne scenarije: početno stanje, radnja, vidljiv rezultat
i sporedni efekti. Veži ih za kriterijume iz tiketa. Označi šta je otvoreno.
Za svaku nedoumicu ponudi opcije, posledicu svake i svoju preporuku.
Sačekaj da se usaglasimo i da izričito odobrim početak TDD-a.
```

### Kada više studenata radi isti tiket

Obično radiš sam. Ako delite nedeljiv tok, radite u paru ili, po potrebi, utroje. Odredite jednog nosioca i u tiket upišite ko preuzima koji scenario, fajlove i provere. Svakom agentu dajte isti ugovor i njegov spisak fajlova. Ako dva koraka menjaju isti fajl, prvi član završava izmenu i predaje komit i rezultat testa pre nego što drugi pokrene svog agenta na toj verziji. Svako proverava i objašnjava svoj deo. Nosilac usklađuje redosled, objedinjuje izmene i daje ceo diff svežem agentu na pregled.

## 2. Dogovorite scenarije pre prvog testa

Pre rada primeni [pravilo o završetku tiketa](nacin-rada.md#kada-je-tiket-završen). Kada se pojavi dodatna ideja, prvo proveri da li je uopšte deo dogovora.

Prođi kroz predlog kao korisnik i kao autor testa. Za svaki scenario pitaj „Šta bih izmerio da razlikujem ispravno ponašanje od greške?” Dogovorite i šta izlazi iz obima. Ako već postoji odgovor u specifikaciji, primenite ga. Ako je u pitanju lokalna implementaciona odluka, ti biraš između obrazloženih opcija. Ako izbor određuje novo obećanje prema korisniku ili drugom modulu, menja drugi tiket ili su dva izvora u sukobu, primeni odeljak 5. Neslaganje između tiketa i usvojene arhitekture rešava se postupkom iz odeljka 5.

### Obrađen primer — korisnik ponavlja join

Zamisli tiket za `POST /invites/{code}/join`. Korisnik je prijavljen. [Tok pridruživanja u §7.2](MVP_arhitektura.md) daje sledeća očekivanja. U testu proveri i stanje posle zahteva.

| Početno stanje | Radnja | Očekivani odgovor | Šta još proveravaš |
| --- | --- | --- | --- |
| Korisnik još nema članstvo, poziv važi | Prvi join | `201`, isti `guild_id`, uloga Član | Jedno aktivno članstvo i jedan novi događaj `member.joined`. |
| Aktivan Administrator ima važeći poziv | Ponovi join | `200`, isti `guild_id`, uloga Administrator | Uloga i `joined_at` ostaju isti. Nema novog upisa članstva, dodele uloge ni događaja. |
| Bivši Administrator ima status `left`, poziv važi | Ponovo se pridruži | `201`, uloga Član | Članstvo je aktivno, `joined_at` je obnovljen i dodat je jedan `member.joined`. |
| Aktivan član ima opozvan ili istekao poziv | Ponovi join | `410 invite_invalid` | Članstvo i uloga su očuvani. Broj događaja je isti. |

**Kako dokazati broj događaja.** Za test registruj jednog kontrolisanog slušaoca. Zadrži njegovu obradu pre završetka dok se poslovni zahtevi ne potvrde. Prebroj tada zapise registra samo za tog slušaoca, tip događaja i konkretno članstvo. Zatim pusti obradu i proveri da je završena. Prvim pristupom pokaži jednu objavu, a ponavljanjem na aktivnom članstvu nula novih. Registar briše zapise posle uspešne obrade. Zbog toga prazna tabela na kraju ne razlikuje ispravnu objavu od duplikata. Isti postupak možeš koristiti za upload.completed u T18.

**Primer pitanja sa opcijama.** „Za proveru ponovljenog zahteva možemo da pripremimo A) aktivnog Člana ili B) aktivnog Administratora. Obe postavke otkrivaju pogrešan HTTP status. B otkriva i slučajno vraćanje na podrazumevanu ulogu. Predlažem B. Da li prihvataš?” Kada ste razumeli ista očekivanja, zabeleži dogovorene scenarije i njihov redosled.

**Jedno eksplicitno odobrenje pokreće TDD** (razvoj vođen testovima). Tek kada postoji konsenzus, pošalji sledeće:

```text
Odobravam TDD za dogovorene scenarije [navedi ih]. Kreni od [scenario].
Samostalno radi u malim red/green/refactor ciklusima. Posle svakog ciklusa
sačuvaj stvarni dokaz i pokreni relevantnu regresiju. Nastavi na sledeći
dogovoreni scenario. Za nove slučajeve van obima primeni pravilo iz
docs/nacin-rada.md. Obične primedbe samo izdvoj za zapis, bez dodatnih
testova i popravki. Ako dogovoreni scenario zahteva promenu ugovora, stani,
objasni zašto, ponudi opcije i sačekaj moju odluku.
```

## 3. Jedan ciklus, jedan dokaz

1. **Red — pokaži kvar.** Za ponovljeni join pripremi aktivnog Administratora. Zabeleži njegovu ulogu, vreme pridruživanja i broj njegovih događaja za tu zajednicu. Pošalji važeći zahtev i proveri drugi red tabele. Pokreni samo taj test. Sačuvaj komandu i deo izlaza koji pokazuje *koje očekivanje* pada. Recimo da se vrati `200`, ali uloga postane Član. Upravo je razlika između očekivane i dobijene uloge razlog pada. To je ilustracija mogućeg kvara. U zapis prenesi ono što se zaista desilo. Grešku u pokretanju baze ili pogrešno ime testa prvo otkloni. Ako test odmah prolazi, proveri da zaista izvršava ciljnu putanju. Ako je ponašanje već pokriveno, zabeleži to i pređi na sledeći nedokazani kriterijum.
2. **Green — popravi taj slučaj.** U grani za već aktivnog člana vrati postojeću ulogu i preskoči upise. Pokreni isti test istom komandom. Sačuvaj izlaz sa imenom testa i rezultatom.
3. **Refactor — pojednostavi ako ima razloga.** Na primer, ako dve grane dupliraju formiranje odgovora, izdvoj samo zajednički deo. Ponovi ciljni test. Pokreni i regresiju, odnosno postojeće povezane testove, uključujući ranije završene scenarije prvog pristupa i povratka. Ako nešto padne, razreši pad i ponovo pokreni provere pre sledećeg ciklusa.

Komandu za test uzmi iz aktuelnog README-a, konfiguracije za izgradnju ili CI-ja na svojoj grani. Ako zavisiš od drugog dela tek pri integraciji, izdvoj rani tiket sa samostalnim testovima koji izvršavaju stvarno ponašanje. Povezivanje i proveru zajedničkog toka stavi u poseban integracioni tiket koji zavisi od ranog tiketa i ostalih potrebnih delova. Ako nedostaje osnova za funkcionalnu ili integracionu proveru iz obima tekućeg tiketa, zabeleži blokadu. Tiket ostaje otvoren dok provera ne prođe. Oznaku „prošlo” upiši tek kad vidiš stvarni izlaz. Ako predložena popravka zahteva slabiju proveru, drugi status ili drugačiji sporedni efekat, alat vraća pitanje tebi pre izmene testa.

**Integracioni test biraj prema riziku.** Za čistu funkciju često je dovoljan jedinični test. Kod join-a dva istovremena zahteva dele članstvo u PostgreSQL-u. Jedinični test sa lažnim skladištem može da prođe i ako transakcija napravi dva događaja. U integracionom testu pokreni dva zahteva za istog novog korisnika i zajednicu, preko odvojenih transakcija i sa istim važećim pozivom. Redosled odgovora može da varira. Očekuj jedan `201` i jedan `200`. Posle potvrde obe transakcije očitaj članstvo i dodelu uloge. Potvrđene objave izmeri kontrolisanim slušaocem iz odeljka 2. Očekuj jedno aktivno članstvo, jednu podrazumevanu ulogu i jedan novi `member.joined`. Zabeleži koji rizik test pokriva i kako se ponavlja.

## 4. Održavaj implementacioni zapis

Koristi jedan radni zapis vezan za tiket, na primer u njegovom opisu ili u dogovorenom dokumentu. Popuni ga čim usaglasite scenarije. Dopunjavaj ga posle svakog ciklusa, odluke i pregleda. U trajnoj projektnoj dokumentaciji sačuvaj odluke važne za održavanje, razmatrana rešenja i razloge za prihvatanje ili odbacivanje, kao i uzrok problema i način da se ispravka ponovi. Dokaz izvršenja može ostati uz tiket ili PR. Tako drugi član može da nastavi posao i ponovi proveru bez čitanja razgovora sa alatom.

```text
Tiket i odeljci specifikacije:
Dogovoreni scenariji, granice i otvorena pitanja:
Scenario na kome smo radili:
Red — komanda, test i stvarna poruka pada:
Green — šta je promenjeno, ista komanda i stvarni rezultat:
Refactor i regresija — komande i stvarni rezultati:
Integraciona provera — rizik, okruženje, komanda i ishod:
Nalaz pregleda — mesto, ispravka i ishod ponovne provere:
Implementaciona odluka, razmatrana alternativa i razlog izbora:
Problem, uzrok i ponovljivo rešenje:
Link ka usvojenoj promeni dizajna, ako je primenljivo:
```

## 5. Traži svež arhitektonski pregled

Kad prođu dogovorene provere, pokreni nov razgovor ili nezavisnog agenta u istoj radnoj grani. Daj mu tiket, specifikaciju, osnovnu granu i pristup izmeni sa testovima. Izostavi prethodni razgovor i zaključke autora da bi recenzent sam izveo očekivanja. Prvi pregled neka bude samo za čitanje.

```text
Nezavisno pregledaj izmenu za [tiket] prema [aktuelni origin/dev].
Pročitaj tiket i usvojene ugovore, pa pregledaj ceo diff i testove,
uključujući lokalne izmene. Prati podatke kroz granice modula,
transakcije, ovlašćenja i događaje koji su relevantni za ovaj tiket.
Primeni „Kada je tiket završen” iz docs/nacin-rada.md. Pregledaj jednom.
Za blokadu navedi koji dogovoreni kriterijum ili obavezna provera ne prolazi,
gde je problem i kako ga pokazati. Van obima prijavi kao izuzetak samo
konkretnu ozbiljnu posledicu po osnovni rad aplikacije. Ostalo sažmi
za evidenciju bez daljeg istraživanja. Ne proširuj kriterijume.
Ako nema blokada, jasno reci da je pregled završen. Samo izvesti.
```

Na primer, recenzent može primetiti da ponovljeni join vraća `200` i čuva ulogu, ali ipak objavi drugi `member.joined`. Potvrdi nalaz testom koji meri razliku u broju događaja, popravi kod i ponovi regresiju. Ovo je već dogovoren zahtev iz odeljka 2. [Dodatne nalaze](nacin-rada.md#odloženi-nalazi) van obima samo evidentiraj, osim kritičnog izuzetka iz pravila. Posle ispravke daj recenzentu sledeći prompt.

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

Za demonstraciju ponovljenog join-a pripremi aktivnog Administratora i važeći poziv. Pokaži početnu ulogu, pošalji zahtev i ponovo očitaj ulogu. Testom iz odeljka 2 pokaži i koliko novih objava pripada tom zahtevu. Objasni zašto je odgovor `200` i zašto još jedan događaj znači grešku čak i kada ekran izgleda ispravno. Zatim pokreni regresioni test za povratnika i pokaži zašto on dobija `201` i ulogu Član. Na kraju pokaži mesto u kodu koje pravi tu razliku i komandu kojom kolega može sam da ponovi demonstraciju.
