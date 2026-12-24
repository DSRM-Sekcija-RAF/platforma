# Način rada sekcije tokom implementacije

Tiket obično preuzima jedan student. Za nedeljiv tok mogu ga preuzeti dvoje, a po potrebi najviše troje ukupno. Svako odgovara za svoj deo implementacije i testova. Jedan nosilac koordinira dogovor o scenarijima, rad agenata, svež LLM pregled celog PR-a i spajanje u `dev`. Ljudski pregled je dobrovoljan. Mentor proverava kandidata za `main`. Predlog je da svako u jednom trenutku aktivno razvija jedan tiket. Ako je tiket blokiran, nosilac beleži razlog i može uzeti drugu spremnu karticu iz nedeljnog izbora.

## Dogovor o testovima i izlaganju

[Pravila za razumljive testove](razumljivi-testovi.md) važe za novi rad i sledeće izmene na započetim tiketima. **Već izloženi deo je završen i niko ga ne izlaže ponovo.** Za ranije napisan, još neprikazan rad student bira primer iz postojećih testova. Nema naknadnog prepisivanja ili dopune zapisa.

Pri pripremi tiketa mentor i nosilac odvajaju nekoliko primera koje student razume od posebnih obaveznih provera. Prvo koriste postojeće dokaze. Kad nedostaje zahtevna provera, dogovaraju ko će je sprovesti i kako će pokazati rezultat pre spajanja. Za novi rad student ume svojim rečima da objasni svaki svoj novi test. Na sesiji pokazuje reprezentativan primer i objašnjava koju grešku otkriva. Mentor ne traži obilazak celog skupa testova ili ponavljanje prethodnog izlaganja.

## Kada je tiket završen

**Pre prvog testa** zapiši kriterijume prihvatanja, dogovorene scenarije i granice zadatka. Uključi obavezne provere iz specifikacije koje se odnose na taj tiket. Time je obim dogovoren. Novi predlog agenta ga ne proširuje.

**Jedan nezavisan pregled** obuhvata ceo diff. Za svaku primedbu prvo odluči šta sa njom.

| Šta je uočeno | Postupak |
|---|---|
| Nije ispunjen konkretan kriterijum, izmena kvari postojeće ponašanje pokriveno dogovorom ili obavezna provera pada ili nedostaje. | Navedi tačan kriterijum ili proveru. Otkloni problem u okviru tiketa i ponovi pogođene provere. |
| Novi slučaj van dogovora ozbiljno ugrožava osnovni rad aplikacije. | Izuzetno, zaustavi spajanje i odmah obavesti mentora. Ukratko opiši konkretan sled događaja i posledicu. Mentor odlučuje o minimalnoj neophodnoj ispravci. |
| Drugi slučaj van obima, dodatna varijanta, predlog za poboljšanje ili optimizaciju. | [Zabeleži jednom](#odloženi-nalazi) i nastavi. Bez dodatnog istraživanja, testa, izmene koda ili čekanja odobrenja. |

Primeri za izuzetak su upis na tuđem nalogu, nepovratan gubitak podataka ili nemogućnost pokretanja aplikacije u podržanom okruženju. Sama oznaka „visok prioritet” koju dodeli agent nije dovoljna. Ako prazan kanal već ispunjava dogovorene kriterijume, dodatni prikaz stanja veze može se samo zabeležiti.

**Posle ispravke** recenzent proverava samo ranije utvrđene blokade i neposredne posledice izmenjenih redova. Ne pokreće novu potragu za slučajevima. Ako dogovoreni rezultat i dalje izostaje, pokaži mentoru konkretan neuspeh umesto da započinješ novi krug opšteg pregleda.

**Završi i pređi dalje** kada su kriterijumi ispunjeni, blokade rešene, dokaz zabeležen i sve obavezne provere na aktuelnom `dev` uspešne. Usklađivanje grana i dalje zahteva ceo CI. Odložene primedbe ne sprečavaju spajanje, izdanje ni preuzimanje sledećeg tiketa. Ista granica važi pri proveri izdanja i za već spojene tikete.

### Odloženi nalazi

Zapiši jednu kratku napomenu u opisu PR-a ili komentaru na postojećem PR-u ili tiketu. Ako je isti nalaz već zabeležen, dovoljan je link. Započni rečima **Odloženi nalaz**. Evidenciju možeš pregledati [u PR-ovima](https://github.com/DSRM-Sekcija-RAF/platforma/pulls?q=is%3Apr%20in%3Abody%2Ccomments%20%22Odlo%C5%BEeni%20nalaz%22) i [u tiketima](https://github.com/DSRM-Sekcija-RAF/platforma/issues?q=is%3Aissue%20in%3Abody%2Ccomments%20%22Odlo%C5%BEeni%20nalaz%22), uključujući zatvorene. GitHub čuva datum i vezu sa izmenom. Ne objavljuj osetljive podatke.

> Odloženi nalaz · [deo aplikacije] · [kada se javlja] · [šta korisnik primeti] · [zašto osnovni tok ostaje upotrebljiv]

Zapis nema nosioca, rok ni karticu na tabli. Ne vraća se automatski u plan posle MVP-a. Može ostati trajno odložen. Tek ako tim naknadno odluči da ga rešava, otvara zaseban tiket sa svojim kriterijumima. Prethodni tiket ostaje završen.

## Pet kolona Kanban table

| Kolona | Kada kartica pripada ovde | Kada napreduje |
|---|---|---|
| Planirano | Tiket je u roadmapu. Prethodnik, ugovor ili odluka još se čekaju. | Svi prethodnici su na `dev`, a obim i kriterijumi su jasni. |
| Spremno za rad | Student može odmah da preuzme tiket. | Nosilac ga preuzme i započne dogovor sa agentom. |
| U radu | Nosilac razjašnjava scenarije ili sprovodi TDD sa agentom. | Dogovorene provere prolaze i izmena je spremna za nezavisni pregled. |
| Provera i spajanje | Nosilac vodi nezavisan LLM pregled, integraciju sa `dev` i završne provere. | Kada svi postojeći automatski testovi prođu uz aktuelni `dev` i nosilac spoji PR, kartica prelazi u Spojeno u dev. Samo blokada koja traži doradu koda vraća tiket u U radu. |
| Spojeno u dev | PR je spojen u razvojnu granu i dokazi su uz tiket ili PR. | Nosilac može demonstrirati rezultat na sesiji. |

Za neočekivanu blokadu dodati oznaku **blokirano** i uz tiket navesti razlog, vezu ka odluci ili prethodniku i šta omogućava nastavak. Kartica zadržava fazu u kojoj je zastala. Mentor odmah dobija obrazloženje ako je potrebna promena arhitekture.

## Kako sledeći tiket postaje spreman

1. **Pri pripremi table** svaki issue dobija oznaku iz roadmapa u naslovu. Opis navodi neposredne prethodnike, naslednike i stvarne prepreke, npr. otvoreno pitanje o ponašanju RustFS-a. Osam početnih kartica idu u „Spremno za rad” kad je dostupna zajednička početna grana.
2. **Posle svakog spajanja u dev** nosilac označi svoju karticu „Spojeno u dev”. Uz karticu ostavlja link na spojeni PR i komandu kojom sledeći student može da proveri isporučeni rezultat. Ako su se promenili migracija, konfiguracija ili način pokretanja, dodaje putanju do ažuriranog uputstva.
3. **Isti nosilac pogleda neposredne naslednike** navedene u redu „Proveri posle spajanja”. Svaku slobodnu planiranu karticu čiji su svi prethodnici spojeni i čije su blokade razrešene premesti u „Spremno za rad”. Ako je potrebno još nešto, uz karticu je vidljivo šta se čeka. Tako nosilac poslednjeg spojenog prethodnika ažurira tablu i kada prethodnike rade različiti studenti. Ako se kasnije reši zasebna blokada ili se spojena izmena povuče, učesnik koji to utvrdi osvežava pogođene kartice.
4. **Student koji traži posao** otvara „Spremno za rad”, bira slobodnu karticu, upisuje sebe kao nosioca i pomera je u „U radu” pre pokretanja agenta. Prednost ima tiket potreban za narednu dogovorenu demonstraciju, naročito ako otključava posao kolegi. Ako nema spremne kartice iz njegove oblasti, proverava neposredne naslednike poslednjih spajanja. Može da se priključi postojećem tiketu posle dogovora sa nosiocem o posebnom delu posla.
5. **Na novoj grani iz svežeg origin/dev** student sa agentom pokreće relevantnu proveru prethodnika, čita stvarni kod i potvrđuje scenarije za novi tiket. Ako provera pada, proverava lokalnu postavku prema uputstvu. Potvrđen problem na zajedničkoj verziji beleži uz pogođene kartice i javlja nosiocu prethodnika. Dok traje ispravka, može uzeti nezavisan spreman posao.

**Primer za tri tiketa u istoj nedelji.** F1 spoji T02 (osnova klijenta). T11a sada ima jedini potreban prethodnik, pa F1 može da preuzme rad na obnovi sesije uz kontrolisane HTTP odgovore. Posle spajanja T11a proverava T11b. Ako je i T07 već na dev, F1 može kao treći tiket da poveže ekrane sa stvarnim sesijama. Ako T07 još traje, T11b ostaje u „Planirano”. Slobodan T15a, za koji je dovoljan T02, omogućava F1 da nastavi na prikazu članova. T02 takođe učestvuje u otključavanju T16b, koji traži i T16a. Čim oba budu spojena, F2 može nezavisno preuzeti T16b.

## Nedeljni izbor tiketa

Na početku nedelje student proverava prethodnike u [roadmapu](roadmap-mvp.md) i bira karticu iz kolone „Spremno za rad”. Dostupne su kartice bez prethodnika ili one čiji su svi prethodnici već spojeni u `dev`. Ko ranije završi, može odmah uzeti dodatnu karticu čim su njeni prethodnici spojeni u `dev`. Osnovni nedeljni zadatak se bira tako da svako može početi na sesiji. Nosilac otvara granu tiketa sa `dev`. Rad na nespojenoj tuđoj grani nije deo ovog toka.

Pre početka rada nosioci upoređuju koje zajedničke datoteke ili ugovore njihovi tiketi menjaju. T01 i T02 mogu početi paralelno u backendu i frontendu. Ako oba menjaju uputstvo za pokretanje, svako dopunjuje uputstvo u svom direktorijumu, a izmene korenog README-a dogovaraju zajedno. Posle T08 članstvo i folderi mogu se razvijati odvojeno preko utvrđenog Guild API-ja. Ako drugi modul treba tek pri integraciji, tim izdvaja rani tiket za deo koji već ima proverljivo ponašanje. Na primer, adapter skladišta može proći stvarne testove upisa i čitanja nad RustFS-om pre povezivanja sa tokom otpremanja. Poseban integracioni tiket ima oba dela kao prethodnike i obuhvata proveru celog toka otpremanja. Oba tiketa imaju svoje izvršive kriterijume.

Kada više članova deli tiket, uz njega beleže ko vodi koji scenario, koje fajlove njegov agent sme da menja i koje testove pokreće. Isti fajl u datom trenutku uređuje samo jedan agent. Za predaju zajedničkog fajla prvi član sačuva komit i javi SHA i rezultat provere, pa sledeći nastavlja sa te verzije na grani istog tiketa. Nosilac objedinjuje delove i proverava ceo tok.

Lokalna pravila za grane i PR opisana su u [uputstvu za doprinos](../CONTRIBUTING.md). Rad sa agentom opisuje [studentski vodič](vodic-za-rad-sa-llm.md).

## Kako mentor proverava izdanje za main

Predloženi ritam za rok od tri do četiri nedelje je kratak pregled table i `dev` grane svakog ili svakog drugog dana. Tim prati koji su PR-ovi spremni za spajanje, koji tiketi blokiraju druge i da li statusi kartica odgovaraju stanju na `dev`. Kada na `dev` postoji nov povezan tok, mentor može istog dana proveriti i izdanje. Ako je problem u nedostajućem prethodniku, prioritet je njegovo završavanje na `dev`.

Čim grupa tiketa daje smislen scenario za demonstraciju, mentor beleži SHA izabranog komita na `dev`. Primer je trenutak kada jedan član može da pozove drugog u zajednicu. Za svako izdanje mentor otvara kratkotrajnu granu, npr. `release/sesija-01`, sa tog komita i podnosi PR prema `main`. Ta grana ostaje na izabranom komitu dok se kandidat proverava i spaja.

U PR-u izdanja navesti uključene tikete, SHA kandidata i ciljnog `main`, dokaz završne provere i scenario koji je mentor lično proverio. Na kandidatu proveriti i da se zajedno mogu izvršiti migracije i ključni tok koji prolazi kroz više tiketa. Novi komiti na `dev` mogu da čekaju sledeće izdanje. Samo kod [blokirajućeg nalaza](#kada-je-tiket-završen) mentor dogovara ko preuzima ispravku. Najjednostavnije je ispraviti problem kroz tiket na `dev`, izabrati novi kandidat i ponoviti provere svih izmena koje sada ulaze. Za svaku novu verziju kandidata zabeležiti novi SHA.

Na predloženom rezultatu spajanja sa aktuelnim `main`-om moraju proći svi postojeći automatski testovi. Uz PR izdanja prilažu se uspešno izvršavanje GitHub Actions i rezultati dodatnih provera na istoj kombinaciji ako su predviđene izdavanjem. Ako se `main` pomeri, ponoviti proveru istog kandidata u kombinaciji sa novim `main`. Za novo Actions izvršavanje može se zatvoriti pa ponovo otvoriti isti PR izdanja (okidač `reopened`). Proveriti da novo izvršavanje koristi novi osnovni SHA. Kada je rezultat prihvaćen, mentor spaja provereni kandidat u `main` običnim merge commit-om koji čuva zajedničku istoriju. Na PR-u izdanja vidi se koji su tiketi ušli u `main`.
