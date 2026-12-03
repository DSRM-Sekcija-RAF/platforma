# Završno usaglašavanje dokumentacije za MVP

## Cilj i rok

Cilj je da razjasnimo konkretne nedoslednosti u postojećoj dokumentaciji i pripremimo je za izradu implementacionih zadataka.

**Rok: najkasnije dva dana pre naredne sesije, do kraja dana**, kako bi ostalo vreme za završni pregled i pripremu zadataka.

## Smernice

- Zadržite postojeću strukturu, terminologiju i obim MVP-a.
- Menjajte samo delove potrebne za odgovore na pitanja ispod, uključujući mesta koja ponavljaju isti dogovor.
- Odgovore unesite u postojeću dokumentaciju. Kratko obrazložite odluke koje nisu očigledne.
- Nisu potrebni novi obimni dokumenti, kompletan OpenAPI, redizajn aplikacije ni istraživanje alternativnih tehnologija.
- Ako odgovor zahteva promenu usvojene arhitekturne odluke, zabeležite predlog i obrazloženje za potvrdu mentora. Takva promena mora biti usaglašena u dokumentaciji pre implementacije.
- Organizaciju rada birate sami.

Reference u nastavku odnose se na `docs/MVP_arhitektura.md`.

## Pitanja i očekivane dopune

### 1. Pozivi između modula — §4.3, §7.1, §7.5 i §8.1

Graf zavisnosti ne dozvoljava Auth → Users, dok registracija zahteva taj poziv. Nije jasno ni ko proverava zajedničko članstvo pri prikazu profila, odnosno ko spaja podatke o članovima sa njihovim prisustvom.

**Dopuna:** odredite odgovornost za ova tri toka i usaglasite tabelu dozvoljenih poziva i opise tokova. Zavisnosti moraju ostati bez ciklusa.

### 2. Pristup nakon uklanjanja člana ili opoziva sesije — §7.1–7.5 i §11

Dokument dopušta da neuspešna obrada događaja odloži oduzimanje WebSocket pristupa do restarta. Pojedine radnje istovremeno zahtevaju samo autorstvo, bez jasnog uslova aktivnog članstva.

**Dopuna:** navedite:

- kada prestaje pristup preko REST-a i WebSocket-a i šta se dešava ako obrada događaja zakaže;
- da li bivši član sme da menja svoju poruku, briše svoj materijal ili završi započeto otpremanje;
- koliko ostaje upotrebljiv već izdat URL za preuzimanje.

Ako predlažete ograničenje opoziva pristupa, jasno ga izdvojite za potvrdu mentora.

### 3. Zakasneli događaji i brisanje — §5.7, §7.2 i §7.3

Ponavljanje istog događaja je obrađeno, ali redosled različitih događaja nije dovoljno određen.

**Dopuna:** opišite očekivano ponašanje za tri slučaja:

- događaj kreiranja kanala obrađuje se nakon njegovog brisanja;
- kanal se obriše između provere pristupa i upisa poruke;
- starija izmena poruke stigne nakon novije izmene ili brisanja.

Za svaki slučaj navedite kako se sprečava vraćanje zastarelog ili obrisanog stanja.

### 4. Završavanje otpremanja — §7.4

Potrebno je precizirati konkurentne zahteve i zaštitu verifikovanog sadržaja.

**Dopuna:** razjasnite:

- šta se događa pri ponovljenim ili istovremenim pozivima `complete`;
- šta sprečava izmenu staging objekta između provere heša i kopiranja;
- kako se obrada nastavlja nakon prekida;
- koji status i razlog neuspeha korisnik dobija kroz proveru statusa otpremanja.

Dovoljan je kratak opis prelaza stanja i dopuna postojećeg algoritma.

### 5. Brisanje i ponovno korišćenje istog blob-a — §7.4

Brisanje reda u bazi i objekta u skladištu nisu ista transakcija.

**Dopuna:** objasnite kako se sprečava da naknadno brisanje objekta ukloni sadržaj koji je novo otpremanje u međuvremenu ponovo stavilo u upotrebu. Navedite i postupak oporavka ako promena u bazi uspe, a operacija nad skladištem ne uspe.

### 6. Ponovni ulazak u zajednicu — §7.2

Opis pridruživanja ne razlikuje dovoljno novog, već aktivnog i ranije uklonjenog člana.

**Dopuna:** odredite rezultat ponovljenog `join` zahteva, da li se postojećem članu čuva uloga i da li uklonjen član može ponovo ući preko važećeg poziva. Ne uvodite dodatni sistem zabrana ako nije potreban za usvojeno ponašanje.

### 7. Pravila ispravnosti podataka — §6 i §7.3–7.4

**Dopuna:** navedite gde se proverava da:

- folder i njegov roditelj, odnosno folder i dodati resurs, pripadaju istoj zajednici;
- tekuća verzija pripada odgovarajućem resursu;
- `last_read_seq` nije negativan niti veći od poslednjeg broja poruke.

Razjasnite i ponašanje otvaranja praznog kanala pre obrade događaja koji pravi `channel_state`.

Za svako pravilo dovoljno je navesti proveru u aplikaciji ili ograničenje baze i ishod neuspeha.

## Predaja

Predajte PR sa lokalizovanim izmenama postojeće dokumentacije. U opisu dodajte kratku tabelu:

| Pitanje | Usvojeni odgovor | Izmenjeni odeljci |
|---|---|---|
| Broj pitanja | Kratak zaključak | Putanje i oznake odeljaka |

Ako neki odgovor menja postojeći API ili događaj, dopunite samo pogođena polja, odgovor ili grešku.

Zadatak je završen kada su sva navedena pitanja jednoznačno odgovorena, povezani delovi dokumentacije usaglašeni i eventualne odluke koje čekaju potvrdu jasno izdvojene. Testovi opterećenja ostaju za period posle MVP-a; provera tehnologija obavljaće se tokom postavljanja implementacione osnove.
