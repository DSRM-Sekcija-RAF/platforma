# Od praznog repozitorijuma do prvog pilota

Oznake T01–T28 i izdvojene kartice sa slovnim sufiksom odgovaraju naslovima na [GitHub Project tabli](https://github.com/orgs/DSRM-Sekcija-RAF/projects/1). Svaka kartica ispod opisuje ishod, početne scenarije i deo specifikacije koji student i agent čitaju zajedno. Rad na izabranom tiketu opisuje [vodič za rad sa LLM agentom](vodic-za-rad-sa-llm.md).

## Kako izabrati sledeći tiket

Svaki student sam preuzima slobodan tiket iz kolone „Spremno za rad”. Svi prethodnici tog tiketa već su spojeni u `dev`. Ko završi ranije može odmah uzeti novootključanu karticu. Prva tri rasporeda ispod daju osam samostalnih zadataka. Svaka kartica sa slovnim sufiksom ima svoj PR, izvršiv dokaz i ograničen obim. Osnovni broj označava integraciju u aplikaciju i ima zaseban kriterijum završetka. Mentor proverava povezanu grupu završenih tokova na kandidatu za izdanje.

## Prva tri izbora tiketa za šestoro na backendu i dvoje na frontendu

Oznake B1–B6 i F1–F2 predstavljaju mesta u raspodeli. B2 je kolega koji već radi na S3. Svaka kolona sa tiketima čini jednu nezavisnu grupu. Na sesiji svako preuzima prvi spreman tiket. Dalje kolone su predlozi za naredni izbor. Kada se spoje svi prethodnici, student može da preuzme slobodnu karticu. Posle spajanja nosilac proverava red „Proveri posle spajanja” i ažurira status neposrednih naslednika prema [pravilima table](nacin-rada.md). Tim proverava procenu trajanja na sesiji u odnosu na raspoloživih 3–6 sati kod kuće.

| Mesto | Prva raspodela | Druga raspodela | Treća raspodela |
|---|---|---|---|
| B1 | T01 · pokretanje Kotlin aplikacije i PostgreSQL-a | T03 · CI i granice modula | T26a · postavljanje proxy-ja i izolacija skladišta |
| B2 | T05a · stvarne RustFS provere uz postojeći S3 primer | T05 · adapter i zajednički ugovorni test | T20a · čišćenje bloba bez referenci |
| B3 | T06a · nalozi i sesije u PostgreSQL-u | T06 · registracija i prijava | T07 · rotacija i opoziv sesija |
| B4 | T08a · matrica dozvola | T04 · trajni događaji i restart | T08 · zajednica i provera prava |
| B5 | T12a · redni brojevi i duplikati poruka | T14a · veza, otkucaj i bafer u Real-time modulu | T13a · revizije i stanje pročitanosti u bazi |
| B6 | T17a · integritet stabla foldera | T19a · veza između resursa, verzije i bloba | T18a · stanje otpremanja i konkurentni complete |
| F1 | T02 · pokretanje klijenta i prvi ekran | T11a · sesija u klijentu i obnova zahteva | T15a · uloge i prikaz članova |
| F2 | T16a · primena revizija poruke na klijentu | T24a · prikaz napretka i stanja otpremanja | T25a · navigacija kroz foldere i izbor priloga |

**Ako neko završi pre ostalih.** Sve tri kolone mogu se proći i tokom iste nedelje. Prvog dana najviše drugih poslova oslobađaju T01 (backend osnova) i T02 (frontend osnova). Ako su svi ostali još na prvim karticama, B1 posle T01 može odmah uzeti slobodan T04 ili T14a, B6 posle T17a može uzeti T19a, a F1 posle T02 ima više spremnih frontend kartica. Za B2, B3, B4, B5 i F2 završetak samo njihovog prvog tiketa u toj situaciji još ne otključava slobodan drugi tiket. Kada kolega spoji potrebnu osnovu, spremni naslednici prelaze u „Spremno za rad”. Član koji preuzme slobodnu karticu upisuje sebe kao nosioca.

**Dogovor na početku prve sesije.** Pripremiti zajednički `dev` prema uputstvu za doprinos. Zajedno odabrati frontend stek i mesto za logiku razgovora. F2 za prvu proveru koristi test koji može samostalno da pokrene iz terminala (npr. čist JS modul i ugrađeni `node --test`), a F1 vodi zajednički manifest, zaključane verzije i konfiguraciju izgradnje. B1 vodi zajednički build, Compose, konfiguraciju baze i pravljenje praznih šema. B2 radi u sopstvenom direktorijumu za proveru RustFS-a. B3, B5 i B6 mogu odmah pokrenuti sopstvene SQL testove pomoću `psql` i prazne odgovarajuće šeme u lokalnom PostgreSQL-u 15+, uključujući instalaciju u jednokratnom kontejneru. Isti migracioni SQL kasnije ulazi u aplikaciju. B4 može pokrenuti mali Kotlin test čiste funkcije pomoću lokalnog Kotlin kompajlera. Komanda i potrebni alati ulaze uz svaku predaju.

Na početnoj sesiji fiksirati putanje iz §4.4, komandne alate i redosled migracija. Kao podrazumevani dogovor, rezervisati različite verzije prvih SQL migracija i spojiti ih rastućim redom u kratkom zajedničkom terminu. SQL test svakog studenta radi samostalno i pre spajanja T01. Prve SQL kartice mogu predati i spojiti svoje migracije sa samostalnim dokazom kad Flyway osnova još nije dostupna. B1 u T01 rezerviše početnu verziju za šeme i pokreće sve tada prisutne migracije. Od trenutka kad je Flyway dostupan, svaka nova SQL kartica proverava i zajedničko pokretanje. Ako ranija migracija kasni, kasnije završeni rad može da se spoji prvi; zakašnjeloj migraciji dodeliti sledeću slobodnu verziju pre njenog prvog spajanja. Već primenjene verzije ostaju trajne. Pri spajanju proveriti praznu bazu i nadogradnju sa prethodnog stanja na dev. B1 dokumentuje zajedničku komandu. Svako menja migracije i testove svog modula. Zajednički README i build podešavanja dopunjava njihov nosilac tako da dva agenta ne zamene isti sadržaj.

**Posle početnih talasa.** Tim na svakoj sesiji proverava koji tokovi već rade na `dev`. Sledeće raspodele pokazuju gde se kapacitet ponovo otvara. Redovi su uslovi za raspodelu, a datume određuje rezultat prethodne nedelje.

| Kada je osnova spremna | Poslovi koje vredi raspodeliti istovremeno |
|---|---|
| Posle T06 i T11a za prijavu, odnosno T08, T10 i T16c za navigaciju | T11c i T11d se rade paralelno. T11b koristi T11c kada stigne T07. T11 povezuje T11b i T11d sa zajednicama i kanalima iz T09 i T10. |
| Posle T08 | T09 (članstvo), T10 (kanali) i T17 (folderi) mogu različitim backend studentima. Na sesiji dogovoriti različite fajlove servisa i migracija u modulu Guild. Trku između uklanjanja i brisanja proverava poseban T10b kada su obe operacije dostupne. |
| Posle članstva, kanala, foldera i adaptera | T12 (poruke) i T18 (otpremanje) mogu teći uporedo sa T11 (frontend). Ako je po jednom od ovih složenijih tokova potreban par, jedan student vodi implementaciju servisa, drugi vodi određene scenarije integracionih testova. |
| Kada postoje poruke i otpremanje | T13 i T19 razvijaju se uporedo. Posle T19 odvojiti T20 (oporavak) i T21 (preuzimanje i brisanje resursa). Oba koriste proverenu operaciju čišćenja iz T20a. |
| Kada su spremni Message, File i WS | T22, T23 i T24 mogu odvojeno čim svaki ispuni svoje prethodnike. T15 i T16 mogu uzeti različiti frontend studenti. T26 pripremiti paralelno sa završnim UI radom kada su dostupne stvarne rute. Na kraju se rad sužava na T25, T27 i T28. |

Primer kasnije podele sa tri spremna backend tiketa: B3 i B4 u T09 podele članstvo i konkurentne testove, B1 i B5 u T10 podele operacije kanala i brisanje zajednice, a B2 i B6 u T17 podele stablo foldera i proveru prava. Na frontendu F1 može raditi T11c, a F2 T16b. Svaki par dogovara granicu fajlova i spaja svoj zajednički PR. Ovakva podela ima smisla samo ako su ove kartice zaista spremne i njihovi učesnici mogu raditi istovremeno.

Ako je manje spremnih kartica nego ljudi, tim proverava može li se iz sledećeg tiketa izdvojiti trajan deo sa sopstvenim testom. Tim tada dodaje novu karticu i povezuje je kao prethodnika integracionog tiketa. Ako je jedini smisleni posao zajedničko izvršavanje jednog scenarija, na tom scenariju radi par ili, izuzetno, troje članova. Raspored ne zahteva osam paralelnih grana tokom završne demonstracije.

## Procena roka od tri do četiri nedelje

Prethodne tri kolone služe raspodeli paralelnog rada. Za pokušaj završetka u četiri nedelje, nosioci spajaju spremne PR-ove u `dev` tokom nedelje, a članovi mogu odmah da preuzmu otključane kartice. Za ubrzani ritam preporučuje se zajednički pregled napretka svakog ili svakog drugog dana. Mentor može spojiti proverenog kandidata u `main` čim povezani tok radi i prođu provere izdanja. Spajanje u `dev` otključava naredne implementacione tikete. Ako se završi samo osam kartica nedeljno, posle tri nedelje ostaje 26 od 50. Među preostalim karticama postoji lanac od osam uzastopnih završetaka, od kanala (T10) do provere pilota (T28).

Osam studenata sa po tri sata na sesiji i tri do šest sati kod kuće ima ukupno 48–72 studentska sata nedeljno. Za četiri nedelje to je 192–288 sati, od čega 48–72 sata pripada dvoma na frontendu. U te sate ulaze i upoznavanje sa alatima, dogovor o scenarijima, integracija, pregled i demonstracija. Broj kartica pomaže pri računanju potrebnog tempa, ali one imaju različit obim.

| Kontrolna tačka | Šta proveriti na stvarnoj verziji | Kako koristiti rezultat |
|---|---|---|
| Kraj prve nedelje | Šta se pokreće iz čistog klona? Koliko je trajao ceo prvi krug, od dogovora do prolazne provere na dev? Da li su uz osnovu krenuli T04 i T06 i da li T05a ima stvarne rezultate? | Procenu uporediti sa preostalim poslom po oblasti i najdužim lancem. Ako osnova ili direktan prenos još imaju otvorenu prepreku, korigovati cilj za četvrtu nedelju. |
| Kraj druge nedelje | Cilj za ubrzani tempo je da se dva korisnika mogu prijaviti i pridružiti zajednici i da su timovima dostupni pravi ugovori za poruke i upload. | Prednost dati granama koje otključavaju druge: T08 pa T09/T10/T17, zatim T12 i T18. Ako integracija kasni, dogovoriti tačno koji povezani tok će se demonstrirati u četvrtoj nedelji. |
| Kraj treće nedelje | Za pokušaj punog pilota u četvrtoj nedelji već treba pokazati stvarne poruke i uspešno otpremanje i preuzimanje verifikovanog materijala u pregledaču. Popisati koliko ostaje za priloge, opoziv, WS nadoknadu, postavljanje i oporavak. | Rezervisati završne dane za T27/T28. Ako je ostalo ozbiljno povezivanje modula, četvrta nedelja služi za demonstraciju zaokružene verzije. Datum punog pilota pomeriti uz očuvanje njegovih kriterijuma. |

## Šta sekcija može da demonstrira

| Demonstracija | Potrebni tiketi |
|---|---|
| Iz čistog klona pokreću se server, klijent i prve provere | T01–T03 i njihovi prethodnici |
| Dva korisnika ulaze u istu zajednicu preko poziva | T04, T06–T11 sa prethodnicima |
| Članovi razgovaraju, vide prisustvo i nadoknađuju propuštene poruke | T12–T16 sa prethodnicima |
| Član otprema materijal u folder i drugi član ga prilaže poruci | T17–T25 sa prethodnicima |
| Sekcija može da postavi, proveri i obnovi pilot | T26–T28 sa prethodnicima |

Predlog organizacije table i paralelnog rada je u [načinu rada sekcije](nacin-rada.md). Granu za svaki tiket i postupak spajanja opisuje [uputstvo za doprinos](../CONTRIBUTING.md).

**Zajednički uslov završetka svake kartice.** Pre izmene dogovorite [najmanji skup razumljivih primera](razumljivi-testovi.md). U nastavku su za preostale tikete izdvojeni početni primeri i posebne provere. Primeri su smernice za izbor. Jedan kriterijum ne zahteva automatski zaseban novi test. Povežite relevantne zahteve iz §9 i §10.1 sa postojećim dokazima i dopunite samo ono što nedostaje. Nosilac dogovara sa mentorom ko preuzima zahtevnu proveru ako je potrebna pomoć. Već izloženi delovi se ne ponavljaju.

Za novi kod važe TDD, kratak zapis i jedan [nezavisan pregled u dogovorenim granicama](nacin-rada.md#kada-je-tiket-završen). Svaki trajni događaj ima proveru atomarnosti, a svaki novi slušalac proveru dvostruke isporuke. Migracije, indeksi i ograničenja stižu uz tok koji ih koristi. Kasniji integracioni tiketi proveravaju ponašanje spojenih delova. Pre spajanja moraju proći svi do tada uvedeni automatski testovi projekta na kombinaciji izmene i aktuelnog `dev`. [Završna provera i dokaz za PR](../CONTRIBUTING.md#završna-provera-pre-spajanja).

Oznaka § upućuje na [arhitekturu MVP-a](MVP_arhitektura.md). Uz nju važe [dnevnik odluka](odluke.md), [granice i ograničenja MVP-a](obim.md) i [slučajevi upotrebe sa skicama](slucajevi-upotrebe-mvp.md). Obim definiše §0.2, a redosled provera §10.5. Svaki tiket sadrži vezu sa prethodnicima, relevantnim odeljkom specifikacije, zajedničkim uslovom završetka i studentskim vodičem.

## Osnova koju svi mogu da pokrenu

**T01 · Pokrenuti backend i PostgreSQL iz čistog klona**  
**Prethodnici** — nema. **Izvor** — §3.3, §3.5, §4, §6.1–6.2, odluke 1–6.  
**Proveri posle spajanja** — T03, T04, T05, T06, T13a, T14a, T18a, T26a.  
Isporučiti jednu Kotlin aplikaciju, proverene verzije Spring Boot-a i Modulith-a prema odluci 3, PostgreSQL 15+, početne Flyway migracije i uputstvo sa komandama. Prihvatanje počinje izvršivom proverom pokretanja. Na praznoj bazi nastaju šeme, ponovljeni start čuva podatke, a provera zdravlja razlikuje dostupnu i nedostupnu bazu. Zabeležiti stvarno isprobane verzije. Ako ugovoreni stek nije kompatibilan, priložiti mali ponovljiv primer za odluku sekcije.

**T02 · Pokrenuti veb-klijent i njegov prvi test**  
**Prethodnici** — nema. **Izvor** — §3.1–3.2, §8.2, odluka 32.  
**Proveri posle spajanja** — T03, T11a, T15a, T16b, T16c, T24a, T25a, T26a.

Izabrati i obrazložiti minimalan frontend stek unutar dogovorenog okvira ako izbor još nije napravljen. Isporučiti jednu aplikaciju, test-runner i komande za razvoj i izgradnju. Iz čistog klona test pokreće početni ekran. Promena teme i jezika preživljava ponovno učitavanje u istom pregledaču. Statički izlaz se može poslužiti preko proxy-ja iz T26.

**T03 · Uključiti izvršive arhitektonske provere u CI**  
**Prethodnici** — T01, T02. **Izvor** — §4.2–4.4, §6.9, §10.1, §10.5.  
**Proveri posle spajanja** — T26.  
Pokrenuti Modulith verify, ArchUnit pravila za dozvoljene pozive, integracionu proveru pristupa šemi, upit za nedozvoljene strane ključeve i gitleaks. Pokazati na privremenoj namernoj povredi da pravilo pada, zatim na ispravnom stanju da prolazi. Dodavati konkretne provere uskih tačaka uz prve pozivaoce.

- **Automatizacija.** Uvesti GitHub Actions za otvaranje i ažuriranje PR-a prema `dev` i za PR izdanja prema `main`. Proverava se predloženi rezultat spajanja sa ciljnom granom. Pokrenuti sve postojeće testove backenda i frontenda, uključujući samostalne testove ranijih tiketa i navedene arhitektonske provere. U uputstvima navesti imena očekivanih poslova, šta svaki pokreće i lokalne komande. Obavezna završna provera mora pasti ako očekivani posao ili skup testova izostane, bude preskočen ili padne. Pokazati to i za preskočen posao.
- **Uslov spajanja.** Na ažurnom PR-u prema `dev` obavezan je prolaz posla `zavrsna-provera` i dodatnih provera koje zahteva konkretan tiket. Aktivni način sprovođenja i dokazi su u [CI uputstvu](automatske-provere.md#uslov-spajanja) i na [T03 (#17)](https://github.com/DSRM-Sekcija-RAF/platforma/issues/17).
- **Dokaz sa dva PR-a.** Koristiti privremenu ciljnu granu sa istim pravilima kao `dev`. Napraviti dva PR-a koja samostalno prolaze, a zajedno ruše postojeći test. Spojiti prvi, sačuvati dokaz da je spajanje drugog blokirano dok još ima stari zeleni rezultat, uskladiti ga i pokazati da pad testa blokira spajanje. Ispraviti uzrok i priložiti linkove do neuspešnog i uspešnog izvršavanja. Za probu omogućiti workflow i na privremenoj ciljnoj grani.

**T04 · Dokazati trajnost događaja kroz grešku i restart**  
**Prethodnici** — T01. **Izvor** — §5.2–5.8, §6.8, §10.1.  
**Proveri posle spajanja** — T07, T08.  
Isporučiti Flyway tabelu registra u šemi platform i konfiguraciju propisanu za izabranu verziju. Integracioni test sa probnim slušaocem pokaže rollback bez objave, commit sa objavom, pad slušaoca, nezavršenu objavu do restarta i uspešnu ponovnu obradu posle koje zapis nestaje. Dvostruka isporuka ostavlja jedan poslovni efekat. Ovaj primer koriste kasniji tiketi za provere svojih stvarnih slušalaca.

**T05a · Proveriti direktan prenos na izabranoj verziji RustFS-a**  
**Prethodnici** — nema. **Izvor** — §3.4, §7.4, odluka 56.  
**Proveri posle spajanja** — T05.  
Iskoristiti postojeći s3-prokol-primer za postavku i poznati način potpisivanja. U platformi ostaviti ponovljivu proveru samo skladišta i tačnu verziju RustFS-a. Sa stvarnim bajtovima pokazati propisan PUT, odbijanje pogrešne veličine i GET sa imenom i tipom, pa kopiranje staging → verify i očuvanje snimka posle prepisa staging-a. Započeti proveru isteka privremenih prefiksa. Svaku sposobnost označiti prema stvarnom izlazu. Ako mogućnost nedostaje, priložiti reprodukciju i opcije. Integracija preuzima ove dokaze u T05.

**T05 · Proveriti ugovor BlobStore nad RustFS-om**  
**Prethodnici** — T01, T05a. **Izvor** — §3.4, §7.4, §10.1, odluke 11 i 56.  
**Proveri posle spajanja** — T18, T20a, T26a.  
T05 je spreman kada je za prepreke utvrđene u T05a potvrđeno izvodljivo rešenje. Dok se potrebna promena razmatra, B2 može preuzeti drugu spremnu karticu ili sa kolegom podeliti imenovane testne scenarije. Praćenje vremena uklanjanja objekata U6 može se nastaviti tokom T05. Isporučiti interfejs i adaptere InMemoryBlobStore i S3BlobStore. Iste ugovorne testove U1–U5 i U9 izvršiti nad obe implementacije, RustFS u kontejneru. Pokriti pogrešnu veličinu, istek potpisa, čitanje posle upisa, kopiju i tipizirane greške. Za U6–U8 evidentirati podešavanje i stvarnu proveru isteka privremenih objekata, CORS-a i zaglavlja blob domena za izabranu verziju. Proveru isteka pokrenuti rano jer zahteva protok vremena. S3 demo je polazište. AWS SDK je ograničen na adapter.

## Identitet, članstvo i prava

**T06a · Napraviti migracije za naloge, sesije i profile**  
**Prethodnici** — nema. **Izvor** — §6.2–6.4, §6.11.  
**Proveri posle spajanja** — T06.  
Isporučiti migracije auth/users i mali SQL regresioni test. U praznim šemama dva email-a koja se razlikuju samo veličinom slova ne mogu postati dva naloga. Više uređaja jednog korisnika ima odvojene sesije, duplirani heš refresh tokena se odbija. Profil i nalog imaju isti identifikator bez FK između šema. T06 pokreće iste migracije kroz Flyway i proverava celu registraciju.

**T06 · Registrovati nalog i prijaviti uređaj**  
**Prethodnici** — T01, T06a. **Izvor** — §6.3–6.4, §7.1, §8.2, §9.  
**Proveri posle spajanja** — T07, T08, T11c.

Registracija upisuje nalog i profil u istoj transakciji pozivom Auth → Users. Neuspeh profila poništava nalog. Prijava proverava Argon2id, status naloga i ograničenje brzine. Proveriti duplikat adrese, neuspelu prijavu, blokiran nalog sa ispravnom lozinkom (403 account_disabled), prag 429 i svojstva izdatog JWT-a i refresh kolačića. Posle uspešne provere lozinke proveriti trenutno stanje pod bravom reda naloga u transakciji upisa sesije (§7.1). Isporučiti verify_access, check_session i lock_session_for_write iz §8.1 sa PostgreSQL testom nad aktivnom i već opozvanom sesijom. Tako Guild može početi uz T07. Uspostaviti zajednički format REST greške i proveriti ga na stvarnoj ruti. Prema odluci 61 proveriti i registraciju bez sesije (201), prijavu sa trajnim kolačićem (200), granice dužina i NFC, razlikovanje 400/401, pragove za adresu i IP sa vremenom čekanja i odbijanje neispravnog tokena pre pristupa bazi.

**T07 · Obnavljati i opozivati sesije, uređivati sopstveni profil**  
**Prethodnici** — T04, T06. **Izvor** — §7.1, §8.1–8.2, §9.6, odluke 27–29, 42, 44, 58.  
**Proveri posle spajanja** — T11b.  
**Počni od primera.** Izmeni ime i pročitaj ga ponovo. Odjavi jedan uređaj i pokaži da drugi i dalje radi. Pokušaj opoziva tuđeg uređaja mora biti odbijen.

**Posebne provere i postojeći dokazi.** Iskoristi T06 za prijavu. Odvojeno dokaži rotaciju, blokadu svih sesija i propisane redoslede istovremenih zahteva.

**Ugovor i kriterijumi.** Isporučiti refresh, logout, listu i opoziv sopstvenih uređaja, GET/PATCH sopstvenog profila, a postojeće provere sesije iz T06 povezati sa stvarnim opozivom na dva uređaja. Dve istovremene obnove istim tokenom daju jedan uspeh. Posle opoziva jedne sesije njen REST i refresh dobijaju 401, druga radi. Blokada naloga opoziva sve njegove sesije. Proveriti i zabranu opoziva tuđeg uređaja. U dve aktivne sesije blokirati nalog, zatim za svaku staru sesiju pokušati obnovu. Oba zahteva daju 401 token_revoked. Nova prijava sa ispravnim kredencijalima daje 403 account_disabled (T06). Pogrešni kredencijali daju 401 invalid_credentials i za blokiran nalog. Proveriti i oba redosleda konkurentne prijave i blokade naloga prema §7.1 i odluci 58. Pri rotaciji proveriti novi sedmodnevni rok sesije i kolačića, a pri izmeni profila iste granice za `display_name` kao pri registraciji (odluka 61).

**T08a · Implementirati pravila tri uloge kao čistu funkciju**  
**Prethodnici** — nema. **Izvor** — §7.2, odluke 23–25.  
**Proveri posle spajanja** — T08.  
U paketu Guild isporučiti zajedničku implementaciju provere dozvola i tabelarne testove za tri uloge, aktivno i prestalo članstvo, ciljnu ulogu i radnje rezervisane za Vlasnika. Administrator može ukloniti Člana, a pokušaj uklanjanja drugog Administratora se odbija. Test pokrenuti bez servera. T08 povezuje istu funkciju sa stvarnim ulogama i transakcijama.

**T08 · Napraviti zajednicu sa kanalom „opšte” i proverom dozvola**  
**Prethodnici** — T04, T06, T08a. **Izvor** — §6.5, §7.2, §8.1–8.2, odluke 23–26, 40, 44.  
**Proveri posle spajanja** — T09, T10, T11d, T17.

Kreiranje atomarno pravi zajednicu, tri uloge, članstvo Vlasnika, početni kanal i propisane događaje. Lista prikazuje samo zajednice korisnika. Implementirati jedinstvenu tabelu dozvola, resolve za čitanja i resolve_for_write u transakciji za upise. Testirati istog korisnika sa različitim ulogama u dve zajednice i gubitak dozvole neposredno pre upisa.

**T09 · Upravljati pozivima, članstvom, ulogama i vidljivošću profila**  
**Prethodnici** — T08. **Izvor** — §7.1–7.2, §8.1–8.2, odluke 22b, 25, 50, 53.  
**Proveri posle spajanja** — T10b, T11, T12, T18.  
Obuhvatiti izdavanje i opoziv poziva, join, dodelu uloge, napuštanje i uklanjanje člana. Ponovljeni join aktivnog Administratora daje 200, čuva ulogu i ne emituje događaj. Povratak iz left sa važećim pozivom daje 201 i ulogu Član. Vlasnik ne može napustiti zajednicu, Administrator ne može ukloniti drugog Administratora. Dva napuštanja daju jedan member.left. API prikazuje tuđi profil samo uz zajedničko aktivno članstvo.

**T10b · Proveriti konkurentno uklanjanje člana i brisanje zajednice**  
**Prethodnici** — T09, T10. **Izvor** — §7.2, §10.1, odluka 53.  
**Proveri posle spajanja** — T27.  
**Počni od primera.** Dva zahteva već rade. Ako se prvo obriše zajednica, uklanjanje člana dobija 404. Ako se prvo ukloni član, brisanje zajednice se ipak završava.

**Posebne provere i postojeći dokazi.** Ova dva redosleda su sam zadatak. Kontroliši ih na PostgreSQL-u, proveri krajnje stanje, događaje i završetak bez međusobnog čekanja. Ne dodaj druge parove operacija.

**Ugovor i kriterijumi.** Na stvarnom servisu i PostgreSQL-u zaustaviti dve transakcije i proveriti oba redosleda. Ako brisanje zajednice prvo potvrdi transakciju, zahtev za uklanjanje člana dobija 404. Ako se uklanjanje prvo potvrdi, brisanje se završi i u bazi ostane propisano konačno stanje. Proveriti broj događaja i odsustvo greške međusobnog čekanja. U istom tiketu ispraviti potvrđeni propust.

**T10 · Upravljati kanalima i trajno obrisati zajednicu**  
**Prethodnici** — T08. **Izvor** — §5.7, §6.5, §7.2, §8.2, odluke 45, 53.  
**Proveri posle spajanja** — T10b, T11, T11d, T12, T20.

Lista, kreiranje, preimenovanje, promena pozicije i brisanje kanala poštuju uloge. Vlasnik može trajno da obriše zajednicu uz potvrdu. Događaji se objavljuju u istoj transakciji. Isporučiti get_channel i lock_channel_for_write. U T10 proveriti brisanje i izolaciju same operacije. Zajedničku trku sa uklanjanjem člana iz T09 proverava T10b. Dokaz da potrošači do kraja čiste svoje podatke daju T12, T20 i T27.

**T11a · Obnoviti sesiju u klijentu i ponoviti zahtev**  
**Prethodnici** — T02. **Izvor** — §7.1, §8.2, §9.5.  
**Proveri posle spajanja** — T11b, T11c.

Implementirati klijentski sloj autentifikacije. Test sa kontrolisanim HTTP odgovorima pokreće dva zahteva sa isteklim tokenom. Oba nastavljaju posle jedne obnove. Posle token_revoked klijent čisti stanje i vraća ekran za prijavu. Pri prijavi sa account_disabled prikazati blokadu. Pri invalid_credentials prikazati generičku grešku i ne slati refresh. Ni odgovor `401 token_invalid` na zaštićen zahtev ne pokreće obnovu (odluka 61). Na zaštićenoj ruti 403 forbidden zadržava važeću sesiju i prikazuje „Nemate pristup”. Testni transport ostaje u testovima. T11c povezuje prijavu, T11b proverava sesije sa pravim serverom, a T11 koristi taj tok.

**T11c · Ekrani za registraciju i prijavu**

**Prethodnici** — T06, T11a. **Izvor** — §7.1, §8.2, §9.5, odluka 61.

**Proveri posle spajanja** — T11b.

[Tiket #115](https://github.com/DSRM-Sekcija-RAF/platforma/issues/115) · U pregledaču poveži obrasce sa stvarnim rutama T06 i klijentom T11a. Registracija (201 bez tela) vodi do prijave. Uspešna prijava ima vidljivu potvrdu, a pogrešna lozinka omogućava novi pokušaj. Sačuvaj temu i jezik. T11c povezuje prikaz u `App.tsx` i po potrebi podešava lokalni HTTP pristup. Ne čeka T07. Profil, uređaji i obnova sa serverom su u T11b.

**T11b · Uvezati ekrane naloga i uređaja sa stvarnim serverom**  
**Prethodnici** — T07, T11a, T11c. **Izvor** — §7.1, §8.2, §9.5.

**Proveri posle spajanja** — T11.  
**Počni od primera.** Posle registracije vidiš prijavu. Na dva prijavljena uređaja izmeni profil, pa opozovi jedan uređaj. Drugi ostaje prijavljen.

**Posebne provere i postojeći dokazi.** Pokaži tok sa stvarnim serverom. Ponovo koristi provere obnove iz T11a i sesija iz T07.

**Ugovor i kriterijumi.** Preuzmi gotove ekrane za registraciju i prijavu iz T11c (#115). Ovde ih poveži sa profilom, uređajima i upravljanjem sesijama iz T07. Proveri povezani tok bez ponovne izrade obrazaca i njihovih testova. U pregledaču registrovati korisnika, prijaviti dva uređaja, izmeniti sopstveni profil i opozvati jednu sesiju. Sačuvati dokaz da drugi uređaj i dalje radi. Proveriti da registracija (201, prazno telo) vodi do zasebne prijave. T11 koristi ove ekrane i preuzima korisnika od prijave do zajednice i poziva.

**T11d · Prikaz i navigacija kroz zajednice i kanale**

**Prethodnici** — T08, T10, T16c. **Izvor** — §3.1, §7.2, §8.2, odluka 63.

**Proveri posle spajanja** — T11.

[Tiket #116](https://github.com/DSRM-Sekcija-RAF/platforma/issues/116) · U `frontend/src/navigation/` napravi zaseban bočni meni. Izaberi zajednicu i kanal, prikaži `RazgovorKanala` iz T16c i promeni zajednicu bez zadržavanja prethodnog razgovora. Jasno prikaži prazne liste. Komponenta prima podatke prema T08 i T10, uz probne podatke samo u testovima. Može se razvijati paralelno sa T11c bez izmene `App.tsx`. Povezivanje sa živim listama pripada T11, a poruke sa servera T16.

**T11 · Proći kroz prijavu i upravljanje zajednicama u pregledaču**  
**Prethodnici** — T11b, T09, T10, T11d. **Izvor** — §7.1–7.2, §8.2, §9.5–9.6, slučajevi upotrebe.

**Proveri posle spajanja** — T15, T16, T24.  
**Počni od primera.** U jednom prozoru napravi zajednicu i poziv. U drugom uđi pomoću poziva. Pokaži šta se promeni kad član izađe ili Vlasnik potvrdi brisanje.

**Posebne provere i postojeći dokazi.** Proveri rad sa zajednicama i kanalima kroz pregledač. Za prijavu i opoziv iskoristi T11b, a za obnovu T11a. Upravljanje članovima sa liste pripada T15.

**Ugovor i kriterijumi.** Poveži ekrane iz T11b (#30) i navigaciju iz T11d (#116) sa stvarnim podacima prijavljenog korisnika. Iskoristi gotove komponente. Ovde se proverava celina, uključujući promenu zajednice i izbor kanala. Razgovor uživo pripada T16 (#42). Korisnik registruje nalog, prijavljuje se, uređuje profil, pregleda i opoziva uređaj. Access token ostaje u memoriji, obnova je serijska. U dva odvojena profila pregledača pokazati kreiranje zajednice, upravljanje pozivom, ulazak drugog člana, promenu zajednice i upravljanje kanalima. Prikazati i napuštanje zajednice i brisanje uz potvrdu Vlasnika. Biranje drugog člana sa stvarne liste, promenu njegove uloge i uklanjanje realizuje T15.

## Komunikacija

**T12a · Sačuvati redosled poruka i sprečiti dupli upis u bazi**  
**Prethodnici** — nema. **Izvor** — §6.6, §7.3, §10.1.  
**Proveri posle spajanja** — T12, T13a.  
Isporučiti migracije za channel_state i message, ograničenja za (channel_id, seq) i (author_id, client_id) i izvršive PostgreSQL provere. U dve transakcije nad pripremljenim kanalom jedna čeka bravu druge. Posle rollback-a sledeća uspešna poruka dobija prvi slobodan broj. Dupli client_id ne zauzima seq. T12 koristi migracije i ponavlja proveru sa 50 slanja kroz stvarnu aplikaciju, autorizaciju i događaje.

**T12 · Poslati tekstualnu poruku jednom i učitati istoriju**  
**Prethodnici** — T10, T09, T12a. **Izvor** — §5.9, §6.6, §7.3, §8.2, §10.1.  
**Proveri posle spajanja** — T13.  
**Počni od primera.** Pošalji poruku i pronađi je u istoriji. Ponovi isti zahtev i pokaži da je poruka samo jedna. Pokaži šta se desi sa predugačkim tekstom.

**Posebne provere i postojeći dokazi.** Iskoristi T12a za osnovu u bazi. Na servisu posebno proveri redosled 50 slanja, sukob sa brisanjem ili opozivom i rad slušalaca.

**Ugovor i kriterijumi.** Tekstualno slanje preko REST-a i listanje istorije sa kursorima. Ponovljeni client_id vraća istu poruku i broj. Pedeset konkurentnih slanja daje seq od 1 do 50 bez rupa. Testirati ograničenje brzine i dužine teksta, nedostajući channel_state i trku slanja sa brisanjem kanala ili opozivom prava u oba redosleda. Slušaoci channel.created/deleted i guild.deleted čiste podatke. Zakasneli created ne vraća obrisani kanal. Prilozi se dodaju u T23.

**T13a · Očuvati reviziju poruke i monotono stanje pročitanosti**  
**Prethodnici** — T01, T12a. **Izvor** — §6.6, §6.13, §7.3.  
**Proveri posle spajanja** — T13.  
U Message sloju baze isporučiti pristup podacima za izmenu i brisanje i read_state sa odgovarajućom migracijom. Na stvarnom PostgreSQL-u dve promene serijalizuju reviziju. Zakasneli zahtev za pročitanost ne pomera oznaku unazad, zahtev iznad last_seq ostavlja prethodno stanje. T13 koristi ove operacije iza stvarnih prava, REST-a i događaja.

**T13 · Menjati i brisati poruke i pratiti nepročitano**  
**Prethodnici** — T12, T13a. **Izvor** — §5.9, §6.6, §7.3, §8.2, §10.1, odluke 15–18, 46.  
**Proveri posle spajanja** — T14, T23.  
**Počni od primera.** Izmeni poruku, obriši je i pokušaj ponovnu izmenu. Pokaži da starija oznaka pročitanog ne vraća već pročitane poruke među nepročitane.

**Posebne provere i postojeći dokazi.** Iskoristi T13a za pravila revizije i čitanja. Posebno proveri ovlašćenja, prazan kanal bez stanja i propisane istovremene operacije na servisu.

**Ugovor i kriterijumi.** Izmena i brisanje poštuju autorstvo, moderaciju i trenutno članstvo. Brisanje prazni tekst i zadržava seq. Konkurentne izmene povećavaju revision, izmena posle brisanja dobija 409. Oznaka pročitanog samo napreduje, a unread vraća oznaku po kanalu. Za prazan kanal bez channel_state potvrditi uspeh za read(0) i 422 za ostale vrednosti. Ponoviti trku sa brisanjem kanala za izmenu, brisanje i read.

**T14a · Testirati životni ciklus veze i ograničen bafer**  
**Prethodnici** — T01. **Izvor** — §7.5, §8.3, §9.4.  
**Proveri posle spajanja** — T14.  
U paketu Real-time implementirati stanje veze, rok za prvi auth okvir, ping/pong sa kontrolisanim satom i ponašanje ograničenog bafera. Testirati izostanak auth okvira i pong-a i zatvaranje spore veze sa 4007 dok druge veze nastavljaju rad. Ovaj deo se poziva iz transporta u T14. Proveru važećih prava neposredno pre dostave obavlja T14 nad stvarnim modulima.

**T14 · Otvoriti WS vezu i bezbedno dostavljati događaje poruka**  
**Prethodnici** — T13, T14a. **Izvor** — §5.7, §7.5, §8.3, §9.4, §10.1.  
**Proveri posle spajanja** — T15, T16, T24, T26.  
**Počni od primera.** Prijavi uređaj i primi poruku otvorenog kanala. Opozovi tu sesiju i pokaži da joj sledeća poruka ne stiže.

**Posebne provere i postojeći dokazi.** Iskoristi T14a za vezu i bafer. Na stvarnoj vezi proveri prava primalaca, već pripremljenu dostavu posle opoziva i ugovorene prekide.

**Ugovor i kriterijumi.** Isporučiti auth/ready, obnovu autentifikacije, pretplatu/odjavu, ping/pong, resync i ograničen bafer konekcije. Otkucaj i svaka zaštićena dostava proveravaju trenutno pravo. Testirati opoziv sa okvirom već u baferu, kvar slušaoca opoziva, nedostupnu bazu i sporog klijenta prema kodovima iz §9.4. Kanal obrisan pre slanja ne dobija zakasneli created. Deleted prima i aktivni član koji kanal nije otvorio. Proveriti primaoce događaja o sesiji, članstvu, zajednici, kanalima, porukama i pročitanosti iz §5.7. Opoziv sesije uskraćuje samo taj uređaj (REST 401), a uklanjanje člana uskraćuje zajednicu na svim njegovim uređajima (REST 403). File događaje proverava T24.

**T15a · Prikazati članove, uloge i dostupne radnje**  
**Prethodnici** — T02. **Izvor** — §7.2, §7.5, §8.2 i slučajevi upotrebe.  
**Proveri posle spajanja** — T15.  
Napraviti ekran članova sa listom, prisustvom i komandama po ulozi, uz kontrolisane odgovore u testovima komponente. Vlasnik vidi dodelu i oduzimanje uloge, Administrator može ukloniti običnog člana, korisnik bez pristupa vidi odgovarajući ishod. T15 dokazuje da server stvarno proverava prava i da prikaz reaguje na promene prisustva.

**T15 · Prikazati članove, profile i prisustvo na uređajima**  
**Prethodnici** — T11, T14, T15a. **Izvor** — §7.5, §8.1–8.3, §10.1, odluke 22b–22c, 30, 52.  
**Proveri posle spajanja** — T27.  
**Počni od primera.** Otvori dve veze istog člana. Zatvori jednu i pokaži da je i dalje na mreži. Sa liste promeni ulogu i pokaži koju radnju Administrator ne sme da izvrši.

**Posebne provere i postojeći dokazi.** Poveži prikaz iz T15a sa stvarnim API-jem. Posebno proveri pristup podacima pre čitanja i kome stižu promene prisustva.

**Ugovor i kriterijumi.** Povezati ekran članova i upravljačke kontrole sa stvarnim API-jem. API proverava read pre čitanja članova i prisustva. Nečlan i bivši član dobijaju 403 bez tih čitanja. Prazan skup prisutnih daje svima online=false. Prva i poslednja veza korisnika menjaju prisustvo samo za ovlašćene primaoce. Zatvaranje jedne od dve veze zadržava korisnika na mreži. U pregledaču Vlasnik sa liste bira člana, dodeljuje i oduzima Administratora i uklanja člana. Administrator ne može da ukloni Vlasnika ili drugog Administratora.

**T16a · Primeniti REST snimak i WS izmene na stanje razgovora**  
**Prethodnici** — nema. **Izvor** — §5.9, §7.3, §9.5, odluka 46.  
**Proveri posle spajanja** — T16b, T16c.

Isporučiti funkciju koju će koristiti stvarni frontend i testove sa ulazima po ugovoru. Primeniti dve izmene obrnutim redom, ponoviti isti okvir, zatim isporučiti stari REST snimak posle brisanja. Poruka ostaje obrisana, najveća revizija je sačuvana, a duplikat ne dodaje red. T16 koristi ovaj kod i dokazuje isti ishod kroz pregledač i stvarni WS.

**T16b · Nadoknaditi rupu u istoriji razgovora na klijentu**  
**Prethodnici** — T02, T16a. **Izvor** — §7.3, §8.3, §9.5.  
**Proveri posle spajanja** — T16.  
Implementirati klijentsku logiku koja na rupu u seq, resync ili ponovno povezivanje traži nove poruke i poslednju stranu. Test sa kontrolisanim transportom vraća stranice i duplikat u promenjenom redosledu. Ispitati više pretplata i proveriti tačan skup zahteva i konačno stanje. T16 ponavlja kroz stvarni REST i WS.

**T16c · Prikazati razgovor, stariju istoriju i stanje veze u klijentu**

**Prethodnici** — T02, T16a. **Izvor** — §5.9, §7.3, §8.3, §9.5–9.6.

**Proveri posle spajanja** — T11d.

[Tiket #99](https://github.com/DSRM-Sekcija-RAF/platforma/issues/99) · Komponenta `RazgovorKanala` iz već spojenih #105 i #107 prikazuje razgovor, stariju istoriju i stanje veze čak i u praznom kanalu. T11d koristi gotovu komponentu. U T16 se isti prikaz povezuje sa stvarnim porukama, uz postojeće provere T16a i T16b.

**T16 · Razgovarati u pregledaču i nastaviti posle prekida veze**  
**Prethodnici** — T11, T14, T16b. **Izvor** — §5.9, §7.3, §8.3, §9.5–9.6.  
**Proveri posle spajanja** — T25.  
**Počni od primera.** Pošalji poruku i pročitaj je na drugom uređaju. Prekini vezu, propusti poruku i po povratku je vidi tačno jednom. Proveri da nacrt ostaje ako kanal nestane tokom slanja.

**Posebne provere i postojeći dokazi.** Iskoristi T16a, T16b i T16c za revizije, nadoknadu i prikaz. Na stvarnom REST-u i WS-u pokaži da promene i brisanja ostaju ispravni posle prekida.

**Ugovor i kriterijumi.** Povezati slanje, istoriju, izmenu, brisanje, moderaciju i nepročitano. U dve sesije proveriti promenu read stanja. Prekid WS-a, resync i rupa u seq pokreću nadoknadu i osvežavanje poslednje strane. Događaj koji stigne posle REST snimka sme da promeni prikaz samo uz važeću reviziju. Obrisana poruka ostaje obrisana. Ponovljeno slanje zadržava client_id, pri brisanju kanala tokom slanja korisnikov nacrt ostaje dostupan.

## Materijali i njihova veza sa razgovorom

**T17a · Zaštititi pripadnost foldera zajednici**  
**Prethodnici** — nema. **Izvor** — §6.7, §6.13.  
**Proveri posle spajanja** — T17, T18a, T19a.  
Isporučiti migraciju file.folder i test nad PostgreSQL-om. Ista imena korenih foldera mogu postojati u dve različite zajednice, duplikat u istoj se odbija. Podfolder iz jedne zajednice ne može imati roditelja iz druge. Pokazati i validno ugnježđivanje. T17 dodaje korisničke operacije, proveru ciklusa i autorizaciju.

**T17 · Organizovati foldere i podfoldere zajednice**  
**Prethodnici** — T08, T17a. **Izvor** — §6.7, §6.13, §7.4, §8.2.  
**Proveri posle spajanja** — T18.  
**Počni od primera.** Napravi podfolder i premesti ga. Pokušaj da roditelja premestiš u njegov podfolder. Pri brisanju nepraznog foldera očekuj 409.

**Posebne provere i postojeći dokazi.** Iskoristi T17a za ograničenja baze. Na servisu proveri prava, granicu zajednice i objavu promene foldera.

**Ugovor i kriterijumi.** Prikaz korena i sadržaja foldera, kreiranje, preimenovanje, premeštanje i brisanje praznog foldera. Testirati podfolder, nedozvoljen ciklus, roditelja u drugoj zajednici, prava autora/upravljača i 409 za neprazan folder. Emitovati folder.changed. Vezu sa gotovim resursom dodaje T22.

**T18a · Uslovno promeniti stanje jednog otpremanja u bazi**  
**Prethodnici** — T01, T17a. **Izvor** — §6.7, §7.4, odluke 47, 51.  
**Proveri posle spajanja** — T18.  
**Počni od primera.** Za isti red deset zahteva pokušava da pokrene proveru fajla. Samo jedan uspeva. Za istekli zahtev pokaži sačuvan razlog i tip fajla.

**Posebne provere i postojeći dokazi.** Istovremeni upisi na stvarnom PostgreSQL-u su cilj ovog tiketa. Jedan kontrolisan ogled pokriva deset pokušaja. Događaj, potpis i identitet pripadaju T18.

**Ugovor i kriterijumi.** Napraviti migraciju file.upload i pristup podacima za početak, evidentiranje isteka i prelaz pending → verifying. U testu nad PostgreSQL-om deset uslovnih upisa na isti red daje samo jedan uspešan prelaz, a istekli zahtev čuva razlog i MIME tip. Objava događaja u istoj transakciji, potpis i provera otpremaoca ostvaruju se i dokazuju u T18.

**T18 · Započeti otpremanje, obnoviti URL i prihvatiti complete**  
**Prethodnici** — T05, T09, T17, T18a. **Izvor** — §6.7, §7.4 koraci 1–6, §8.2, odluke 40–43, 47, 51.  
**Proveri posle spajanja** — T19.  
**Počni od primera.** Pokreni otpremanje i obnovi adresu dok je stanje pending. Pošalji complete na vreme, pa na zasebnom isteklom primeru pokaži odgovor 410.

**Posebne provere i postojeći dokazi.** Iskoristi T18a za promenu stanja. Posebno proveri prava i obnovu posle restarta. Za deset zahteva dokaži jednu trajnu objavu kontrolisanim slušaocem.

**Ugovor i kriterijumi.** Isporučiti četiri upload rute sa propisanim pravima i statusima. Početak trajno čuva MIME tip, očekivanu veličinu i heš, proverava folder i maksimum. Posle restarta obnovljeni PUT koristi originalni tip i veličinu. Deset konkurentnih complete zahteva na isti upload daje samo jedan trajni upload.completed sa podacima iz §5.7. Pomoću kontrolisanog testnog slušaoca prebrojati potvrđene objave pre završetka obrade (postupak u vodiču). Po isteku pending otpremanja GET prikazuje expired/deadline_exceeded bez upisa. Zakasneli complete trajno upisuje istek i vraća 410 bez događaja. Proveriti obnovu samo u pending i uskraćivanje bivšem članu. Ishod sa pravim slušaocem proverava T19.

**T19a · Povezati resurs, verziju i blob u šemi File**  
**Prethodnici** — T17a. **Izvor** — §6.7, §6.13.  
**Proveri posle spajanja** — T19, T20a.  
Isporučiti migracije za blob, resource i resource_version i ograničenja veza. Nad PostgreSQL-om prođe upis resursa i njegove prve verzije u istoj transakciji, a commit sa tekućom verzijom drugog resursa pada. Dva resursa mogu referencirati isti blob. Odvojeno pokriti folder_item i zaštitu od veze između zajednica. T19 koristi taj model pri finalizaciji, T22 proverava korisničku radnju i konkurentno brisanje.

**T19 · Verifikovati nepromenljiv snimak i finalizovati materijal**  
**Prethodnici** — T18, T19a. **Izvor** — §6.7, §7.4, §10.1, odluke 41, 47–48, 51, 55.  
**Proveri posle spajanja** — T20, T21.  
**Počni od primera.** Ispravan fajl daje jedan materijal. Ponovna obrada istog zahteva ne pravi kopiju materijala. Pogrešan sadržaj ima jasan razlog odbijanja.

**Posebne provere i postojeći dokazi.** Iskoristi T18 i T19a. Odvojeno dokaži nepromenljivost snimka, deljenje sadržaja, ponovne provere prava, ugovorene razloge odbijanja i oporavak.

**Ugovor i kriterijumi.** Slušalac pravi ili koristi postojeći verify snimak, proverava veličinu i SHA-256, kopira u files pre transakcije. Pod propisanim bravama ponovo proverava sesiju iz complete, prava, folder i objekat kratkim stat pozivom. Upisuje blob, resurs, verziju 1 sa originalnim MIME tipom, opcionu stavku foldera i ishod. Deset complete zahteva i ponovna isporuka daju jedan resurs. Dva stvarna otpremanja istog sadržaja daju dva resursa sa zajedničkim blobom. Prepis staging-a ne menja proverene bajtove. Testirati razloge size_mismatch, hash_mismatch, content_missing, access_revoked i target_folder_missing tokom verifikacije i finalizacije, privremeni kvar i restart posle complete. Istek pre complete pokriva T18.

**T20a · Očistiti samo blob bez referenci pod bravom**  
**Prethodnici** — T05, T19a. **Izvor** — §7.4, §10.1, odluke 49, 57.  
**Proveri posle spajanja** — T20, T21.  
U File modulu izdvojiti zajedničku transakcionu operaciju čišćenja jednog heša. Uz stvarni PostgreSQL i adapter iz T05 dokazati da deljeni blob ostaje, da se bez referenci prvo briše objekat pa red i da pri kvaru skladišta rollback ostavlja red za ponovni pokušaj. Ako nema reda bloba posle kopije pre neuspešne finalizacije, pratiti upsert i proveru iz odluke 57. T20 i T21 pozivaju istu operaciju iz svojih stvarnih slušalaca.

**T20 · Dovršiti oporavak i čišćenje odbijene finalizacije**  
**Prethodnici** — T19, T10, T20a. **Izvor** — §5.7, §7.4, §10.1, odluke 49, 55, 57.  
**Proveri posle spajanja** — T27.  
**Počni od primera.** Posle prekida nastavi obradu. Posle odbijanja ukloni samo kopiju koju niko ne koristi. Pokaži da sadržaj drugog materijala ostaje čitljiv.

**Posebne provere i postojeći dokazi.** Iskoristi T20a. U tabeli oporavka iz §7.4 poveži svaku propisanu tačku prekida sa dokazom i dopuni samo praznine.

**Ugovor i kriterijumi.** Testovima prekida pokriti svaku tačku iz tabele oporavka u §7.4. Zadržana kopija dopušta opoziv, nestali objekat posle kopije izaziva novu kopiju, istekao stat ostavlja verifying. Posle potvrđenog odbijanja isti trajni događaj čisti nereferenciranu kopiju u zasebnoj transakciji pod bravom bloba, čak i ako je nestao upload red. Ponovljena isporuka čuva sadržaj drugog resursa. Testirati kvar čišćenja posle commit-a ishoda i guild.deleted sa čišćenjem u dva koraka. Proveriti i istek privremenog sadržaja pre kasnog restarta.

**T21 · Preuzeti i trajno obrisati resurs**  
**Prethodnici** — T19, T20a. **Izvor** — §6.13, §7.4, §8.2, §10.1, odluke 43, 49, 54.  
**Proveri posle spajanja** — T22, T23, T24.  
**Počni od primera.** Preuzmi fajl sa originalnim imenom i tipom. Posle opoziva ne dobijaš novu adresu. Brisanje jednog materijala čuva drugi sa istim sadržajem.

**Posebne provere i postojeći dokazi.** Iskoristi T05 za potpisane adrese i T20a za čišćenje. Posebno potvrdi rokove, prava pri brisanju, poslednju referencu i kvar skladišta.

**Ugovor i kriterijumi.** Metapodaci i 302 za preuzimanje proveravaju članstvo u pravoj zajednici. Potpisani GET nosi originalno ime i tip. Proveriti istek novih zahteva posle 300 s za GET i 15 min za staging PUT i odbijanje izdavanja novog URL-a posle opoziva. Brisanje proverava pravo i autorstvo u transakciji. Testirati opoziv koji prvi bude potvrđen, deljeni blob, poslednju referencu i kvar skladišta pre završetka čišćenja.

**T22 · Dodavati postojeći materijal u foldere i uklanjati vezu**  
**Prethodnici** — T21. **Izvor** — §6.7, §6.13, §7.4, §8.2.  
**Proveri posle spajanja** — T25.  
**Počni od primera.** Dodaj isti materijal u dva foldera. Ukloni ga iz jednog i preuzmi iz drugog. Pokušaj povezivanja sa drugom zajednicom mora biti odbijen.

**Posebne provere i postojeći dokazi.** Proveri ovlašćenja i istovremeno dodavanje i trajno brisanje. Veza posle završetka ne sme da vodi do obrisanog resursa.

**Ugovor i kriterijumi.** Isporučiti dve rute za folder_item i dopuniti prikaz sadržaja foldera. Isti resurs može biti u više foldera iste zajednice. Uklanjanje veze čuva resurs i ostale veze. Testirati ovlašćenja dodavaoca i upravljača, pokušaj mešanja zajednica i konkurentno dodavanje tokom trajnog brisanja. Posle potvrđenih transakcija nema stavke koja pokazuje na nepostojeći resurs.

**T23 · Priložiti materijal poruci**  
**Prethodnici** — T13, T21. **Izvor** — §6.6, §7.3–7.4, §8.1, odluke 20–21, 40.  
**Proveri posle spajanja** — T25.  
**Počni od primera.** Pošalji samo prilog. Pokaži kako istorija izgleda posle brisanja materijala, a na drugom primeru da brisanje poruke čuva materijal.

**Posebne provere i postojeći dokazi.** Iskoristi T12 za ponavljanje poruke i T21 za preuzimanje. Na granici modula proveri da nedostupan prilog ne zauzme broj i da se prilozi ne dupliraju.

**Ugovor i kriterijumi.** Message poziva File.authorize_attach i File.describe preko javnog API-ja. Član može da pošalje poruku samo sa prilogom i da priloži tuđi vidljiv materijal iste zajednice. Tuđi nedostupan resurs se odbija pre dodele seq. Ponovljena poruka čuva jedan skup priloga. Posle trajnog brisanja resursa istorija označava obrisan prilog, a preuzimanje daje 404. Posle brisanja poruke istorija više ne vraća njen tekst i prilog, a isti materijal i dalje može da se preuzme.

**T24a · Prikazati prenos, verifikaciju i ishod otpremanja**  
**Prethodnici** — T02. **Izvor** — §7.4, §9.5 i skice otpremanja.  
**Proveri posle spajanja** — T24.  
Isporučiti frontend komponentu sa testovima uz kontrolisane odgovore iz ugovora. Posle 100% prenosa i odgovora 202 prikazuje se obrada. Status completed prikazuje dostupni materijal; 413 omogućava izbor drugog fajla. Simulirati i izostalu WS potvrdu, proveriti da status preko HTTP-a dovodi komponentu do konačnog ishoda. T24 povezuje istu komponentu sa RustFS-om i stvarnim događajima.

**T24 · Dostaviti događaje materijala i prikazati otpremanje**  
**Prethodnici** — T11, T14, T21, T24a. **Izvor** — §5.7, §7.4–7.5, §9.5–9.6 i skice otpremanja.  
**Proveri posle spajanja** — T25.  
**Počni od primera.** Pošalji fajl i prati napredak do ishoda. Bez obaveštenja ishod i dalje postaje vidljiv. Posle 413 izaberi drugi fajl.

**Posebne provere i postojeći dokazi.** Iskoristi T24a za prikaz i T14 za vezu. Posebno proveri stvarne primaoce i sadržaj okvira, obnovu potpisa i ponašanje posle opoziva.

**Ugovor i kriterijumi.** Povezati File događaje sa WS dostavom i napraviti frontend tok od izbora fajla i računanja SHA-256 do direktnog PUT-a i complete. Prikazati napredak, zatim obradu, pa potvrđen ishod. Bez WS obaveštenja klijent periodično čita status. Pratiti stvarne WS okvire. upload.rejected dobija samo ovlašćeni otpremalac, upload.completed ostaje interni događaj, a resource.deleted na klijentu ne sadrži interni blob_sha256. Proveriti primaoce resource.created/deleted i folder.changed prema §5.7. Za 413 korisnik bira drugi fajl bez automatskog ponavljanja istog. Testirati i obnovu isteklog potpisa, opoziv i razlog neuspeha.

**T25a · Prikazati navigaciju kroz foldere i izbor postojećeg priloga**  
**Prethodnici** — T02. **Izvor** — §7.3–7.4, §8.2, §9.6.  
**Proveri posle spajanja** — T25.  
Isporučiti komponentu za koren i podfoldere, izbor postojećeg resursa za prilog i povratak na roditelja kada folder nestane. U testu komponente izabrani resource_id pripada prikazanom materijalu. T25 je povezuje sa stvarnim folderima i razgovorom.

**T25 · Povezati biblioteku materijala i razgovor u pregledaču**  
**Prethodnici** — T16, T22, T23, T24, T25a. **Izvor** — §7.3–7.4, §8.2, §9.6 i slučajevi upotrebe.  
**Proveri posle spajanja** — T27.  
**Počni od primera.** Jedan član otpremi dokument, drugi ga priloži i preuzme iz razgovora. Uklanjanje iz foldera čuva prilog, a trajno brisanje menja prikaz.

**Posebne provere i postojeći dokazi.** Iskoristi T25a za navigaciju i izbor. U pregledaču proveri povezani tok i dozvole uz postojeće provere materijala i priloga.

**Ugovor i kriterijumi.** Korisnik prolazi hijerarhiju foldera, upravlja folderima i vezama, preuzima i briše resurs u okviru svojih dozvola. Dodaje gotov materijal ili otprema novi za prilog. Demonstrirati prenos dokumenta jednog člana, prilaganje iz razgovora drugog člana i preuzimanje iz istorije. Uklanjanje stavke iz foldera čuva funkcionalan prilog. Trajno brisanje menja prikaz tog priloga.

## Priprema i provera pilota

**T26a · Pokrenuti proxy za aplikaciju i poseban domen za fajlove**  
**Prethodnici** — T01, T02, T05. **Izvor** — §3.2–3.5, §10.1.  
**Proveri posle spajanja** — T26.  
**Počni od primera.** Otvori klijent preko proxy-ja, proveri da API odgovara i preuzmi objekat sa odvojenog domena.

**Posebne provere i postojeći dokazi.** Posebno proveri TLS, CORS, portove i zaglavlja. Lokalni sertifikat je dovoljan. Stvarna WS veza pripada T26.

**Ugovor i kriterijumi.** Napraviti deploy konfiguraciju odvojenu od razvojnog Compose fajla. Poslužiti stvarni statički frontend, proslediti health/API saobraćaj i preuzeti objekat preko blob domena. Proveriti CORS, TLS, ograničenje izloženih portova i zaglavlja. Lokalna domena i razvojni sertifikat dovoljni su za ovaj dokaz. U T26 se ponavlja korisnički tok kroz isti proxy sa stvarnim WS-om.

**T26 · Postaviti jednu instancu iza TLS proxy-ja**  
**Prethodnici** — T03, T14, T26a. **Izvor** — §3, §7.4, §10.1, odluke 2, 34, 39.  
**Proveri posle spajanja** — T27.  
**Počni od primera.** Otvori aplikaciju preko TLS-a i uspostavi stvarnu WS vezu. Preuzmi objekat potpisanom adresom iz T05. Proveri zdravlje baze i skladišta.

**Posebne provere i postojeći dokazi.** Ponovo koristi postavku T26a. Spolja proveri portove, poreklo i zaglavlja. Preuzimanje kroz rutu resursa pripada T21 i T27.

**Ugovor i kriterijumi.** Isporučiti ponovljivo postavljanje sa trajnim volumenima, statičkim frontendom, rutama /api i /ws, posebnim blob domenom, CORS-om i zaglavljima iz U7. Za proveru preuzimanja na ovom infrastrukturnom tiketu koristiti stvarni potpisani GET adaptera iz T05; rutu resursa proveravaju T21 i T27. Proveriti iz spoljnog okruženja očekivane portove, preuzimanje sa zaglavljima i dozvoljeno poreklo u pregledaču. Provera zdravlja uključuje bazu i RustFS. Logovi i primer konfiguracije omogućavaju dijagnozu. Izbor ili plaćanje hostinga zahteva poseban dogovor.

**T27 · Proveriti spojene tokove i osnovni oporavak**  
**Prethodnici** — T10b, T15, T20, T25, T26. **Izvor** — §5.7, §9.4–9.6, §10.1, §10.3, §10.5, obim MVP-a.  
**Proveri posle spajanja** — T28.  
**Počni od primera.** Prikaži da poruke rade dok je skladište nedostupno. Posle restarta pokaži dovršenu obradu. Posle obnove proveri članstvo, istoriju i sadržaj priloga.

**Posebne provere i postojeći dokazi.** Ovo je zajednička provera sistema. Poveži matricu grešaka i §10.1 sa dokazima, dopuni samo praznine i proveri brisanje, opoziv i oporavak na stvarnoj postavci.

**Ugovor i kriterijumi.** Sa dva korisnika, dve zajednice i više sesija izvršiti funkcionalnu matricu grešaka kroz stvarni API, WS i pregledač. Povezati svaku stavku §10.1 sa postojećim izvršivim testom i dopuniti praznine. Prekid procesa i nedostupnost skladišta proveriti malim skupom podataka. Poruke ostaju dostupne kada RustFS otkaže, nezavršeni događaj se obradi pri restartu. Proveriti brisanje zajednice kroz sve module i opoziv uz neuspešan slušalac. Obnoviti bazu i objekte iz usklađene rezervne kopije u praznom okruženju. Potvrditi da su članstvo, istorija i bajtovi priloga dostupni posle obnove.

**T28 · Ponoviti prvu sesiju sekcije na kandidatu za pilot**  
**Prethodnici** — T27. **Izvor** — §0.2, §10.5, §11, skice i obim.  
**Proveri posle spajanja** — završna demonstracija i odluka o pilotu.  
**Počni od primera.** Na čistoj instalaciji prođite od poziva do poruke i dokumenta. Posle ponovnog povezivanja preuzmite isti dokument.

**Posebne provere i postojeći dokazi.** Drugi učesnik prati uputstvo na kandidatu za pilot. Iskoristite rezultate T27. Proverava se nova instalacija, bez ponavljanja studentskih izlaganja.

**Ugovor i kriterijumi.** Na čistoj instalaciji drugi učesnik prati objavljena projektna uputstva uz sintetičke naloge. Vlasnik kreira zajednicu i poziv, član ulazi, razmenjuje poruke i dokument u folderu, ponovo se povezuje i preuzima isti dokument. Zabeležiti verziju kandidata, komande, rezultate, poznata ograničenja i eventualne blokirajuće nalaze. Posle ispravke ponoviti pogođene provere. Sekcija na osnovu tih rezultata odlučuje o puštanju pilot-korisnika.

## Kada treba podeliti prevelik tiket

Proveriti da svaka kartica ima samostalno proverljiv ishod i da može da se pokaže na sesiji. Za veći tiket poput T19 student i agent mogu dogovoriti manje TDD cikluse po scenariju. Ako procena pokaže da kartica prevazilazi razuman obim za studenta, podeliti je na dva tiketa sa zasebnim ishodima i prevezati zavisnosti. Redosled je predlog za ovaj MVP. Procenu termina ima smisla vezati za iskustvo sa prvim završenim karticama.

Poznata ograničenja iz §11 ostaju deo očekivanog ponašanja, posebno ponavljanje neuspešnih događaja pri restartu i retki zakasneli delete u skladištu. Testove opterećenja, benchmarkove i funkcije iz §13 planiramo posle MVP-a.
