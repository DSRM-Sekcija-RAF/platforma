# Ciljevi i granice projekta

## Namena

Pravimo sopstvenu veb-platformu za komunikaciju i organizovano deljenje
materijala. Prvi slučaj upotrebe je rad sekcije: prezentacije i drugi materijali
organizovani po sesijama i folderima, uz razgovor u grupnim kanalima.

Pojmovi u aplikaciji treba da budu primenljivi i na druge zajednice.
Fakultetski predmeti, godine i grupe nisu obavezna struktura proizvoda.

## Dva ravnopravna cilja

1. Upotrebljiv softver, makar sa ograničenim skupom funkcionalnosti.
2. Osposobljavanje studenata za istraživanje, planiranje, razvoj i proveru uz AI.

Polaznici imaju iskustvo u razvoju softvera. Planirani ritam je tri sata
zajedničkog rada nedeljno i približno tri do šest sati rada po članu između
sesija. Obim prilagođavamo fakultetskim obavezama.

## Organizacija proizvoda

- Jedna aplikacija, sa modulima za komunikaciju i materijale.
- Dva tima, približno četiri do pet članova po timu.
- Zajednički repozitorijum, frontend i backend.
- Mentor vodi projekat; koordinatori timova mogu se menjati po iteracijama.
- Razvijamo sopstvenu aplikaciju uz standardne biblioteke i razvojne okvire.

## Prva iteracija

Lokalni kostur aplikacije sa probnim podacima. Detalji i kriterijumi su u
[zadatku prve iteracije](prva-iteracija.md).

## Pravac MVP-a za šest do osam nedelja

Ovo je okvir za dalju razradu i procenu, a ne spisak obaveza prve nedelje:

- više zajednica u sistemu;
- nalozi, članstvo i osnovna prava pristupa;
- grupni tekstualni kanali i sačuvane poruke;
- otpremanje, organizovanje u foldere i podfoldere i preuzimanje materijala;
- povezivanje razgovora sa materijalima;
- osnovno pronalaženje sadržaja i praćenje nepročitanih aktivnosti;
- postavljanje, trajno čuvanje podataka i osnovni oporavak iz rezervne kopije.

Za svaku izabranu funkcionalnost naknadno definišemo precizno ponašanje,
ograničenja, zavisnosti i kriterijume prihvatanja.

## Ciljevi koje čuvamo za dalji razvoj

- privatne poruke, obaveštenja van otvorene aplikacije i glasovni razgovori;
- video, deljenje ekrana i saradnja tokom poziva;
- verzije datoteka, odobravanje, komentari i oporavak sadržaja;
- napredne dozvole, deljenje resursa i više zajednica;
- forumske diskusije, prihvaćeni odgovori i druge studentske ideje;
- mobilna aplikacija nakon zrelije veb-verzije.

Ova lista sažima pravac. Izvorni studentski predlozi ostaju izvor za kasniju
detaljnu prioritizaciju; nisu svi automatski prihvaćeni niti odbačeni.

## Hosting i način rada

Prve nedelje radimo lokalno. Kasnije koristimo fakultetski server i prolazimo
kroz izbor, zakup i postavljanje na komercijalni server zajedno sa mentorom.
Ciljni mesečni budžet za mali pilot je najviše 15–20 USD, uz proveru dodatnih
troškova. Dobavljač još nije izabran.

DSRM u početku pratimo kroz kratke zapise odluka, iskustava i provera.
Detaljniju evaluaciju i istraživački rad razvijamo nakon prvog MVP-a.


## Provere za prvi pilot

Prema odluci od 26. novembra 2026, testovi opterećenja i komponentni benchmarkovi uvode se posle prvog pilota/MVP-a; nisu uslov za njegovu implementaciju ili puštanje u pilot. Funkcionalne, bezbednosne, arhitekturne provere i osnovne provere oporavka ostaju deo razvoja MVP-a. Detaljan redosled je u [arhitekturi, §10.5](MVP_arhitektura.md#105-redosled-uvođenja).

Dopuna od 1. decembra 2026 (odluke 45–48, čekaju potvrdu mentora) dodaje u obavezne funkcionalne provere MVP-a: zakasnele događaje kanala, brisanje kanala tokom upisa, reviziju poruke, konkurentan `complete`, prepis staging objekta posle `complete` i nastavak verifikacije posle prekida ([arhitektura, §10.1](MVP_arhitektura.md#101-fitness-funkcije)). Korisnik kroz status otpremanja dobija stanje i razlog neuspeha ([§7.4](MVP_arhitektura.md#74-file)).

## Poznata ograničenja MVP-a

| Ograničenje | Posledica | Zaštita posle MVP-a |
|---|---|---|
| **Slušalac koji padne ponavlja se tek pri restartu** | Zapis ostaje `FAILED` u `platform.event_publication` do ponovne obrade. Čišćenje podataka ili završetak otpremanja mogu kasniti, ali opoziv pristupa ne čeka restart: REST i WS proveravaju trenutno stanje (§7.1–7.5). | periodično ponovno slanje (`IncompleteEventPublications`) uz okidač po starosti |
| **Završetak događaja nije u transakciji slušaoca** (Spring Modulith 2.1) | pad između posla slušaoca i oznake završetka znači ponovnu isporuku | idempotentni slušaoci (obavezni); prelazak na 2.2 |
| **Ponovna upotreba refresh tokena se ne otkriva** | ukraden token se ne razlikuje od običnog nevažećeg | kolona `previous_refresh_token_hash` |
| **Izmene i brisanja starijih poruka se ne nadoknađuju po `seq`** | posle prekida klijent vidi nove poruke i poslednju stranu; starije izmene tek pri sledećem učitavanju. `revision` (§5.9) sprečava vraćanje starijeg stanja, ali ne nadoknađuje propušteno | posebni brojač izmena po kanalu |
| **Obrisan blob je odmah nepovratan** | greškom obrisan materijal se ne može vratiti | period odlaganja pre brisanja |
| **Resursi-prilozi ostaju posle brisanja poruke ili kanala** | materijal poslat samo u razgovoru postaje nedostupan kroz interfejs, a zauzima mesto (File ne čita `message.attachment`) | događaj `attachment.removed` i čišćenje |
| **Nema prenosa vlasništva** | Vlasnik ne može da napusti zajednicu | radnja prenosa |
| **Prisustvo i brojači ograničenja brzine se gube pri restartu** | kratko pogrešno „van mreže"; ograničenja kreću od nule | deljeno stanje kod više instanci |
| **Jedna instanca** | restart ili pad prekida uslugu dok se aplikacija ne podigne | više instanci (§13) |
| **Podaci su na jednom serveru** | gubitak servera znači gubitak podataka | replika baze |
| **Već izdat potpisani URL ne opoziva se pojedinačno** (odluka 43) | Posle uklanjanja člana ili opoziva sesije, GET važi do 300 s od izdavanja, a PUT do 15 min od izdavanja, samo za `staging/<upload_id>` i bez prava na finalizaciju. Istek sprečava nov zahtev, ali ne prekida nužno prenos u toku. | Ako je potreban opoziv pre isteka, proveravati pravo pristupa pri svakom zahtevu za prenos. |
| **Zastala verifikacija čeka restart** | pri privremenom kvaru skladišta ili baze otpremanje ostaje `verifying` (vidljivo u `GET /files/uploads/{id}`); ako restart dođe posle isteka U6 (1–2 dana), ishod je `expired` sa `content_missing` | periodično ponovno slanje (§13) |
| **Svako otpremanje pravi jednu dodatnu kopiju u skladištu** (snimak `verify/`, odluka 48) | dvostruko pisanje pri verifikaciji; za fajlove do konfigurisanog maksimuma prihvatljivo | heš u toku upisa snimka iz aplikacije, ako merenje pokaže problem |
| **Zakasneo `delete` u skladištu može da ukloni ponovo upotrebljen objekat** (odluka 49) | ako poziv `delete` pri čišćenju istekne, a skladište ga izvrši posle finalizacije istog sadržaja, novi resurs ostaje bez objekta; retko, a popravlja ga sledeće otpremanje istog sadržaja (§7.4) | ključ objekta jedinstven po kopiji |
| **Finalizacija pod bravom zove skladište** (`stat`, odluka 55) | brave sesije, člana i bloba drže se najduže koliko traje kratka provera (predlog 2 s); spor `stat` daje privremeni kvar i ponavljanje pri restartu, ne blokira opoziv duže od roka | ključ objekta jedinstven po kopiji, pa provera pod bravom nije potrebna |


---

## Posle MVP-a

Kompatibilnost je cilj, ali su izmene postojećeg modela i arhitekture dozvoljene uz dokumentovano obrazloženje i usvajanje odluke. Pre nastavka implementacije zasnovane na promeni, sva dokumentacija na koju promena utiče mora biti usaglašena, bez protivrečnih ugovora. Postupak i uslov za nastavak rada definisani su u [dnevniku odluka](odluke.md#promena-arhitekturne-odluke).

| Funkcija ili potreba | Okidač | Šta se dodaje |
|---|---|---|
| Više instanci aplikacije | stress test pokazuje da jedna instanca ne pokriva korisnike, ili je potrebna dostupnost tokom izdanja | magistrala između instanci (Redis ili NATS; izbor merenjem), deljeno stanje za prisustvo i ograničenja, isključen `republish-on-restart` u korist koordinisanog ponovnog slanja, `platform.job` i `scheduler_lock` |
| Metrike i alarmi | stvarni korisnici | Prometheus, Grafana, Alertmanager; alarmi po SLO-u iz §10.2 i za starost reda u `event_publication` |
| Pouzdano ponovno slanje | neuspeli događaji u praksi | periodično ponovno slanje kroz `IncompleteEventPublications` |
| Spring Modulith 2.2 | izlazak GA verzije | završetak događaja u transakciji slušaoca |
| Pretraga | zahtev korisnika | `message.search` (`tsvector`) i GIN indeks; trigram indeks na `resource.name`; spajanje rezultata u API sloju |
| Glas i video | odluka da pozivi uđu u obim | šema `voice` (`call`, `call_participant`), medijski server (SFU) |
| Obaveštenja | push ili email | šema `notification` (`activity`, `push_subscription`, `delivery`); slušalac `message.posted`, `member.joined`, `resource.created` |
| Verzije fajlova | zahtev korisnika | redovi `resource_version` 2, 3…; kolone `restored_from_id`, `note` |
| Korpa | zahtev korisnika | `deleted_at`, `deleted_by` na `resource` i `folder`; brisanje blob-a sa odlaganjem |
| Odgovori, diskusije, pominjanja | zahtev korisnika | `reply_to_id`, `thread_id`, tabele `thread`, `mention`; `username` na profilu |
| Privatni razgovori | zahtev korisnika | `direct_conversation`, `direct_participant`; poruke rade preko `channel_state` |
| Prilagođene uloge, dozvole po kanalu i folderu | zahtev korisnika | novi redovi u `role`, kolone `position`, `color`; tabele `permission_overwrite`, `folder_access` |
| Prenos vlasništva | zahtev korisnika | radnja u Guild modulu |
| Potvrda emaila, nova lozinka | otvaranje registracije van poziva | `one_time_token`; `email_verified_at` |
| Mobilni klijent | zahtev korisnika | isti REST i WebSocket API |
| Replika baze | potrebna zaštita podataka od gubitka servera | PostgreSQL replika |
| Drugo skladište fajlova | veći kapacitet, drugi dobavljač ili zahtev operatera | nova implementacija `BlobStore`-a koja prolazi ugovorni test; prenos objekata po ključu (ključevi se ne menjaju) |
