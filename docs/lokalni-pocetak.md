# Prvi lokalni tiket i nastavak posle spajanja

Na prvoj sesiji svako od vas može da pokrene test za svoj deo na svom računaru. Frontend koristi ugovore iz specifikacije već od prvog dana. Prvo povezivanje sa živim backendom ima poseban tiket. Za rad na zajedničkoj verziji postoje dve grane: na `dev` studenti spajaju završene tikete, a na `main` mentor spaja provereno izdanje.

## 1. Pripremi svoju granu

Pre sesije mentor objavljuje usvojena uputstva, priprema zajednički `dev` i obezbeđuje studentima pristup privatnom repozitorijumu. Na sesiji F1 i F2 dogovaraju stek i putanju za logiku razgovora. Backend studenti dogovaraju putanje po modulima i verzije prvih migracija prema [roadmapu](roadmap-mvp.md).

Ako prvi put preuzimaš projekat, iz direktorijuma u kojem držiš fakultetske projekte pokreni:

```sh
git clone https://github.com/DSRM-Sekcija-RAF/platforma.git
cd platforma
```

Ako već imaš klon, otvori terminal u njemu. Sledeći primer je za F2 i T16a. Za svoj tiket zameni ime grane.

```sh
git status --short --branch
git fetch origin
git rev-parse --verify origin/dev
git switch --no-track -c feat/t16a-revizije origin/dev
git branch --show-current
```

Pre otvaranja grane proveri da su prethodne izmene sačuvane na grani kojoj pripadaju. Poslednja komanda u primeru treba da ispiše `feat/t16a-revizije`. Ako Git ne nalazi `origin/dev`, proveri pristup i javi mentoru. Svih osam grana za prvu nedelju treba da krene sa dogovorene osnove.

## 2. Pokreni samo ono što je potrebno tvom tiketu

| Tiket | Lokalno okruženje | Prvi proverljiv scenario |
|---|---|---|
| B1 · T01 | JDK i alat za izgradnju prema dogovorenom Kotlin/Spring steku, PostgreSQL 15+ na računaru ili u kontejneru | Napiši proveru podizanja aplikacije i migracija na praznoj bazi. Kada proradi, ponovi start nad istom bazom i pokaži da su podaci sačuvani. |
| B2 · T05a | Lokalna postavka iz [postojećeg S3 primera](https://github.com/DSRM-Sekcija-RAF/s3-prokol-primer), sa zabeleženom verzijom RustFS-a | Pošalji poznate bajtove potpisanim PUT-om i pročitaj ih preko GET-a. Zatim proveri da prepisivanje izvora čuva prethodno napravljeni snimak. Isporuči ponovljivu proveru u svom direktorijumu u platformi. |
| B3 · T06a | Lični PostgreSQL 15+ i `psql`, šeme `auth` i `users` | Primeni svoju migraciju. Pokušaj da upišeš dve adrese koje se razlikuju samo po veličini slova. Test treba da uhvati prihvatanje drugog naloga. |
| B4 · T08a | JDK i Kotlin kompajler. Lokalno proveri `java -version` i `kotlinc -version`. | Napiši tabelarni test u kome Administrator može da ukloni Člana, a pokušaj uklanjanja drugog Administratora se odbija. Funkciju i test pokreni samostalno, bez Spring servera. |
| B5 · T12a | Lični PostgreSQL 15+ i dva `psql` terminala povezana na istu testnu bazu, šema `message` | Otvori dve transakcije nad istim kanalom. Posle poništavanja prve druga dobija prvi slobodan `seq`. Proveri i dupli `client_id`. |
| B6 · T17a | Lični PostgreSQL 15+ i `psql`, šema `file` | Na stvarnoj bazi proveri da prolazi upis podfoldera u istoj zajednici, a da referenca na roditelja u drugoj zajednici pada. |
| F1 · T02 | Dogovoreni frontend alat i pregledač | Napiši test početnog ekrana, zatim napravi ekran i pokaži da izbor teme i jezika preživljava ponovno učitavanje. U `frontend/README.md` ostavi tačne komande za instalaciju, test, lokalni razvoj i izgradnju. |
| F2 · T16a | Dogovoreni jezik za klijent i samostalni test-runner | Za istu poruku primeni REST snimak revizije 0, WS brisanje revizije 2 i zakasnelu izmenu revizije 1. Poruka ostaje obrisana na reviziji 2. Isti ishod treba da važi ako potom ponovo stigne stari REST snimak. |

**Kako iskoristiti prošlonedeljnu predaju.** U [slučajevima upotrebe i skicama](slucajevi-upotrebe-mvp.md) već su prikazani korisnici i ciljevi platforme, kao i uobičajen tok, čekanje i neuspeh pri otpremanju. Oboje počnite svoje prve implementacione tikete. Kasnije u T24a pretvorite skicu u testove komponente: prenos na 100% i odgovor 202 prikazuju obradu, potvrđen resurs postaje dostupan za prilog, a posle 413 korisnik bira drugi fajl. U T24 ponovite te scenarije sa stvarnim serverom i proverite dovršetak preko HTTP statusa ako izostane WS događaj.

**Kako F2 počinje dok F1 postavlja projekat.** Ako ste izabrali JavaScript/TypeScript stek, jedna jednostavna opcija je čist ECMAScript modul i test sa ekstenzijom `.mjs`. F2 može pozvati ugrađeni Node test-runner iz korena repoa čim napravi prvi test, na primer:

```sh
node --version
node --test frontend/test/revizije.test.mjs
```

Ovo je predlog putanje za fajl koji nastaje u T16a. F2 sa agentom priprema testne primere REST odgovora i WS događaja iz §5.7 i §5.9 arhitekture. Za ovaj test dovoljni su ti ulazi i funkcija koja ažurira stanje poruke. F1 može istovremeno da uređuje manifest, konfiguraciju izgradnje i početni ekran. Kada obe kartice stignu na `dev`, provera T16a ulazi u zajedničko pokretanje frontend testova za CI (T03). Ako T16a stigne posle T03, njen nosilac proverava da je CI otkrio i pokrenuo taj test. U T16 isti kod koristi pravi klijent, uz stvarni REST i WS. Za ekrane naloga prva takva provera je T11b.

**Kako SQL tiketi počinju dok B1 postavlja server.** Ako koristiš instalirani PostgreSQL, za svoj tiket napravi posebnu testnu bazu. Ako koristiš Docker, sledeći primer pravi izolovanu bazu za T06a. Za T12a ili T17a zameni `dsrm-t06a` odgovarajućim imenom. `psql` se pokreće u kontejneru.

```sh
docker run --name dsrm-t06a --network none -e POSTGRES_PASSWORD=lokalni-test -d postgres:15
docker exec dsrm-t06a pg_isready -U postgres
docker exec -it dsrm-t06a psql -U postgres -d postgres
```

Sačekaj da `pg_isready` prikaže `accepting connections` pre ulaska u `psql`. Unutra možeš proveriti `SELECT version();` i izaći pomoću `\q`. Za dve sesije ponovi poslednju komandu u drugom terminalu. Prvu komandu koristiš samo pri pravljenju kontejnera. Posle ga možeš zaustaviti sa `docker stop dsrm-t06a` i ponovo pokrenuti sa `docker start dsrm-t06a`. Lozinka u primeru namenjena je ovoj izolovanoj lokalnoj bazi.

Pre primene svoje migracije u testnoj bazi pripremi prazne šeme koje tvoj tiket koristi. Za T06a to su `CREATE SCHEMA IF NOT EXISTS auth;` i `CREATE SCHEMA IF NOT EXISTS users;`. Da pokreneš SQL iz fajla, kopiraj **stvarnu putanju svoje migracije** pomoću `docker cp` u kontejner pod imenom `/tmp/migracija.sql`, pa izvrši `docker exec dsrm-t06a psql -v ON_ERROR_STOP=1 -U postgres -f /tmp/migracija.sql`. U svojoj proveri očekivanu povredu ograničenja potvrdi eksplicitno. Kada zajednička osnova stigne na `dev`, prema uputstvu iz T01 proveri i Flyway pokretanje na praznoj bazi i nadogradnju prethodne verzije.

## 3. Daj agentu tiket i pribavi dokaz

Otvori klon na svojoj grani i upotrebi početni prompt iz [vodiča za rad sa LLM-om](vodic-za-rad-sa-llm.md). Dodaj mu ovaj zahtev:

> Pročitaj moju karticu i odgovarajući red u vodiču za lokalni početak. Proveri koje alate i fajlove već imam. Predloži najmanju lokalnu postavku, prvi scenario i komandu kojom mogu lično da ga ponovim. Navedi šta ovaj test dokazuje i koji integracioni tiket kasnije proverava ceo tok. Sačekaj moj dogovor o scenarijima pre izmene koda.

Posle dogovora agent pokreće prvi test, pokazuje zbog kog očekivanja je pao i tek onda implementira ponašanje. Problemi sa instalacijom rešavaju se pre beleženja TDD rezultata. Uz tiket sačuvaj radni direktorijum, verzije alata, stvarnu komandu, primer pada i rezultat nakon ispravke. Ako pišeš prvi test za komponentu koja tek nastaje, koristiš komande i putanje iz svoje grane.

## 4. Posle svakog spajanja i na kraju nedelje

**Tvoj tiket je još otvoren.** Ostani na grani tiketa, sačuvaj svoj rad u komitima i proveri koju ćeš verziju integrisati. Zatim povuci zajedničke izmene u svoju granu:

```sh
git status --short --branch
git fetch origin
git log --oneline HEAD..origin/dev
git merge origin/dev
```

Ako postoji konflikt, usaglasi oba ponašanja, pregledaj rezultat i dovrši merge. Za brzu proveru ponovi svoj test i pogođene testove kolega. Ako je stigao T01 ili T02, pročitaj dopunjeni README odgovarajućeg dela, preuzmi zavisnosti i proveri svoj deo i kroz zajedničko pokretanje. Kada su provere završene, pošalji aktuelnu granu komandom `git push -u origin HEAD`. Otvori ili ažuriraj PR prema `dev` i traži nezavisni LLM pregled konačne izmene. Pre spajanja prođi kroz [završnu proveru svih testova](../CONTRIBUTING.md#završna-provera-pre-spajanja).

**Tvoj tiket je spojen i počinješ novi.** Za novi tiket uradi svež fetch i otvori novu granu iz `origin/dev`. Na primer, F2 posle T16a može preuzeti T24a kada je njegov prethodnik T02 već na `dev`:

```sh
git status --short --branch
git fetch origin
git switch --no-track -c feat/t24a-prikaz-otpremanja origin/dev
```

Na novoj grani prvo pokreni komandu iz predaje onog prethodnika čiji rezultat koristiš. Na primer, za T24a pokreni postojeći klijent i prvi test iz T02 prema `frontend/README.md`. Time proveravaš da je spremna osnova baš na tvom računaru. Zatim agentu daj novi tiket i počnite dogovor o scenarijima. [Pravila table](nacin-rada.md) daju primer kako da odabereš i treći tiket iste nedelje.

**Mentor je objavio provereno izdanje.** Odobreni komit je na `main`. Rezultate kolega već dobijaš kroz `dev`, čak i ako mentor još proverava izdanje. Ako je pri proveri potrebna ispravka, redovan put je tiket → `dev` → novi kandidat za `main`. Ako izuzetno neka ispravka uđe prvo u `main`, mentor je vraća u `dev` i javlja grupi. Potom svi nastavljaju istim postupkom. Za pregled objavljenih izmena možeš iz svoje grane pokrenuti `git fetch origin` i `git log -5 --oneline origin/main`.
