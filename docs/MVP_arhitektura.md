# Arhitektura MVP-a: objedinjeni dokument

> **Status:** specifikacija dizajna MVP-a; ne opis implementiranog sistema.
> **Ažurirano:** 17. decembra 2026. Važeće odluke i njihova obrazloženja su u §12, ograničenja MVP-a u §11.
> Ovaj dokument zamenjuje pojedinačne dokumente o arhitekturi, modelu podataka, interfejsima, obradi grešaka i proveri. Gde se ranije odluke razlikuju, važi ovaj dokument.

## Sadržaj

0. [O dokumentu](#0-o-dokumentu)
1. [Pregled arhitekture](#1-pregled-arhitekture)
2. [Arhitekturne strategije](#2-arhitekturne-strategije)
3. [Infrastruktura van aplikacije](#3-infrastruktura-van-aplikacije)
4. [Struktura aplikacije](#4-struktura-aplikacije)
5. [Događaji i konzistentnost](#5-događaji-i-konzistentnost)
6. [Model podataka](#6-model-podataka)
7. [Detaljan dizajn modula](#7-detaljan-dizajn-modula)
8. [Interfejsi](#8-interfejsi)
9. [Obrada grešaka](#9-obrada-grešaka)
10. [Provera arhitekture i performansi](#10-provera-arhitekture-i-performansi)
11. [Poznata ograničenja MVP-a](#11-poznata-ograničenja-mvp-a)
12. [Dnevnik odluka](#12-dnevnik-odluka)
13. [Posle MVP-a](#13-posle-mvp-a)

---

## 0. O dokumentu

### 0.1. Svrha i čitalac

Dokument opisuje arhitekturu prve verzije sistema: **šta** se gradi, **zašto** baš tako i **kako** delovi rade zajedno. Namenjen je timu koji implementira sistem i novim članovima tima.

### 0.2. Obim MVP-a

MVP (Minimum Viable Product, najmanji upotrebljiv proizvod) obuhvata:

- nalozi, prijava, sesije po uređaju;
- više zajednica u sistemu; korisnik je član više zajednica jednim nalogom;
- članstvo preko pozivnog linka i tri fiksne uloge (Vlasnik, Administrator, Član);
- tekstualni kanali sa trajnom istorijom, izmenom i brisanjem poruka;
- prilozi u porukama kao veza ka materijalima;
- praćenje nepročitanog (oznaka po kanalu);
- prisustvo (ko je na mreži);
- folderi i podfolderi sa materijalima; otpremanje i preuzimanje fajlova.

**Van obima MVP-a:** glas i video, pretraga, obaveštenja, mobilni i desktop klijent, više instanci aplikacije, Redis, replika baze, pozadinski poslovi, metrike i alarmi, verzije fajlova, korpa, prilagođene uloge, privatni razgovori. Šta ih vraća u obim: §13.

### 0.3. Konvencije

- **(predlog)** označava detalj koji nije izričito odlučen; implementacija ga sme promeniti bez izmene arhitekture.
- Imena u kodu, bazi i API-ju (Application Programming Interface, programski interfejs) su na engleskom (`message.posted`, `channel_state`); opis je na srpskom.
- Reference oblika §5.3 upućuju na poglavlja ovog dokumenta.

### 0.4. Pojmovnik

| Pojam | Značenje |
|---|---|
| **Zajednica** (guild) | grupa korisnika sa kanalima, folderima i ulogama; kao „server" u Discord-u |
| **Modul** | deo aplikacije sa sopstvenim podacima, pravilima i javnim API-jem |
| **Šema** | imenovana grupa tabela u istoj PostgreSQL bazi; jedna po modulu |
| **Događaj** | zapis „ovo se desilo" koji jedan modul objavljuje, a drugi reaguju |
| **Slušalac** (listener) | kod koji reaguje na događaj |
| **Outbox** | tabela u koju se događaj upisuje u istoj transakciji kao podatak (§5) |
| **`seq`** | redni broj poruke u kanalu: 1, 2, 3… bez rupa |
| **Resurs** | materijal kako ga vidi korisnik („Predavanje 3.pdf") |
| **Blob** | sam sadržaj fajla (bajtovi), imenovan po SHA-256 hešu |
| **Skladište fajlova** | sistem koji čuva blob-ove; aplikacija ga vidi samo kroz interfejs `BlobStore` (§3.4) |
| **`BlobStore`** | interfejs File modula prema skladištu fajlova; implementacija je zamenljiva |
| **Ugovor skladišta** | spisak sposobnosti U1–U9 koje svaka implementacija `BlobStore`-a mora da ispuni (§3.4) |
| **Potpisan URL** | privremena adresa sa potpisom kojom pregledač direktno piše ili čita jedan objekat u skladištu fajlova, bez prolaska bajtova kroz aplikaciju |
| **S3** | Amazon Simple Storage Service; de facto standardni API objektnih skladišta, koji podržavaju i alati otvorenog koda (npr. RustFS). Ovde samo jedna moguća implementacija skladišta |
| **Pretplata** | prijava WebSocket konekcije na događaje jednog kanala |
| **Idempotentno** | dvostruko izvršavanje daje isti rezultat kao jednostruko |

---

## 1. Pregled arhitekture

**Jedna aplikacija (modularni monolit) na jednom serveru, iza reverse proxy-ja, sa jednom PostgreSQL bazom podeljenom na šeme po modulu i skladištem fajlova iza interfejsa `BlobStore`.**

Na serveru rade četiri kontejnera: proxy, aplikacija, PostgreSQL i skladište fajlova. Referentna implementacija skladišta za MVP je RustFS (S3-kompatibilno; odluka 56), ali aplikacija od nje ne zavisi (§3.4). Klijent je web pregledač.

```
Pregledač ──HTTPS/WSS──> Reverse proxy ──> Aplikacija (modularni monolit)
    │                                        ├─> PostgreSQL (šeme po modulu)
    │                                        └─> BlobStore (interfejs) ──> implementacija
    │                                                                        │
    └──── direktan prenos fajlova (potpisan URL) ────────────────> Skladište fajlova
                                                                    (ref.: RustFS, S3)
```



| Oblast | Izbor |
|---|---|
| Organizacija backend-a | modularni monolit, jedna instanca |
| Jezik i radni okvir | Kotlin, Spring Boot 4.1, Spring Modulith 2.1.x |
| Ulaz | Caddy ili Nginx kao reverse proxy |
| Trajni podaci | jedna PostgreSQL baza, šema po modulu |
| Fajlovi | skladište fajlova iza interfejsa `BlobStore`; direktan prenos potpisanim URL-ovima; referentna implementacija RustFS (S3) |
| Komunikacija modula | sinhroni pozivi javnog API-ja + događaji kroz transakcioni outbox |
| Real-time | WebSocket u istoj instanci |
| Konkurentnost | Spring runtime, transakcije, ograničenja baze, atomski SQL |
| Pozadinski poslovi | nema |
| Nadzor | logovi kontejnera i provera zdravlja |

---

## 2. Arhitekturne strategije

### 2.1. Modularni monolit

Modularni monolit je **jedan program i jedan proces, iznutra podeljen na module sa strogim granicama**, kao da su odvojeni servisi.

| Alternativa | Zašto nije izabrana |
|---|---|
| Običan monolit (sve zove sve) | brzo postaje nepregledan; timovi stalno menjaju isti kod; kasnije ga je skoro nemoguće podeliti |
| Mikroservisi (~8 servisa) | 8 deploy-a, mrežni pozivi, distribuirane transakcije, nadzor po servisu. Za tim od ~9 ljudi, 400–550 radnih sati i budžet od 15–20 USD mesečno to nije izvodljivo |
| **Modularni monolit** (izabrano) | isti moduli i granice kao kod mikroservisa, po ceni monolita. Modul se kasnije može izdvojiti bez prepisivanja, jer već komunicira samo preko javnog API-ja i događaja |

Granice se proveravaju automatski u build-u (Spring Modulith i ArchUnit, §10.1), a ne samo dogovorom.

### 2.2. Centralizacija

**Izbor: centralizovan aplikacioni sloj.** Svi moduli rade u jednom procesu, na jednoj instanci, sa jednom bazom.

- **Prednosti:** jednostavan deployment i održavanje, nema mrežnih poziva među modulima, sve izmene jedne operacije staju u jednu transakciju.
- **Cena:** instanca je jedna tačka otkaza. Prihvatamo to za MVP; restart ne gubi podatke ni događaje (§5.3).
- **Šta vraća više instanci:** stvaran broj korisnika koji jedna instanca ne opslužuje (izmeren stress testom, §10.2) ili zahtev za dostupnošću tokom izdanja. Tada dolaze magistrala između instanci i deljeno stanje za WebSocket i prisustvo (§13).

Skladište fajlova je zaseban proces, ali to ne čini aplikaciju distribuiranom: aplikacija samo izdaje dozvole i proverava rezultat, bez obzira na implementaciju.

### 2.3. Konkurentnost

**Izbor: standardna konkurentna obrada zahteva u Spring Boot-u; ispravnost podataka čuva PostgreSQL.** Nema posebne infrastrukture za distribuirano izvršavanje.

| Mehanizam | Kada | Primer |
|---|---|---|
| Transakcija | više upisa mora uspeti ili propasti zajedno | poruka + `seq` + prilozi + događaj |
| Ograničenja baze (`UNIQUE`, FK — strani ključ) | sprečavanje duplikata i neispravnih veza | `UNIQUE (author_id, client_id)` hvata ponovljeno slanje |
| Atomski SQL | brojač ili zauzimanje pod konkurencijom | `last_seq = last_seq + 1 … RETURNING` |
| Uslovni `UPDATE` | samo jedan od konkurentnih zahteva sme da uspe | obnova refresh tokena |
| `INSERT … ON CONFLICT` | upis koji je bezbedan za ponavljanje | nov blob, `read_state` |
| Brava nad redom izvora istine (`FOR KEY SHARE`) | upis važi samo dok cilj postoji | poruka u kanalu koji se upravo briše (§5.9) |

Optimističko zaključavanje (kolona `version`) se ne koristi: istovremene izmene istog reda su retke, a brisanje je trajno. Poruka ima kolonu `revision` (§6.6), ali ona nije optimističko zaključavanje: zahtev se ne odbija zbog nje, nego klijent po njoj odbacuje zakasneli događaj (§5.9).

Real-time modul koristi Kotlin korutine (lake niti) za WebSocket konekcije; spor klijent ne blokira ostale (§7.5).

### 2.4. Kontrola toka

**Izbor: orkestracija za sinhroni deo, događaji za posledice u drugim modulima.**

- Svaka poslovna operacija ima svoj servis (application service) koji određuje redosled koraka: provera dozvole, validacija, transakcija.
- Ono što **drugi** modul treba da uradi kao posledicu (dostava preko WebSocket-a, brisanje podataka obrisanog kanala, verifikacija otpremanja) ide događajem kroz outbox (§5).
- Sinhroni poziv drugog modula je dozvoljen samo kad je odgovor potreban za odluku (dozvola, validacija priloga).

Primer: slanje poruke.

```
SendMessageService
  1. Guild.resolve(user, guild, write)        → nema prava: 403
  2. validacija tela i priloga (File.authorize_attach)
  3. BEGIN
       Auth.lock_session_for_write(user, sid) → Guild.resolve_for_write(user, guild, write) → Guild.lock_channel_for_write(channel)
       uzmi seq → INSERT message → INSERT attachment
       objavi message.posted  (upis u platform.event_publication)
     COMMIT
  4. 201 klijentu
  5. posle commit-a: Real-time prima message.posted → šalje pretplaćenim konekcijama
```

Trajnost poruke ne zavisi od dostave. Ako dostava izostane, klijent nadoknađuje po `seq` (§7.3).

---

## 3. Infrastruktura van aplikacije

### 3.1. Klijent

- Web aplikacija u pregledaču. Mobilni i desktop klijent su posle MVP-a; koristiće isti API.
- Tema (svetla/tamna) i jezik se čuvaju u pregledaču, ne u bazi.

### 3.2. Reverse proxy (Caddy ili Nginx)

Jedina ulazna tačka sa interneta.

- završava TLS (Transport Layer Security, šifrovanje veze); Caddy sam obnavlja sertifikate;
- služi statički frontend;
- prosleđuje `/api` aplikaciji i `/ws` kao WebSocket (nadogradnja veze);
- na mestu je gde će se kasnije prebacivati saobraćaj između instanci.

**Zašto ne API gateway:** u monolitu nema više servisa među kojima bi gateway birao. TLS i rutiranje radi proxy; provera tokena i ograničenje brzine su u aplikaciji.

### 3.3. PostgreSQL

- Čuva sve trajne podatke osim sadržaja fajlova.
- **Jedna baza**, jer outbox traži da podatak i događaj budu upisani u istoj transakciji (§5).
- **Šema po modulu:** `auth`, `users`, `guild`, `message`, `file`, `platform`. Modul čita i piše samo svoju šemu; kad se izdvoji, šema se seli u posebnu bazu bez raspetljavanja tabela.
- Potrebna je verzija 15 ili novija (`UNIQUE NULLS NOT DISTINCT`, §6.7).

### 3.4. Skladište fajlova

Sadržaj fajlova (blob-ovi) čuva se van baze, u skladištu fajlova. Aplikacija ne zna koje je skladište u pitanju: File modul ga koristi samo kroz interfejs `BlobStore` (§7.4). Poglavlje opisuje **šta** skladište mora da ume (ugovor), zatim **čime** se to ostvaruje u MVP-u.

#### Ugovor: šta svaka implementacija mora da obezbedi

| # | Sposobnost | Zašto je aplikaciji potrebna |
|---|---|---|
| U1 | **Objekti po ključu**: ravan prostor ključeva sa prefiksima (`staging/<upload_id>` za otpremanje u toku, `verify/<upload_id>` za snimak koji se proverava, `files/<sha256>` za verifikovan sadržaj) | raspored ključeva iz §7.4; za `verify/` i `files/` se nikad ne izdaje potpisan URL za upis |
| U2 | **Potpisan URL za upis**: privremen, za jedan ključ, ograničen na najavljenu veličinu | pregledač otprema direktno; aplikacija ne prenosi bajtove |
| U3 | **Potpisan URL za čitanje** sa zaglavljima koja zadaje aplikacija (`Content-Disposition`, `Content-Type`) | ključ je heš, pa ime i tip dolaze iz potpisa |
| U4 | **Atomičan upis, čitanje posle upisa**: objekat je vidljiv ceo ili nikako; `stat` odmah posle upisa vidi objekat | verifikacija ne sme da pročita poluupisan fajl |
| U5 | **Rad sa servera**: `stat`, `open` (čitanje toka), `copy`, `delete` | snimak `staging/` → `verify/`, provera heša nad snimkom, kopija `verify/` → `files/`, brisanje |
| U6 | **Istek po prefiksu**: objekti pod `staging/` i `verify/` se sami brišu posle zadatog roka (1 dan) | aplikacija nema pozadinske poslove; nezavršena otpremanja i zaostali snimci ne smeju da ostanu zauvek |
| U7 | **Poseban domen** `blob.<domen>` sa zaglavljima `X-Content-Type-Options: nosniff` i `Content-Disposition: attachment` | otpremljen HTML ili SVG ne može da izvrši skriptu u kontekstu aplikacije (XSS — Cross-Site Scripting, ubacivanje tuđe skripte u stranicu) |
| U8 | **CORS** (Cross-Origin Resource Sharing, dozvola pregledaču da sa stranice aplikacije šalje zahteve drugom domenu) za domen aplikacije | pregledač otprema direktno na `blob.<domen>` |
| U9 | **Provera zdravlja i tipizirane greške** (`StorageUnavailable`, `StorageFull`, `NotFound`) | 503/507 iz §9 ne zavise od implementacije |

U6–U8 su podešavanja skladišta, ne pozivi po zahtevu: implementacija ih postavlja metodom `provision` pri startu (idempotentno) ili ih dokumentuje kao korak instalacije. Implementacija kojoj neka sposobnost nedostaje mora je sama nadomestiti pre izbora; File modul se zbog nje ne menja.

#### Implementacije

| Implementacija | Uloga | Napomena |
|---|---|---|
| **`S3BlobStore` nad RustFS-om** | referentna za MVP | vidi niže |
| `S3BlobStore` nad drugim S3-kompatibilnim skladištem (npr. SeaweedFS, AWS S3) | zamena bez izmene koda | menjaju se adresa i ključevi pristupa; proveriti da su U6–U8 podržani |
| `InMemoryBlobStore` | testovi modula | simulira potpisane URL-ove; prolazi isti ugovorni test (§10.1) |
| druga skladišta (npr. lokalni disk iza servisa koji proverava potpis) | moguća | nova klasa koja ispunjava U1–U9; ostatak aplikacije se ne menja |

#### Referentna implementacija: RustFS (S3)

Referentna implementacija za MVP je `S3BlobStore` nad RustFS-om (odluka 56). Aplikacija pristupa skladištu isključivo kroz `BlobStore`; ugovor U1–U9 ostaje isti. Drugo S3-kompatibilno skladište može ga zameniti nakon provere tog ugovora.

**Probni projekat:** [s3-prokol-primer](https://github.com/DSRM-Sekcija-RAF/s3-prokol-primer) demonstrira direktno otpremanje i preuzimanje potpisanim URL-ovima uz RustFS, Docker, PostgreSQL i Java/Spring Boot. Potvrda otpremanja u tom primeru proverava postojanje objekta. Primer još ne implementira ceo tok iz §7.4: `staging/`, snimak `verify/`, proveru heša i veličine, deduplikaciju i oporavak. On je polazni primer integracije, a ugovorne provere U1–U9 i tok iz §7.4 ostaju obaveze implementacije MVP-a (§10.1).

| Ugovor | Kako ga ostvaruje RustFS |
|---|---|
| U1, U4, U5 | bucket sa ključevima; `PutObject` je atomičan; `HeadObject`, `GetObject`, `CopyObject`, `DeleteObject` |
| U2, U3 | S3 presigned `PUT` (sa `Content-Length`) i `GET` (sa `response-content-disposition`, `response-content-type`) |
| U6 | pravila životnog veka za `staging/` i `verify/`, sa istekom posle 1 dana; podešavanje i stvarno vreme uklanjanja proveravaju se nad izabranom verzijom RustFS-a pre pilota |
| U7 | poseban domen ispred RustFS-a; `Content-Disposition` dolazi iz potpisa, `nosniff` dodaje proxy (predlog) |
| U8 | `PutBucketCors` na bucket-u |

### 3.5. Nadzor

- Aplikacija piše logove u standardni izlaz; čitaju se kroz logove kontejnera.
- Provera zdravlja: `/actuator/health` (Spring Boot Actuator) javlja da li rade aplikacija, baza i skladište fajlova (`BlobStore.health`).
- Metrike, grafici i alarmi su posle MVP-a: za pilot je dovoljno znati da li sistem radi i šta je pošlo naopako.

---

## 4. Struktura aplikacije

### 4.1. Moduli

Svaki modul je **vlasnik** svojih podataka i pravila. Drugi ga koriste samo preko javnog API-ja ili događaja.

| Modul | Odgovornost | Šema |
|---|---|---|
| **API sloj** | REST ulaz, provera tokena, ograničenje brzine, mapiranje grešaka u HTTP | — |
| **Auth** | nalozi, prijava, JWT, sesije, opoziv | `auth` |
| **Users** | profil (ime za prikaz); jedan nalog za više zajednica | `users` |
| **Guild** | zajednice, kanali, članstvo, uloge i dozvole, pozivi | `guild` |
| **Message** | poruke, prilozi, nepročitano | `message` |
| **File** | otpremanje, preuzimanje, folderi, resursi, BlobStore | `file` |
| **Real-time** | WebSocket konekcije, pretplate, dostava događaja, prisustvo | — (stanje u memoriji) |
| **Platform** | outbox (Spring Modulith registar događaja) | `platform` |

Guild, Users i Auth su **zajednički** moduli: koriste ih i File i Message. Zato tim njihov javni API dogovara prvi.

### 4.2. Pravila granica

1. Modul zove samo **javni API** drugog modula, nikad njegove unutrašnje klase.
2. Modul čita i piše **samo svoju šemu**. Strani ključ postoji samo unutar šeme; reference preko šema su id-evi bez FK (§6.9).
3. Sinhroni poziv drugog modula samo kad je odgovor **potreban za odluku** (dozvola, validacija). Sve ostalo ide događajem.
4. Unutrašnji API prima `guild_id` i `user_id` **eksplicitno**; ne čita kontekst HTTP zahteva.
5. Greške unutrašnjih API-ja su tipizirane (`Forbidden`, `NotFound`, `Invalid`…); u HTTP kodove ih mapira samo API sloj (§9.2).
6. Slanje i izmena podataka ide kroz REST; WebSocket samo dostavlja.
7. Sadržaj fajla ide direktno između klijenta i skladišta fajlova. Skladište poznaje samo File modul, i to samo kroz `BlobStore`.

### 4.3. Graf zavisnosti

Graf poziva mora biti acikličan.

| Pozivalac | Dozvoljeni pozivi |
|---|---|
| Users | — |
| Auth | `Users.create_profile` |
| Guild | `Users.get_profiles` |
| File | `Users.get_profiles`; `Guild.resolve`, `Guild.resolve_for_write`; `Auth.lock_session_for_write` (za zaštićene upise, uključujući finalizaciju) |
| Message | `Users.get_profiles`; `Guild.resolve`, `Guild.resolve_for_write`, `Guild.get_channel`, `Guild.lock_channel_for_write`; `File.authorize_attach`, `File.describe`; `Auth.lock_session_for_write` (Auth ne zove Message ni File, pa nema ciklusa) |
| Real-time | `Auth.verify_access`, `Auth.check_session`; `Guild.resolve`, `Guild.get_channel`, `Guild.list_members`, `Guild.list_user_guilds`; `Message.last_seq` |
| API sloj | `Auth.verify_access`, `Auth.lock_session_for_write` (za upise Guild-a, §7.2); `Users.get_profiles`; `Guild.shares_guild`, `Guild.resolve`, `Guild.list_members`; `Realtime.filter_online` |

**Message → File** je jedina zavisnost između dva sadržajna modula: prilog se mora proveriti pre upisa poruke. File ne zove Message; brisanje poruka i priloga ide događajem.

**Auth → Users** postoji samo zbog registracije: Auth u istoj transakciji pravi nalog i profil (§7.1). Zavisnost ne pravi ciklus jer je Users list grafa — ne zove nijedan modul. `Users.create_profile` sme zvati samo Auth (§10.1).

**Smer grafa:** pozivalac je iznad onoga koga zove. Na vrhu je API sloj (njega ne zove nijedan modul), na dnu Users (ne zove nikoga).

**Načelo spajanja:** vlasnik podatka ne traži podatak od modula koji je iznad njega u grafu. Gde dva vlasnika ne smeju da zovu jedan drugog, spajanje radi API sloj, jer je na vrhu grafa i nijedan modul ga ne zove, pa nova zavisnost iz njega ne može zatvoriti ciklus. Tako su rešena dva toka:

- **prikaz tuđeg profila** (`GET /users/{id}`): zajedničko članstvo proverava Guild (`shares_guild`), poziva ga API sloj pre `Users.get_profiles`. Users ne proverava dozvole i ne zove Guild — poziv Users → Guild bi sa postojećim Guild → Users bio ciklus (§7.1);
- **članovi sa prisustvom** (`GET /guilds/{g}/members`): API sloj prvo poziva `Guild.resolve(user_id, g, read)`. Na `deny` vraća `403 forbidden`; samo na `allow` poziva `Guild.list_members` i `Realtime.filter_online` i spaja rezultate. Guild ne zna za Real-time — poziv Guild → Real-time bi sa postojećim Real-time → Guild bio ciklus (§7.5).

Imena autora u svojim odgovorima svaki modul i dalje dopunjuje sam (`Users.get_profiles`); API sloj spaja samo ono što vlasnici podataka ne smeju da traže jedan od drugog — dozvolu za prikaz profila i prisustvo.

**Provera acikličnosti po slojevima** (nivo 1 je vrh; svaki poziv ide strogo nadole, ka većem nivou): 1 API sloj → 2 Real-time → 3 Message → 4 File → 5 Auth, Guild → 6 Users. Nijedan modul ne zove modul istog ili manjeg nivoa, pa ciklus nije moguć.

### 4.4. Raspored koda

Spring Modulith tretira svaki paket direktno ispod osnovnog paketa aplikacije kao modul. Javni API je osnovni paket modula; podpaket `internal` je privatan.

```
app/
  auth/            ← javni API (servisi, DTO-ovi, događaji)
    internal/      ← privatno; pristup spolja obara build
  users/
  guild/
  message/
  file/
    internal/blob/ ← BlobStore interfejs; implementacije u s3/ i memory/
  realtime/
  platform/
src/main/resources/db/migration/
  auth/ users/ guild/ message/ file/ platform/   ← Flyway migracije po šemi (predlog)
```

Svaki modul ima svoje migracije; Flyway (alat za verzionisane migracije baze) ih primenjuje redom.

---

## 5. Događaji i konzistentnost

### 5.1. Zašto događaji

Message upiše poruku; Real-time treba da je pošalje povezanim članovima. Da Message direktno zove Real-time:

- Message bi zavisio od Real-time-a i od svakog sledećeg modula koji želi da zna za poruke;
- greška u dostavi mogla bi da obori upis poruke.

Sa događajem Message samo objavi `message.posted`; ko sluša, reaguje. Novi slušalac (npr. obaveštenja posle MVP-a) ne menja Message.

### 5.2. Mehanizam: Spring Modulith registar događaja

Transakcioni outbox ostvaruje **Event Publication Registry** iz Spring Modulith-a (`spring-modulith-starter-jdbc`). Ne pišemo sopstveni outbox.

```
@Transactional servis modula
  ├─ upis podataka u svoju šemu
  └─ events.publishEvent(MessagePosted(...))
        └─ registar upisuje po JEDAN red u platform.event_publication
           ZA SVAKOG slušaoca, u ISTOJ transakciji
COMMIT
  └─ posle commit-a registar poziva svakog slušaoca (@ApplicationModuleListener):
       asinhrono, u sopstvenoj transakciji
       ├─ uspeh  → red se briše (completion-mode: delete)
       └─ greška → red ostaje, status FAILED
Start aplikacije
  └─ svi nezavršeni redovi se ponovo isporučuju
```

Stanja reda: `PUBLISHED` (upisan, čeka) → `PROCESSING` (slušalac radi) → `COMPLETED` (u našoj konfiguraciji red se briše) ili `FAILED`. Pri ponovnom slanju red je `RESUBMITTED` dok ga slušalac ne preuzme. Broj pokušaja je 1 već pri upisu i raste sa svakim ponovnim slanjem.

`@ApplicationModuleListener` je `@TransactionalEventListener` koji se izvršava posle commit-a, asinhrono i u novoj transakciji. Zato:

- slanje poruke nikad ne čeka slušaoce;
- greška slušaoca ne poništava izvornu promenu;
- slušalac koji sam menja podatke ima sopstvenu transakciju.

### 5.3. Garancije konzistentnosti

| Garancija | Kako se ostvaruje |
|---|---|
| **Događaj postoji ako i samo ako je promena commit-ovana** | red u `event_publication` je deo iste transakcije; rollback briše oba |
| **Događaj se ne gubi pri padu** | nezavršen red ostaje u bazi; pri startu se ponovo isporučuje (`republish-outstanding-events-on-restart: true`). Pri startu, pre ponovnog slanja, redovi zaostali u stanju `RESUBMITTED` vraćaju se u `FAILED`, jer ih biblioteka inače preskače (§5.5) |
| **Isporuka je „bar jednom"** | posledica gornjeg: slušalac može dobiti isti događaj dva puta |
| **Slušaoci su idempotentni** | obavezno, ne opciono (vidi niže) |
| **Pad jednog slušaoca ne utiče na druge** | jedan red po slušaocu; ponavlja se samo njegov |
| **Trajno stanje ne zavisi od WebSocket-a** | dostava je slušalac kao svaki drugi; propušteno se nadoknađuje po `seq` |

**Zašto je idempotentnost obavezna u verziji 2.1.** Slušalac radi u svojoj transakciji, a oznaka završetka se upisuje posle nje. Ako aplikacija padne između, posao slušaoca je commit-ovan, a red nije završen; pri restartu se isporučuje ponovo. (Verzija 2.2 ovo spaja u istu transakciju; prelazak je planiran posle njenog izdanja, §12.)

Način idempotentnosti po slušaocu je deo kataloga (§5.7). Opšte tehnike:

- uslov po stanju: `UPDATE upload SET status = 'completed' WHERE id = :id AND status = 'verifying'`;
- `INSERT … ON CONFLICT DO NOTHING`;
- brisanje po `guild_id` / `channel_id` (ponovljeno brisanje ne briše ništa);
- na klijentu: poruka čiji `seq` ili id već postoji se ignoriše; izmena ili brisanje sa `revision` koja nije veća od poznate se ignoriše (§5.9).

**Pravilo sadržaja:** slušalac ne zove izvorni modul nazad radi dopune. Događaj nosi sve što slušaocu treba (npr. `message.posted` nosi celu poruku i priloge).

### 5.4. Tabela `platform.event_publication`

Strukturu određuje Spring Modulith 2.1 (PostgreSQL):

| Kolona | Tip | Značenje |
|---|---|---|
| `id` | `uuid` PK | id objave |
| `listener_id` | `text` | koji slušalac; jedan red po slušaocu |
| `event_type` | `text` | klasa događaja |
| `serialized_event` | `text` | sadržaj događaja kao JSON |
| `publication_date` | `timestamptz` | kada je objavljen |
| `completion_date` | `timestamptz` | kada je završen (u modu `delete` red se briše) |
| `status` | `text` | `PUBLISHED`, `PROCESSING`, `COMPLETED`, `FAILED`, `RESUBMITTED` |
| `completion_attempts` | `int` | broj pokušaja |
| `last_resubmission_date` | `timestamptz` | poslednje ponovno slanje |

- Tabelu pravi **Flyway migracija** u šemi `platform`, ne biblioteka. Tako je šema pod istom kontrolom verzija kao ostale.
- Završeni redovi se **brišu** odmah (`completion-mode: delete`), pa tabela ne raste i nema posla čišćenja. U tabeli ostaju samo nezavršeni i neuspeli događaji, pa je ona i spisak problema za istraživanje.
- Registar beleži samo `@ApplicationModuleListener` slušaoce. Obični `@EventListener` (npr. unutar modula) ne dobija red.

### 5.5. Konfiguracija

```yaml
spring:
  modulith:
    events:
      jdbc:
        schema: platform
        schema-initialization:
          enabled: false            # tabelu pravi Flyway
      completion-mode: delete       # završeni redovi se brišu
      republish-outstanding-events-on-restart: true   # podrazumevano je false
      registry-trigger-annotation: org.springframework.modulith.events.ApplicationModuleListener
```

`republish-outstanding-events-on-restart` je bezbedan jer je instanca jedna; kod više instanci bi druga instanca mogla ponovo poslati događaj koji prva još obrađuje (§13).

Pri startu, pre ponovnog slanja, redovi zaostali u stanju `RESUBMITTED` vraćaju se u `FAILED`, jer ih biblioteka inače preskače. Biblioteka pri startu svaki nezavršen red označi kao `RESUBMITTED`, a takve redove pri sledećem startu ne šalje ponovo; ako aplikacija stane pre nego što ih obradi, ostali bi neisporučeni. Korak radi Flyway skripta `afterMigrate__platform_resubmitted.sql` (`db/migration/platform`), koja se izvršava posle migracija, pre ponovnog slanja. Kao i ponovno slanje pri startu, bezbedan je samo dok je instanca jedna; kod više instanci (§13) uklanjaju se oba (odluka 62).

### 5.6. Pravila za kod

1. **Trajni događaj se objavljuje samo unutar `@Transactional` metode.** Objava van transakcije upiše red, ali se slušalac ne poziva do restarta, i greške nema; provera u §10.1.
2. Slušalac drugog modula je uvek `@ApplicationModuleListener`.
3. Slušalac je idempotentan; test dvostruke isporuke je obavezan za svaki (§10.1).
4. Slušalac ne blokira dugo i ne zove spoljne HTTP servise; jedini izuzetak su slušaoci File modula koji kroz `BlobStore` verifikuju otpremanje ili brišu objekat blob-a (§7.4).
5. **Prolazno stanje** (prisustvo) ne ide kroz registar; Real-time ga drži u memoriji.

### 5.7. Katalog događaja

Svaki događaj nosi `guild_id` kad pripada zajednici. Imena su u obliku `objekat.radnja` (u kodu: Kotlin `data class`, npr. `MessagePosted`).

| Događaj | Izvor | Sadržaj | Slušaoci i efekat | Idempotentnost |
|---|---|---|---|---|
| `session.revoked` | Auth | `sid, account_id` | Real-time: zatvara WS konekcije sesije (4006) | zatvaranje nepostojeće konekcije ne radi ništa |
| `member.joined` | Guild | `guild_id, user_id` | Real-time: dodaje u listu prisustva zajednice | skup u memoriji |
| `member.left` | Guild | `guild_id, user_id, reason ∈ {left, removed}` | Real-time: ponovo razrešava pretplate korisnika u zajednici | ponovno razrešavanje |
| `member.role_changed` | Guild | `guild_id, user_id` | Real-time: ponovo razrešava pretplate | ponovno razrešavanje |
| `channel.created` | Guild | `guild_id, channel_id, name, position` | Message: pravi `channel_state` (`last_seq = 0`) samo ako kanal još postoji; Real-time: javlja klijentima | brava kanala + `ON CONFLICT DO NOTHING`; obrisan kanal → ništa (§5.9) |
| `channel.updated` | Guild | `guild_id, channel_id, name, position` | Real-time: javlja klijentima | prikaz |
| `channel.deleted` | Guild | `guild_id, channel_id` | Message: briše poruke, priloge, `channel_state`, `read_state`; Real-time: javlja svim aktivnim članovima zajednice i odjavljuje pretplate | brisanje po `channel_id`; posle commit-a brisanja nema novih upisa za kanal (§5.9) |
| `guild.deleted` | Guild | `guild_id` | Message: briše sve po `guild_id`; File: briše sve po `guild_id` osim redova `blob`, pa čisti blob-ove bez referenci (§7.4); Real-time: zatvara pretplate | brisanje po `guild_id` |
| `message.posted` | Message | `guild_id, channel_id, message, attachments[], seq` | Real-time: dostava pretplaćenima | klijent ignoriše poznat `seq` |
| `message.edited` | Message | `guild_id, channel_id, message_id, seq, body, edited_at, revision` | Real-time: dostava | klijent primenjuje samo veću `revision` (§5.9) |
| `message.deleted` | Message | `guild_id, channel_id, message_id, seq, deleted_at, revision` | Real-time: dostava | veća `revision`; brisanje je konačno (§5.9) |
| `read_state.updated` | Message | `guild_id, user_id, channel_id, last_read_seq` | Real-time: briše oznaku u ostalim sesijama korisnika | `GREATEST` na klijentu |
| `upload.completed` | File | `upload_id, sid, expected_sha256, expected_size` (sve interno; `sid` je sesija zahteva `complete`, a heš i veličina su kopirani iz reda `upload`); objavljuje ga samo prvi uspešan `complete` (§7.4) | File (verifikacija): pravi snimak, proverava sadržaj i trenutno pravo pre finalizacije | uslov `status = 'verifying'` pod bravom reda `upload` |
| `upload.rejected` | File | `guild_id, upload_id, uploaded_by, reason` (= `failure_reason`, §7.4) | Real-time: javlja otpremaocu razlog | prikaz |
| `resource.created` | File | `guild_id, resource_id, folder_id?` | Real-time: osvežava folder | prikaz |
| `resource.deleted` | File | `guild_id, resource_id, folder_ids[], blob_sha256[]` (`blob_sha256[]` samo interno) | File (čišćenje): briše objekat i red `blob` bez referenci (§7.4); Real-time: osvežava foldere | čišćenje pod bravom reda `blob`; ponovljeno ne briše ništa |
| `folder.changed` | File | `guild_id, folder_id` | Real-time: osvežava folder (dodavanje/uklanjanje stavke, pravljenje, preimenovanje, brisanje) | prikaz |

Real-time slušaoci dostavljaju samo trenutno povezanim konekcijama. Ponovna isporuka posle restarta stiže konekcijama koje su se u međuvremenu povezale; klijent je ignoriše ili prikaže isto stanje.

Novi događaj = nov red u ovoj tabeli.

### 5.8. Evolucija događaja

- Izvor sme da **dodaje** polja; slušalac ignoriše nepoznata polja.
- Uklanjanje ili preimenovanje polja traži novu vrstu (`message.posted.v2`) i period u kome se objavljuju obe.
- Pri izmeni klase događaja treba proveriti da se nezavršeni redovi u `event_publication` (stari JSON) i dalje mogu deserijalizovati.

### 5.9. Redosled različitih događaja

Registar garantuje isporuku „bar jednom", ali **ne i redosled između različitih događaja**. Slušaoci rade asinhrono na više niti; neuspeo događaj se ponavlja tek pri restartu, posle novijih; pri restartu se nezavršeni redovi šalju bez garantovanog redosleda. Zato nijedan slušalac ni klijent ne pretpostavlja da `channel.created` stiže pre `channel.deleted`, ni da starija izmena stiže pre novije.

Pretpostavku o redosledu zamenjuju tri pravila:

| Pravilo | Gde važi | Šta garantuje |
|---|---|---|
| **P1. Brava na izvoru istine** | svaki upis u Message koji se odnosi na kanal; slušalac `channel.created` | upis u svojoj transakciji zaključava red `guild.channel` sa `FOR KEY SHARE` (`Guild.lock_channel_for_write`, §7.2). Brisanje kanala čeka da se takvi upisi završe; posle commit-a brisanja brava ne nalazi red i upis se odbija. Posle `channel.deleted` zato ne može nastati nov red za taj kanal |
| **P2. Monotona revizija** | stanje poruke kod klijenta | svaka izmena i brisanje uvećava `message.revision` pod bravom reda (§7.3); klijent primenjuje samo događaj sa većom revizijom; brisanje je konačno |
| **P3. Provera trenutnog stanja pre slanja** | Real-time dostava | neposredno pre predaje transportu proverava se da kanal postoji i da primalac ima pravo (§7.5); okvir za obrisan kanal se odbacuje. Izuzetak je `channel.deleted`: za njega se proverava samo `read` primaoca u zajednici, jer kanal po definiciji više ne postoji |

P1 je isti obrazac kao zaključavanje člana (§7.2, odluka 44): odluka se donosi nad redom koji je zaključan do commit-a, a ne nad rezultatom ranije provere.

#### Slučaj 1: `channel.created` se obrađuje posle brisanja kanala

**Uzrok:** slušalac `channel.created` u Message-u padne i ponovi se tek pri restartu, a kanal je u međuvremenu obrisan i `channel.deleted` obrađen; ili dve niti obrađuju oba događaja istovremeno.

| Ko | Ponašanje |
|---|---|
| Message | slušalac u svojoj transakciji zove `Guild.lock_channel_for_write(channel_id)`. `NotFound` → ne upisuje ništa i završava se uspešno (red objave se briše, nema ponavljanja). Kanal postoji → `INSERT channel_state … ON CONFLICT DO NOTHING`; brisanje koje počne u tom trenutku čeka commit, a njegov `channel.deleted` (nastaje tek posle commit-a brisanja) briše i ovaj red |
| Real-time | `channel.created` i `channel.deleted` idu konekcijama svih aktivnih članova zajednice (§7.5), pa i članu koji kanal nikad nije otvorio. Okvir `channel.created` prolazi P3. Konekcija šalje okvire redom iz bafera: ako je `channel.deleted` već u baferu, brisanje je commit-ovano, pa kasniji `channel.created` ne prolazi proveru. Ako je `channel.created` poslat ranije, `channel.deleted` stiže posle njega i klijent završava u ispravnom stanju |
| klijent | posle ponovnog povezivanja ili `resync` lista kanala se učitava iz REST-a (`GET /guilds/{g}/channels`), koji je izvor istine |

Isto važi za `channel.created` posle `guild.deleted`: brisanje zajednice briše i redove kanala, pa brava ne nalazi red.

**Sprečeno:** zaostao `channel_state` bez kanala, ponovno pojavljivanje obrisanog kanala u interfejsu i obrisan kanal koji ostaje u listi člana koji ga nije otvorio.

#### Slučaj 2: kanal se obriše između provere pristupa i upisa poruke

**Uzrok:** rana provera (`Guild.get_channel`, `Guild.resolve`) prođe, a brisanje kanala se commit-uje pre upisa poruke. Bez brave bi upsert `channel_state` ponovo napravio stanje kanala (ako je `channel.deleted` već obrađen), ili bi poruka nastala posle brisanja i `message.posted` bio objavljen za nepostojeći kanal.

**Ponašanje** (§7.3): u transakciji slanja, posle `Auth.lock_session_for_write` i `Guild.resolve_for_write`, a pre dodele `seq`-a, servis zove `Guild.lock_channel_for_write(channel_id)`.

| Redosled | Ishod |
|---|---|
| brisanje commit-ovano pre brave | `NotFound` → rollback; `404 channel_not_found`; nema `seq`-a, poruke ni događaja |
| brava uzeta pre brisanja | brisanje čeka commit poruke. Poruka dobija `201`, a `channel.deleted` je zatim briše sa ostalim podacima kanala. `message.posted` se dostavlja samo konekcijama kod kojih P3 prođe pre commit-a brisanja |

Istu bravu uzimaju izmena i brisanje poruke i `PUT /channels/{c}/read`. Posledica: **posle commit-a brisanja kanala nijedan upis u Message za taj kanal ne može da uspe**, pa slušalac `channel.deleted` briše konačan skup redova, a ponovljeno brisanje ostaje idempotentno.

#### Slučaj 3: starija izmena poruke stiže posle novije izmene ili brisanja

**Uzrok:** dve izmene iste poruke objavljuju dva događaja; niti izvršioca ili ponovna isporuka posle restarta mogu ih dostaviti obrnutim redom. Isto važi za par `message.edited` i `message.deleted`, i za zakasneli događaj koji stiže posle REST nadoknade koja već nosi novije stanje.

| Ko | Ponašanje |
|---|---|
| server | izmena i brisanje menjaju red `message` jednim uslovnim `UPDATE`-om koji uvećava `revision` (§7.3). Red je zaključan do commit-a, pa revizije rastu redom commit-a. Izmena obrisane poruke ne prolazi (`deleted_at IS NULL` u uslovu) → `409 message_deleted`; baza nikad ne vraća tekst obrisane poruke |
| događaji i REST | `message.posted` nosi poruku sa `revision = 0`; `message.edited` i `message.deleted` nose `seq` i novu `revision`; istorija iz REST-a nosi `revision` za svaku poruku |
| klijent | za svaku poruku pamti najveću poznatu `revision`. Događaj ili REST odgovor sa `revision` manjom ili jednakom poznatoj se ignoriše. Stanje `deleted` je konačno: posle njega se izmena ne primenjuje. Događaj za poruku koju klijent ne zna pokreće nadoknadu po `seq` (§7.3); kasniji `message.posted` sa manjom revizijom ne prepisuje novije stanje |

**Sprečeno:** vraćanje starijeg teksta i ponovno pojavljivanje teksta obrisane poruke. Revizija ne nadoknađuje propuštene izmene starijih poruka; to ostaje ograničenje iz §11.

**Odbačene alternative:** tabela obrisanih kanala (tombstone) u Message-u — dupli izvor istine, raste zauvek i ne pokriva upis u toku; provera postojanja kanala bez brave — ostavlja prozor između provere i commit-a; jedan izvršilac radi redosleda — ne pomaže kod ponavljanja posle restarta; poređenje `edited_at` — `now()` je vreme početka transakcije, pa ne prati redosled commit-a; brojač izmena po kanalu — serijalizuje sve izmene u kanalu, ostaje za posle MVP-a (§11).

---

## 6. Model podataka

### 6.1. Pregled

20 tabela u 6 šema. Strani ključ postoji samo unutar šeme; veze preko šema su id-evi bez FK (§6.9).

| Šema | Tabele |
|---|---|
| `auth` | `account`, `session` |
| `users` | `profile` |
| `guild` | `guild`, `member`, `role`, `member_role`, `channel`, `invite` |
| `message` | `channel_state`, `message`, `attachment`, `read_state` |
| `file` | `folder`, `folder_item`, `resource`, `resource_version`, `blob`, `upload` |
| `platform` | `event_publication` (§5.4) |

Šeme `voice` i `notification` se ne prave u MVP-u.

```
auth.account ──< session                      users.profile (user_id = account.id)

guild ─┬─< member ─< member_role >─ role ─┐
       ├─< role ─────────────────────────┘
       ├─< channel ┄┄┄> message.channel_state ─┬─< message ─< attachment ┄┄> file.resource
       └─< invite                              └─< read_state

file.folder ─< folder_item >─ resource ─< resource_version >─ blob
   └─< folder (podfolder)      └── current_version_id ──┘
   └┄┄ upload (cilj; veza po id-ju bez FK, odluka 51)
```

Puna linija je FK unutar šeme; `┄┄>` je veza po id-ju preko granice šeme, a `┄┄` veza po id-ju bez FK unutar šeme (`upload.target_folder_id`, odluka 51).

### 6.2. Opšta pravila

| Pravilo | Zašto |
|---|---|
| **PostgreSQL, jedna baza, šema po modulu** | transakcije i proverena pouzdanost u jednom alatu; jedna baza zbog outbox-a; šema po modulu zbog kasnijeg izdvajanja |
| **Modul čita i piše samo svoju šemu** | inače bi izmena tabele jednog modula kvarila drugi |
| **FK samo unutar šeme** | FK preko šema bi zalepio module i blokirao brisanje; po izdvajanju u drugu bazu ionako ne može postojati |
| **`id uuid`, UUIDv7, pravi ga aplikacija** | aplikacija zna id pre upisa (može ga staviti u događaj); id se ne sudara pri spajanju ili izdvajanju baza; v7 počinje vremenom, pa novi redovi idu na kraj indeksa |
| **`guild_id` na svakoj tabeli zajednice, i na podređenim** | korisnik je u više zajednica; svaki upit filtrira po zajednici bez spajanja; brisanje zajednice u drugom modulu je jedan upit |
| **`created_at` na svim tabelama, `updated_at` gde se red menja** | redosled, otklanjanje grešaka; u tabelama ispod se ne navode |
| **Vreme kao `timestamptz`, u UTC** | prikaz u lokalnom vremenu radi klijent |
| **Nabrajanja kao `text` + `CHECK`** | nova vrednost je jedna izmena ograničenja; PostgreSQL `enum` se teže menja |
| **Tajne samo kao heš** | curenje baze ne daje lozinke ni tokene |
| **Ime za prikaz samo u `users.profile`** | promena imena menja jedan red, ne hiljade poruka |
| **MVP polazi od zajedničkog modela** | imena, tipovi i ključevi su zajednički ugovor; obrazložene promene prate postupak usvajanja i usaglašavanja dokumentacije (§13) |
| **Brisanje je trajno; bez `deleted_at` i `version`** | nema korpe; istovremene izmene istog reda su retke. **Izuzetak:** `message` ima `deleted_at`, `deleted_by` i `revision` (§6.6) |

### 6.3. Šema `auth`: nalozi i sesije

Auth je jedini modul koji zna lozinke i tokene; zato je mali i odvojen od profila.

#### `auth.account` — nalog za prijavu

Jedan red po osobi koja se prijavljuje. Odvojen je od profila jer sadrži tajne: kod koji prikazuje imena nikad ne dodiruje heš lozinke.

| Kolona | Tip | Zašto |
|---|---|---|
| `id` | `uuid` PK | id korisnika u celom sistemu; isti je `users.profile.user_id`, `guild.member.user_id`, `message.author_id` |
| `email` | `text`, jedinstven bez obzira na velika i mala slova | prijava; jedinstven indeks nad `lower(email)` sprečava da `Ana@x.rs` i `ana@x.rs` budu dva naloga |
| `password_hash` | `text` | Argon2id heš (spor algoritam za lozinke); nikad sama lozinka |
| `status` | `text`: `active`, `disabled` | blokada bez brisanja; poruke i materijali zadržavaju autora |
| `last_login_at` | `timestamptz` | aktivnost, otklanjanje problema |

#### `auth.session` — prijava na jednom uređaju

Jedan red po prijavi na uređaju. JWT (JSON Web Token, potpisan token koji nosi identitet) se ne može povući pre isteka, pa traje kratko (15 min). Dugotrajnu prijavu daje refresh token, koji se može opozvati jer je u bazi.

| Kolona | Tip | Zašto |
|---|---|---|
| `id` | `uuid` PK | nosi ga JWT kao `sid` |
| `account_id` | `uuid` FK → `account` | čija je sesija; jedan nalog, više uređaja |
| `refresh_token_hash` | `bytea` UK | SHA-256 refresh tokena (32 bajta). Brz heš je dovoljan, jer je token slučajan i dug (256 bita) |
| `expires_at` | `timestamptz` | apsolutni rok sesije (7 dana od poslednje obnove) |
| `revoked_at` | `timestamptz` | odjava ili opoziv; prazno znači važi. Red se ne briše, da se vidi šta se desilo |

### 6.4. Šema `users`: profil

#### `users.profile` — kako korisnika vide drugi

Javni podaci, isti u svim zajednicama. Posle MVP-a dobija sliku, opis i korisničko ime, a Auth ostaje nepromenjen.

| Kolona | Tip | Zašto |
|---|---|---|
| `user_id` | `uuid` PK, isti id kao `auth.account.id` | veza jedan prema jedan istim ključem; bez FK jer je `account` u drugoj šemi. Nastaje pri registraciji, u istoj transakciji |
| `display_name` | `text` | ime uz poruke i materijale; postoji samo ovde |

### 6.5. Šema `guild`: zajednice, članstvo, uloge, kanali, pozivi

#### `guild.guild` — zajednica

| Kolona | Tip | Zašto |
|---|---|---|
| `id` | `uuid` PK | ovo je `guild_id` u svim tabelama zajednice |
| `name` | `text` | obrađeni naziv zajednice, 1–80 Unicode kodnih tačaka u obliku NFC |
| `owner_id` | `uuid`, ref `users.profile` | tačno jedan vlasnik koga niko ne može ukloniti; uloga „Vlasnik" mu daje dozvole |

**Naziv zajednice** (odluka 63). Pre uklanjanja spoljnih razmaka odbiti kontrolne znakove (kategorija `Cc`), prelome reda (uključujući U+2028 i U+2029) i znakove sa svojstvom `Bidi_Control`, čak i na krajevima. Zatim ukloniti spoljne razmake, normalizovati u Unicode NFC i proveriti da je ostalo 1–80 Unicode kodnih tačaka. Unutrašnji razmaci, dijakritika, ćirilica i emoji su dozvoljeni. Sačuvati obrađeni naziv.

#### `guild.member` — članstvo

| Kolona | Tip | Zašto |
|---|---|---|
| `guild_id` | `uuid` PK, FK → `guild` | složeni ključ: korisnik je član iste zajednice najviše jednom |
| `user_id` | `uuid` PK, ref `users.profile` | |
| `status` | `text`: `active`, `left` | otišao ili uklonjen član ostaje kao red; poruke zadržavaju autora, a ponovni ulazak vraća `active` |
| `joined_at` | `timestamptz` | redosled u listi članova |

Indeks na `user_id` za upit „moje zajednice" (ključ počinje sa `guild_id`, pa mu ne pomaže).

#### `guild.role` — uloga

Imenovan skup dozvola. Svaka zajednica pri pravljenju dobija tri uloge: Vlasnik, Administrator, Član; kroz aplikaciju se ne menjaju. Tabela (umesto kolone `member.role`) postoji jer posle MVP-a dolaze prilagođene uloge i više uloga po članu, bez izmene šeme.

| Kolona | Tip | Zašto |
|---|---|---|
| `id` | `uuid` PK | |
| `guild_id` | `uuid` FK → `guild` | uloge su po zajednici |
| `name` | `text`, UK (`guild_id`, `name`) | bez dve uloge istog imena |
| `permissions` | `bigint` | bitmaska dozvola (§7.2); dozvole člana su ILI njegovih uloga |
| `is_default` | `boolean` | uloga koju dobija nov član (Član) |

#### `guild.member_role` — uloga člana

| Kolona | Tip | Zašto |
|---|---|---|
| `guild_id` | `uuid` PK | sa `user_id` je FK ka `member`: uloga se dodeljuje samo članu |
| `user_id` | `uuid` PK | |
| `role_id` | `uuid` PK | |

FK (`guild_id`, `user_id`) → `member` i (`guild_id`, `role_id`) → `role` (uz `UNIQUE (guild_id, id)` na `role`) sprečavaju dodelu uloge iz druge zajednice. U MVP-u član ima tačno jednu ulogu; tabela je već oblika za više.

#### `guild.channel` — kanal

Kanal je u Guild-u, a ne u Message-u, jer je deo strukture zajednice, kao uloge. Brojač poruka drži Message u `channel_state`.

| Kolona | Tip | Zašto |
|---|---|---|
| `id` | `uuid` PK | isti id je `message.channel_state.channel_id` |
| `guild_id` | `uuid` FK → `guild` | |
| `type` | `text`, u MVP-u samo `text` | kasnije `announcement`, `voice` bez izmene tabele |
| `name` | `text` | naziv; duplo ime je dozvoljeno |
| `position` | `int` | redosled u listi koji određuje administrator |

#### `guild.invite` — pozivni link

| Kolona | Tip | Zašto |
|---|---|---|
| `code` | `text` PK | kratak, nepredvidiv kod iz linka; poziv se uvek traži po kodu |
| `guild_id` | `uuid` FK → `guild` | |
| `created_by` | `uuid`, ref `users.profile` | odakle je neko ušao |
| `expires_at` | `timestamptz` | prazno = bez roka |
| `revoked_at` | `timestamptz` | poništavanje procurelog linka |

### 6.6. Šema `message`: poruke, prilozi, nepročitano

#### `message.channel_state` — stanje kanala za poruke

Jedan red po kanalu sa rednim brojem poslednje poruke. Odvojen od `guild.channel` jer Message ne sme da piše u tuđu šemu, a red se menja pri svakoj poruci (zaključavao bi red koji čita Guild).

| Kolona | Tip | Zašto |
|---|---|---|
| `channel_id` | `uuid` PK, ref `guild.channel` | |
| `guild_id` | `uuid` | pravilo `guild_id` |
| `last_seq` | `bigint` | redni broj poslednje poruke; uvećava se u transakciji upisa poruke |
| `last_message_at` | `timestamptz` | sortiranje kanala po aktivnosti |

Red nastaje na događaj `channel.created` (`last_seq = 0`) ili pri prvom slanju (upsert, §7.3). Oba upisa drže bravu reda `guild.channel` (§7.2), pa red ne može nastati posle brisanja kanala, bez obzira na redosled događaja (§5.9).

#### `message.message` — poruka

| Kolona | Tip | Zašto |
|---|---|---|
| `id` | `uuid` PK | UUIDv7, pravi ga server |
| `channel_id` | `uuid` FK → `channel_state` | FK na tabelu iste šeme |
| `guild_id` | `uuid` | provera i brisanje po zajednici |
| `seq` | `bigint`, UK (`channel_id`, `seq`) | redni broj u kanalu bez rupa; istorija i nadoknada se čitaju po njemu. Vreme nije jedinstveno, a satovi nisu tačni |
| `author_id` | `uuid`, ref `users.profile` | ime se dobija iz profila |
| `client_id` | `uuid`, UK (`author_id`, `client_id`) | zaštita od dupliranja: ponovljeno slanje sa istim `client_id` vraća postojeću poruku |
| `body` | `text` | tekst; prazan posle brisanja |
| `edited_at` | `timestamptz` | oznaka „izmenjeno" |
| `deleted_at` | `timestamptz` | kada je obrisana |
| `deleted_by` | `uuid`, ref `users.profile` | razlikuje brisanje od strane autora i moderatora |
| `revision` | `bigint`, podrazumevano 0 | raste za 1 pri svakoj izmeni i brisanju, pod bravom reda; klijent po njoj odbacuje zakasneli događaj (§5.9). Nije optimističko zaključavanje: zahtev se ne odbija zbog nje |

**Zašto obrisana poruka ostaje kao red:** brisanje reda bi napravilo rupu u `seq`, a klijent bi mislio da mu nešto fali. Briše se tekst (`body = ''`), red ostaje kao „poruka je obrisana". Tekst se ne može vratiti.

#### `message.attachment` — prilog

Prilog je samo veza ka resursu, ne kopija fajla. Isti materijal može biti u folderu i u više poruka, a postoji jednom.

| Kolona | Tip | Zašto |
|---|---|---|
| `message_id` | `uuid` PK, FK → `message` | prilog ne postoji bez poruke |
| `position` | `smallint` PK | redosled priloga u poruci |
| `guild_id` | `uuid` | pravilo `guild_id` |
| `resource_id` | `uuid`, ref `file.resource` | koji materijal; indeks za „gde je materijal pomenut" |
| `version_id` | `uuid`, ref `file.resource_version` | koja tačno verzija; posle MVP-a stara poruka i dalje pokazuje poslati sadržaj |

Ako je materijal obrisan, File pri čitanju vraća oznaku `Deleted`, a poruka prikazuje „materijal je obrisan".

#### `message.read_state` — dokle je korisnik pročitao

| Kolona | Tip | Zašto |
|---|---|---|
| `user_id` | `uuid` PK, ref `users.profile` | |
| `channel_id` | `uuid` PK, FK → `channel_state` | |
| `guild_id` | `uuid` | nepročitano u zajednici bez spajanja |
| `last_read_seq` | `bigint`, `CHECK (last_read_seq >= 0)` | redni broj poslednje pročitane poruke; nikad veći od `channel_state.last_seq` (§7.3, §6.13) |

Kanal je nepročitan kad je `channel_state.last_seq > read_state.last_read_seq`; bez reda važi `last_read_seq = 0`. Jedan broj po članu po kanalu umesto reda po poruci (30 članova × 10.000 poruka = 300.000 redova). Tačan broj nepročitanih nije u MVP-u (obrisane poruke bi ga kvarile).

### 6.7. Šema `file`: folderi, resursi, sadržaj, otpremanje

Šema razdvaja četiri pojma koja se lako pomešaju:

| Pojam | Tabela | Pitanje |
|---|---|---|
| gde se vidi | `folder`, `folder_item` | u kom folderu je? |
| šta je | `resource` | kako se zove, koja je tekuća verzija? |
| koja verzija | `resource_version` | ko je otpremio, koji tip, koje ime? |
| bajtovi | `blob` | pod kojim ključem je u skladištu i koliki je? |
| otpremanje u toku | `upload` | šta je dozvoljeno otpremiti i da li je završeno? |

#### `file.folder` — folder

Stablo foldera kao lista susedstva: svaki folder pamti roditelja; putanja se dobija rekurzivnim upitom.

| Kolona | Tip | Zašto |
|---|---|---|
| `id` | `uuid` PK | |
| `guild_id` | `uuid` | folderi na vrhu: `guild_id = ? AND parent_id IS NULL` |
| `parent_id` | `uuid`, prazno na vrhu; FK (`guild_id`, `parent_id`) → `folder` (`guild_id`, `id`), uz `UNIQUE (guild_id, id)` na `folder` | roditelj je iz iste zajednice (§6.13); premeštanje je izmena jednog polja (uz proveru da folder ne postane sopstveni potomak) |
| `name` | `text`, `UNIQUE NULLS NOT DISTINCT (guild_id, parent_id, name)` | bez dva foldera istog imena u istom roditelju, i na vrhu gde je `parent_id` prazan |
| `created_by` | `uuid`, ref `users.profile` | |

Folder se briše samo kad je prazan, da se jednim klikom ne obriše ceo semestar materijala.

#### `file.folder_item` — materijal u folderu

Posebna tabela umesto kolone `folder_id` na resursu: isti resurs može biti u više foldera, a fajl poslat samo u razgovoru nije ni u jednom.

| Kolona | Tip | Zašto |
|---|---|---|
| `folder_id` | `uuid` PK; FK (`guild_id`, `folder_id`) → `folder` (`guild_id`, `id`) | |
| `resource_id` | `uuid` PK; FK (`guild_id`, `resource_id`) → `resource` (`guild_id`, `id`), uz `UNIQUE (guild_id, id)` na `resource` | resurs je u istom folderu najviše jednom |
| `guild_id` | `uuid` | deo oba FK-a: folder i resurs su iz iste zajednice (§6.13) |
| `added_by` | `uuid`, ref `users.profile` | ne mora biti onaj ko je otpremio |
| `added_at` | `timestamptz` | redosled „najnovije" |

#### `file.resource` — materijal

Svaki fajl u sistemu je resurs, i u folderu i u razgovoru. Odvojen od verzije: ime i mesto su jedno, sadržaj drugo.

| Kolona | Tip | Zašto |
|---|---|---|
| `id` | `uuid` PK | jednak `upload.id` iz kog je nastao |
| `guild_id` | `uuid` | pristup ima samo član zajednice |
| `name` | `text` | prikazano ime; preimenovanje ne dira verzije |
| `current_version_id` | `uuid`; FK (`id`, `current_version_id`) → `resource_version` (`resource_id`, `id`), `DEFERRABLE INITIALLY DEFERRED`, uz `UNIQUE (resource_id, id)` na `resource_version` | prečica do tekuće verzije, koja mora biti verzija ovog resursa (§6.13). Tabele pokazuju jedna na drugu, pa se FK proverava na kraju transakcije |
| `created_by` | `uuid`, ref `users.profile` | |

#### `file.resource_version` — verzija

U MVP-u svaki resurs ima tačno jednu verziju (`number = 1`). Tabela postoji jer bi kasnije uvođenje verzija zahtevalo preuređenje tabele i svih priloga.

| Kolona | Tip | Zašto |
|---|---|---|
| `id` | `uuid` PK | na njega pokazuje `attachment.version_id` |
| `resource_id` | `uuid` FK → `resource` | |
| `guild_id` | `uuid` | |
| `number` | `int`, UK (`resource_id`, `number`) | |
| `blob_sha256` | `bytea` FK → `blob` | koji sadržaj; više verzija ili resursa može deliti blob |
| `size_bytes` | `bigint` | prikaz bez spajanja sa `blob` |
| `mime_type` | `text` | ispravno zaglavlje pri preuzimanju |
| `original_name` | `text` | ime pri preuzimanju |
| `uploaded_by` | `uuid`, ref `users.profile` | |

#### `file.blob` — sadržaj u skladištu fajlova

Jedan red po jedinstvenom sadržaju; ključ je SHA-256. Isti PDF otpremljen deset puta zauzima mesto jednom. Nema `guild_id`: do sadržaja se uvek dolazi preko resursa i verzije, koji imaju proveru prava.

| Kolona | Tip | Zašto |
|---|---|---|
| `sha256` | `bytea` PK | otisak sadržaja |
| `size_bytes` | `bigint` | zbir daje zauzeće skladišta |
| `storage_key` | `text` | `files/<sha256>`; ključ u `BlobStore`-u, isti za svaku implementaciju. Posebna kolona dozvoljava promenu rasporeda bez preimenovanja objekata |

#### `file.upload` — otpremanje u toku

Beleži da je korisnik dobio dozvolu za otpremanje pre nego što fajl stigne: šta je obećano, kuda ide i dokle važi.

| Kolona | Tip | Zašto |
|---|---|---|
| `id` | `uuid` PK | postaje `resource.id` |
| `guild_id` | `uuid` | |
| `uploaded_by` | `uuid`, ref `users.profile` | samo on može da završi otpremanje |
| `expected_sha256` | `bytea` | najavljeni heš; poredi se sa stvarnim |
| `expected_size` | `bigint` | ograničenje veličine pre prenosa i poređenje posle |
| `file_name` | `text` | postaje `resource.name` i `original_name` |
| `mime_type` | `text`, `NOT NULL` | tip iz početnog zahteva; čuva se za izdavanje/obnovu potpisanog URL-a i postaje `resource_version.mime_type`. Metapodatak klijenta, ne dokaz stvarnog tipa sadržaja |
| `target_folder_id` | `uuid`, **nullable**, bez FK | prazno = prilog u razgovoru, resurs bez `folder_item`. FK bi sprečio brisanje svakog foldera koji je ikad bio cilj otpremanja (redovi `upload` se ne brišu), pa ishod `target_folder_missing` (§7.4) ne bi bio moguć. Postojanje foldera i njegovu zajednicu File proverava na početku otpremanja i pri finalizaciji; trajnu vezu čuva složen FK u `folder_item` (§6.13). Odluka 51. |
| `status` | `text`: `pending`, `verifying`, `completed`, `expired` | `expired` pokriva i istek i neuspelu verifikaciju; razlog je u `failure_reason`. Prelazi su u §7.4; status se menja samo uslovnim `UPDATE`-om iz očekivanog stanja |
| `failure_reason` | `text` + `CHECK`: `deadline_exceeded`, `size_mismatch`, `hash_mismatch`, `content_missing`, `access_revoked`, `target_folder_missing` | razlog koji korisnik dobija kroz status otpremanja; `CHECK ((status = 'expired') = (failure_reason IS NOT NULL))` |
| `expires_at` | `timestamptz` | rok za `complete` (1 h); posle prelaska u `verifying` se ne primenjuje |

### 6.8. Šema `platform`

Samo `event_publication` (§5.4). Tabele `job`, `scheduler_lock` i `system_setting` iz punog modela nisu potrebne dok je instanca jedna i nema pozadinskih poslova.

### 6.9. Veze preko granica šema

Između šema nema FK; veza je `uuid` kolona sa istim id-jem. Cena: baza ne garantuje da id postoji, pa doslednost održava aplikacija.

| Kolona | Pokazuje na | Šta ako cilj nestane |
|---|---|---|
| `users.profile.user_id` | `auth.account.id` | nalog se ne briše, samo blokira |
| `guild.*.owner_id`, `member.user_id`, `invite.created_by` | `users.profile` | korisnik se ne briše; članstvo prelazi u `left` |
| `message.channel_state.channel_id` | `guild.channel` | `channel.deleted` → Message briše sve podatke kanala |
| `message.author_id`, `deleted_by`, `read_state.user_id` | `users.profile` | poruka ostaje; autor se prikazuje kao bivši član |
| `message.attachment.resource_id`, `version_id` | `file.resource`, `file.resource_version` | prikaz „materijal je obrisan" |
| `file.*.created_by`, `added_by`, `uploaded_by` | `users.profile` | ostaje; prikaz „bivši član" |
| `guild_id` u `message` i `file` | `guild.guild` | `guild.deleted` → Message i File brišu sve po `guild_id`; redovi `blob` ostaju do čišćenja (§7.4) |

### 6.10. Upisi po tokovima

Korak sa „transakcija" je sve-ili-ništa.

**Registracija i prva zajednica**

| Korak | Tabele |
|---|---|
| registracija (transakcija) | `auth.account`, `users.profile` (isti id) |
| prijava | `auth.session`; JWT se ne upisuje |
| nova zajednica (transakcija) | `guild.guild`, tri reda `guild.role`, `guild.member` i `guild.member_role` (Vlasnik), `guild.channel` „opšte", `platform.event_publication` (`channel.created`) |
| slušalac `channel.created` | `message.channel_state` (`last_seq = 0`) |
| pozivni link | `guild.invite` |
| ulazak preko linka (transakcija) | `guild.member`, `guild.member_role` (uloga sa `is_default`), `event_publication` (`member.joined`); ponovljen ulazak aktivnog člana ne upisuje ništa |

**Poruka sa prilogom**

| Korak | Tabele |
|---|---|
| zahtev za otpremanje | `file.upload` (`pending`, bez `target_folder_id`) |
| pregledač otprema u skladište fajlova | ništa u bazi |
| `complete` (transakcija, samo prvi uspešan poziv) | `upload.status = verifying`, `event_publication` (`upload.completed`) |
| snimak za verifikaciju | ništa u bazi; `verify/<upload_id>` u skladištu |
| finalizacija (transakcija) | `file.blob` (upis ili brava postojećeg reda, `ON CONFLICT DO UPDATE`), `resource`, `resource_version`, `current_version_id`, `upload.status = completed`, `event_publication` (`resource.created`) |
| neuspela verifikacija (transakcija) | `upload.status = expired`, `failure_reason`, `event_publication` (`upload.rejected`) |
| slanje poruke (transakcija) | `channel_state.last_seq + 1`, `message`, `attachment`, `event_publication` (`message.posted`) |
| Real-time dostavi | red `event_publication` se briše |
| primalac otvori kanal | `read_state.last_read_seq` |

**Postojeći fajl u folder**

| Korak | Tabele |
|---|---|
| „dodaj u folder" (transakcija) | `file.folder_item`, `event_publication` (`folder.changed`). Fajl se ne kopira ni u bazi ni u skladištu |

### 6.11. Glavni upiti i indeksi

| Upit | Kako | Indeks |
|---|---|---|
| moje zajednice | `member` gde `user_id = ?` i `status = 'active'` | (`user_id`) |
| sme li član | `member` + `member_role` → `role.permissions` | PK `member`, PK `member_role` |
| kanali sa nepročitanim | `channel_state` ⟕ `read_state` po korisniku i zajednici | PK obe |
| istorija kanala | `channel_id = ? AND seq < ? ORDER BY seq DESC LIMIT 50` | UK (`channel_id`, `seq`) |
| propušteno posle prekida | `channel_id = ? AND seq > ?` | isti |
| sadržaj foldera | podfolderi po `parent_id`; `folder_item` → `resource` → tekuća verzija | (`guild_id`, `parent_id`), PK `folder_item` |
| gde je materijal pomenut | `attachment` gde `resource_id = ?` | (`resource_id`) |
| brisanje po zajednici | `DELETE … WHERE guild_id = ?` | (`guild_id`) na velikim tabelama |
| reference na blob | `resource_version` gde `blob_sha256 = ?` | (`blob_sha256`) |

### 6.12. Odbačene alternative

| Jednostavnije rešenje | Zašto nije izabrano |
|---|---|
| jedna zajednica, bez `guild_id` | korisnik je u više zajednica; kasnije dodavanje menja svaku tabelu i upit |
| `member.role` kao tekst | prilagođene uloge i više uloga po članu bi tražili izmenu tabele |
| jedna tabela za fajl (bez verzija i blob-a) | verzije bi tražile preuređenje; isti sadržaj bi se čuvao više puta |
| `folder_id` na resursu | materijal ne bi mogao biti na dva mesta; fajl iz razgovora bi morao imati folder |
| redni broj iz globalne sekvence ili po vremenu | rupe po kanalu; vreme nije jedinstveno |
| brojač poruka u `guild.channel` | Message bi pisao u tuđu šemu; svaka poruka bi zaključavala red koji čita Guild |
| „pročitano" kao red po poruci | stotine hiljada redova umesto jednog broja |
| prilog sa kopijom imena i veličine | duplira podatke File-a; preimenovanje ne bi bilo vidljivo |
| ime autora u poruci | promena imena menja hiljade redova |
| sesija samo u bazi, bez JWT-a | potpis se ne bi mogao proveriti bez baze; menja oblik `session` iz punog modela |
| `bigint` id iz baze | klijent i događaj ne znaju id unapred; sudari pri spajanju baza |
| FK između šema | moduli bi se blokirali i ne bi mogli da se izdvoje |

### 6.13. Pravila ispravnosti podataka

Pravila koja tip kolone ne izražava. Provera u aplikaciji daje jasnu grešku; ograničenje baze važi i kad kod pogreši ili se zahtevi preklope, jer ispravnost podataka čuva PostgreSQL (§2.3).

| Pravilo | Provera u aplikaciji | Ograničenje baze | Ishod neuspeha |
|---|---|---|---|
| folder i roditelj su iz iste zajednice | pravljenje (`POST /guilds/{g}/folders`) traži roditelja u zajednici iz putanje, a premeštanje (`PATCH /folders/{f}`) u zajednici foldera koji se premešta, a ne iz tvrdnje klijenta (§7.2, §7.4) | `UNIQUE (guild_id, id)` na `folder`; FK (`guild_id`, `parent_id`) → `folder` (`guild_id`, `id`) | 404 `folder_not_found`, bez izmene |
| folder i dodati resurs su iz iste zajednice | `PUT /folders/{f}/items/{resource}` traži resurs u zajednici foldera; otpremanje traži `target_folder_id` u zajednici otpremanja na početku (§7.4, korak 2) i ponovo pri finalizaciji, pod bravom foldera (korak 8) | `UNIQUE (guild_id, id)` na `resource`; u `folder_item` FK (`guild_id`, `folder_id`) → `folder` i (`guild_id`, `resource_id`) → `resource`. `upload.target_folder_id` je namerno bez FK (§6.7) | 404 `resource_not_found` odnosno `folder_not_found`, bez izmene; pri finalizaciji `expired` sa `target_folder_missing` (§7.4) |
| tekuća verzija pripada svom resursu | finalizacija (§7.4) postavlja `current_version_id` na verziju koju upisuje u istoj transakciji; API ne menja tekuću verziju (§8.2) | `UNIQUE (resource_id, id)` na `resource_version`; FK (`id`, `current_version_id`) → `resource_version` (`resource_id`, `id`), `DEFERRABLE INITIALLY DEFERRED` | commit pada i resurs ne nastaje; moguće je samo zbog greške u kodu, pa se beleži u log, otpremanje ostaje `verifying`, a događaj nezavršen (§5.3, §7.4) |
| `0 ≤ last_read_seq ≤ channel_state.last_seq` | `PUT /channels/{c}/read` upisuje samo vrednost iz opsega, u istoj naredbi koja čita `last_seq` (§7.3) | `CHECK (last_read_seq >= 0)`; gornja granica nije `CHECK`, jer zavisi od reda druge tabele | 422 `read_seq_invalid` (`last_seq`); postojeća vrednost ostaje |

- Folder ili resurs iz druge zajednice daje isti 404 kao nepostojeći, jer u zajednici ciljnog objekta takav objekat ne postoji (kao §7.4, korak 2). Ciljni objekat iz zajednice u kojoj korisnik nije aktivan član i dalje daje 403 (§7.2). Isti obrazac složenog FK-a već štiti `member_role` (§6.5).
- `guild_id` je `NOT NULL` u ovim tabelama, jer PostgreSQL ne proverava složen FK u kome je neka kolona prazna. Prazni smeju biti samo `parent_id` (folder na vrhu) i `current_version_id`. Tekuću verziju postavlja finalizacija u istoj transakciji, ali baza ne sprečava da resurs posle commit-a ostane bez nje; to obezbeđuje finalizacija.
- Povreda FK-a zbog konkurentne izmene vraća isti odgovor kao provera koju je preduhitrila: 404 za folder ili resurs obrisan posle provere, a 409 `folder_not_empty` za folder koji je pre brisanja dobio podfolder ili materijal. Pri brisanju resursa (§7.4), posle provere i zaključavanja sesije i članstva, prvi zaključani red File modula je `file.resource` (`SELECT … FOR UPDATE`): dodavanje u folder koje stigne kasnije čeka i dobija 404, a ranije započeto dodavanje se završi, pa brisanje uklanja i tu stavku. Ostale povrede ograničenja iz ove tabele znače grešku u kodu: transakcija se poništava, a zahtev dobija 500 `internal_error`.
- U `message.attachment` par (`resource_id`, `version_id`) ne dolazi od klijenta: oba vraća `File.authorize_attach` iz tekuće verzije resursa (§7.3). FK tu nije moguć, jer su tabele u različitim šemama (§6.9).
- Kanal još bez reda `channel_state` ima `last_seq = 0`; ponašanje pri otvaranju je u §7.3.

---

## 7. Detaljan dizajn modula

Svaki modul je opisan istim redom: opseg, algoritmi, konkurentnost. Model je u §6, greške u §9.

### 7.1. Auth i Users

**Opseg:** registracija, prijava, JWT, sesije i opoziv, profil.

#### Tokeni

```
access token:  JWT {sub: account_id, sid: session.id, exp: now + 15 min}
               potpis HMAC-SHA256; kid u zaglavlju omogućava rotaciju ključa
               klijent ga drži samo u memoriji
refresh_token: kolačić sa 256 slučajnih bita kodiranih kao Base64URL bez dopune (=); u bazi samo SHA-256 nad 32 izvorna bajta
               Pri obnovi prvo dekodirati Base64URL, pa heširati iste bajtove.
               HttpOnly, Secure, SameSite=Strict kolačić, Path=/api/v1/auth
```

HMAC (Hash-based Message Authentication Code) je potpis zajedničkim tajnim ključem. HttpOnly kolačić ne može da pročita JavaScript na stranici, pa ga XSS ne može ukrasti. `SameSite=Strict` i uska putanja sprečavaju da drugi sajt pokrene obnovu u ime korisnika.

#### Polja registracije i prijave

| Polje | Pravilo |
|---|---|
| `email` | Ukloniti spoljne razmake. Adresa ima jedan `@`, neprazan lokalni deo i domen, najviše 254 Unicode kodne tačke, bez unutrašnjih razmaka i kontrolnih znakova. Primeri: `Ana+test@primer.rs` sa spoljnim razmacima je prihvatljivo, a `ana @primer.rs`, `ana@@primer.rs` i `ana@` nisu. Dozvoljeni su i domeni van fakulteta. Registracija, pronalaženje naloga i ograničenje prijava porede adrese na isti način kao indeks `lower(email)` iz §6.3. |
| `password` | Primeniti Unicode NFC pre brojanja kodnih tačaka i pre heširanja ili provere lozinke. Pri registraciji je dozvoljeno 15–128 kodnih tačaka, pri prijavi 1–128. Svi razmaci i veličina slova se čuvaju. Lozinka se ne skraćuje i nema obaveznih kombinacija znakova. |
| `display_name` | Posle uklanjanja spoljnih razmaka ostaje 1–80 Unicode kodnih tačaka. Unutrašnji razmaci i dijakritika su dozvoljeni. Kontrolni znakovi i prelomi reda odbijaju se i na krajevima. Isto pravilo važi za `PATCH /users/me`. |

Sva navedena polja su stringovi. Neispravan JSON, izostavljeno obavezno polje, pogrešan tip ili vrednost van pravila daju `400 invalid_request` pre upisa. Ispravno oblikovan zahtev sa pogrešnim kredencijalima daje `401 invalid_credentials`.

#### Algoritmi

```
Registracija: POST /auth/register {email, password, display_name}
  Jedna transakcija: INSERT auth.account + INSERT users.profile (isti id).
  Auth zove Users.create_profile preko javnog API-ja unutar iste transakcije
  (isti proces, ista baza). Zavisnost Auth → Users je dozvoljena i ne pravi
  ciklus jer Users ne zove nijedan modul (§4.3).
  Posle commit-a: 201 Created, prazno telo, bez sesije, tokena i kolačića.

Prijava: POST /auth/login {email, password}
  1. Ograničenje brzine → 429
  2. Učitati nalog po lower(email); proveriti Argon2id.
     Nepoznat email: izvršiti Argon2id nad lažnim hešom — isto vreme odgovora
     Nepoznat email ili pogrešna lozinka → 401 invalid_credentials
  3. Posle ispravnih kredencijala otvoriti transakciju i zaključati red naloga
     (SELECT … FOR UPDATE). Sada proveriti status: disabled → 403 account_disabled.
  4. INSERT session {account_id, refresh_token_hash, expires_at = now + 7d};
     UPDATE account SET last_login_at = now()
  5. Commit transakcije iz koraka 3–4, pa 200 OK sa {"access_token": "…"} i kolačićem refresh_token.
     Kolačić je trajan i ističe istovremeno sa sesijom, za sedam dana.

Autentifikacija zahteva (API sloj → Auth.verify_access):
  1. Bearer token iz zaglavlja Authorization; potpis i istek (bez baze)
     → neispravan format, potpis ili nepoznat kid: 401 token_invalid (isti javni opis)
     → ispravno potpisan, ali istekao: 401 token_expired
  2. SELECT revoked_at, expires_at FROM auth.session WHERE id = :sid   (PK upit)
     → opozvana ili istekla: 401 token_revoked
  3. account_id i sid idu u kontekst zahteva

Obnova: POST /auth/refresh   (bez tela; token iz kolačića)
  UPDATE auth.session
     SET refresh_token_hash = :novi, expires_at = now + 7d
   WHERE refresh_token_hash = :stari AND revoked_at IS NULL AND expires_at > now()
  → 1 red: nov access token + novi refresh_token sa istim atributima;
    kolačić i sesija ističu sedam dana od ove uspešne rotacije
  → 0 redova: 401 token_revoked (i za sesiju prethodno opozvanu blokadom naloga)
  Klijent obnavlja serijski (jedna obnova u toku po uređaju).

Opoziv:
  odjava / „ubij sesiju": UPDATE session SET revoked_at = now() WHERE id = :sid
  blokada naloga: u jednoj transakciji prvo zaključati isti red naloga,
    postaviti account.status = 'disabled', zatim opozvati sve njegove sesije
  + događaj session.revoked → Real-time zatvara WS konekcije sesije (4006)
```

**Zašto PK upit na svakom zahtevu:** potpis se proverava bez baze, ali bez upita opoziv bi delovao tek posle isteka tokena (do 15 min). Upit po primarnom ključu je jeftin i daje trenutan opoziv, pa keš nije potreban. Od commit-a opoziva, novi zaštićeni zahtev te sesije i pokušaj njene obnove vraćaju `401 token_revoked`; ne čeka se `session.revoked`. Druge sesije naloga ostaju važeće osim ako su i one opozvane.

#### Ograničenje brzine prijave

Posle 5 neuspeha po nalogu u 10 min ili 100 po IP adresi u 10 min → 429. Prag po IP-u je visok jer cela škola može biti iza jedne NAT adrese (Network Address Translation, deljena javna adresa). Brojači su u memoriji; restart ih briše (nema trajne zaključanosti naloga).

U kliznom prozoru od 10 minuta broji se samo `401 invalid_credentials`. Ključ adrese je isti za poznate i nepoznate naloge. Uspešna prijava ne briše prethodne neuspehe. Peti neuspeh po adresi (stoti po IP-u) vraća 401, a sledeći zahtev unutar prozora vraća 429 pre provere lozinke. Odbijeni zahtev ne produžava zabranu. `retry_after` je pozitivan ceo broj sekundi, zaokružen naviše, do isteka poslednjeg ograničenja koje još blokira prijavu.

#### Users

Users ima samo profil: `GET/PATCH /users/me`, `GET /users/{id}` i unutrašnji `get_profiles(user_ids[])` kojim ostali moduli dopunjuju imena jednim upitom.

Profil tuđeg naloga se vidi samo ako korisnici dele bar jednu zajednicu, ali **tu proveru ne radi Users**: na ruti `GET /users/{id}` API sloj prvo zove `Guild.shares_guild(pozivalac, id)` i na `false` vraća 403 `forbidden`, pa zatim `Users.get_profiles([id])`. Users ne proverava dozvole i ne zove Guild — poziv Users → Guild bi sa postojećim Guild → Users napravio ciklus (§4.3). `GET/PATCH /users/me` ne traži proveru. Unutrašnji `get_profiles` je bez provere i namenjen je modulima koji su dozvolu već razrešili (`Guild.resolve`).

`Guild.shares_guild` je jedan `EXISTS` spoj `guild.member` × `guild.member` po `guild_id` uz `status = 'active'` za oba korisnika; koristi indeks `(user_id)` iz §6.5 i nema keš, kao `resolve`.

#### Konkurentnost

U dve transakcije proveriti oba redosleda prijave i blokade. Ako blokada prva dobije bravu i bude potvrđena, prijava sa ispravnom lozinkom dobija 403 i sesija ne nastaje. Ako prijava prva potvrdi novu sesiju, blokada opoziva i nju, pa obnova dobija 401. U memoriji su deljeni brojači ograničenja. Uslovni `UPDATE` pri obnovi serijalizuje konkurentne obnove: uspeva samo jedna.

---

### 7.2. Guild

**Opseg:** zajednice, kanali, članstvo, uloge i dozvole, pozivi.

#### Dozvole

Dozvole su bitovi u `role.permissions`. Vrednosti bitova određuje implementacija; skup je:

| Dozvola | Šta dozvoljava |
|---|---|
| `read` | vidi zajednicu, kanale, članove, istoriju |
| `write` | šalje, menja i briše svoje poruke |
| `message.manage` | briše tuđe poruke |
| `channel.create` | pravi kanale |
| `channel.manage` | preimenuje, preuređuje i briše kanale |
| `member.manage` | menja uloge i uklanja članove |
| `invite.create` | pravi i opoziva pozive |
| `files.read` | vidi foldere i preuzima materijale |
| `files.write` | otprema, pravi foldere, dodaje u foldere |
| `files.manage` | briše tuđe materijale i foldere |

| Uloga | Dozvole |
|---|---|
| **Vlasnik** | sve, plus radnje koje traže vlasništvo (brisanje zajednice) |
| **Administrator** | sve dozvole iz tabele; `member.manage` ne važi nad Vlasnikom i drugim Administratorima |
| **Član** (`is_default`) | `read`, `write`, `files.read`, `files.write` |

Nema dozvola po kanalu ni po folderu: svaki aktivan član sa `read` vidi sve kanale zajednice.

#### Razrešavanje dozvola

```
resolve(user_id, guild_id, action) → allow | deny
  1. member (guild_id, user_id); nema ga ili status = left → deny
  2. ILI role.permissions svih uloga iz member_role
  3. bit za action postavljen → allow
```

Jedan do dva upita, bez keša. Izmena uloge je odmah vidljiva; događaj `member.role_changed` navodi Real-time da ponovo proveri pretplate.

#### Tokovi

```
Kreiranje zajednice (jedna transakcija):
  guild (owner_id = pozivalac) + tri role + member + member_role (Vlasnik)
  + channel „opšte" + događaj channel.created

Poziv: POST /guilds/{g}/invites (invite.create) → nasumičan kod od 8+ znakova
Pridruživanje: POST /invites/{code}/join   (jedna transakcija)
  Posle sesije: poziv važi ako revoked_at IS NULL i (expires_at IS NULL ili > now());
  inače 410 invite_invalid. Zatim SELECT guild.guild za g FOR KEY SHARE (zajednice nema: 410).
  INSERT member {status = active, joined_at = now()}
    ON CONFLICT (guild_id, user_id) DO NOTHING RETURNING user_id
  SELECT status FROM member WHERE (guild_id, user_id) FOR UPDATE
  → red je upisan ovim INSERT-om → member_role (is_default)
                                   + događaj member.joined → 201 {guild_id, role}
  → status = active (već član)  → bez upisa i događaja, uloga ostaje → 200 {guild_id, role}
  → status = left               → status = active, joined_at = now() + member_role (is_default)
                                   + događaj member.joined → 201 {guild_id, role}

Napuštanje: DELETE /guilds/{g}/members/me
  Posle provere sesije Guild odmah zaključava članstvo pozivaoca sa FOR UPDATE.
  Pod tom bravom proverava da je član aktivan i da nije Vlasnik. Ako je već left:
  403 forbidden, bez novog događaja. Inače: status = 'left', brisanje member_role
  i događaj member.left {reason: left}, u istoj transakciji.
  Vlasnik ne može da napusti zajednicu (prenos vlasništva nije u MVP-u).

Uklanjanje člana: DELETE /guilds/{g}/members/{u}   (member.manage)
  Posle sesije Guild zaključava guild.guild za g sa FOR UPDATE, pre provere member.manage
  i pre zaključavanja bilo kog člana. Zatim proverava pozivaoca i pod bravom FOR UPDATE
  nad ciljnim članom proverava njegov status i ulogu. Upis kao pri napuštanju, sa reason: removed. Vlasnik se ne može ukloniti;
  Administrator ne može ukloniti drugog Administratora.

Dodela uloge: PUT /guilds/{g}/members/{u}/role {role: Administrator | Član}
  (member.manage; samo Vlasnik dodeljuje i oduzima Administratora)
  zamena reda u member_role + događaj member.role_changed

Brisanje kanala: trajno (channel.manage); DELETE guild.channel čeka upise koji
  drže bravu kanala (§5.9); događaj channel.deleted
Brisanje zajednice: trajno, ?confirm=true. Posle sesije Guild zaključava guild.guild za g
  sa FOR UPDATE pre bilo kog reda member (ako zajednice više nema: 404 guild_not_found).
  Pod bravom proverava vlasništvo; samo Vlasnik može da nastavi. Briše redove članova
  pre redova kanala, pa ostale podatke zajednice i samu zajednicu
  + događaj guild.deleted
```

Od commit-a promene članstva u `left`, svaka nova provera zaštićene radnje u toj zajednici odbija pristup na svim uređajima (`403 forbidden` preko REST-a). To važi i za autora poruke, foldera ili materijala. Zajednica se određuje iz ciljnog objekta, ne iz tvrdnje klijenta. Rana provera na ulazu nije dovoljna za upis; obavezujuće provere su u istoj transakciji kao i poslovna izmena (§12, odluka 44). Ako baza nije dostupna, zahtev se odbija sa `503 database_unavailable`, bez izmene i bez zaštićenih podataka.

Uklonjen član ostaje kao red sa `left`: njegove poruke zadržavaju autora. WebSocket konekcija mu ostaje otvorena (pripada uređaju, ne zajednici), ali gubi pretplate na kanale te zajednice.

**Ponovni ulazak** (odluka 50). Ponovljen `join` aktivnog člana ne menja ništa i čuva ulogu, jer bi Administrator koji otvori stari link inače postao Član. Član u `left`, bilo da je otišao ili je uklonjen, sme ponovo da uđe preko važećeg poziva i dobija ulogu Član: `member_role` je obrisan pri izlasku, pa se ranija prava ne vraćaju. Zabrana se ne uvodi; povratak uklonjenog člana sprečava se opozivom poziva koje zna (`DELETE /invites/{code}`). Dvostruki klik novog korisnika ne pravi grešku: drugi `INSERT` čeka commit prvog i zbog `ON CONFLICT` ne upisuje ništa, a `FOR UPDATE` zatim vidi aktivnog člana i vraća `200`, bez druge uloge i drugog događaja. Brava `FOR KEY SHARE` nad zajednicom serijalizuje ulazak sa brisanjem zajednice (odluka 53).

#### Konkurentnost

**Redosled zaključavanja pri zaštićenom upisu:**

1. `Auth.lock_session_for_write(user_id, sid)` čita red `auth.session` za taj `sid` sa `FOR SHARE`, pa proverava vlasnika, `revoked_at` i `expires_at`. Opoziv menja isti red naredbom `UPDATE`, pa ne može proći između provere i upisa.
2. `Guild.resolve_for_write(user_id, guild_id, action)` zaključava red `guild.member` za `(guild_id, user_id)` sa `FOR SHARE`, pa proverava `status = 'active'` i čita dozvole iz uloga. Ako Guild u istom zahtevu menja status ili ulogu tog člana, njegova interna provera odmah uzima `FOR UPDATE` umesto `FOR SHARE` i pod tom bravom proverava pravo; na istom redu ne prelazi se sa slabije na jaču bravu. Uloge se čitaju posebnom naredbom posle brave: u READ COMMITTED jedna naredba koja zaključava red člana i spaja uloge posle čekanja ne vidi ulogu dodeljenu u međuvremenu. Zato redove `member_role` i `role` ne treba posebno zaključavati pri proveri; definicije uloga su fiksne u MVP-u.

3. `Guild.lock_channel_for_write(channel_id)` čita red `guild.channel` sa `FOR KEY SHARE` i vraća `guild_id` ili `NotFound`. Brava se ne sukobljava sa preimenovanjem i promenom pozicije (`UPDATE` bez izmene ključa), nego samo sa brisanjem reda. Zove je svaki upis u Message koji se odnosi na kanal i slušalac `channel.created` (§5.9, §7.3). Deljena je, pa istovremena slanja u isti kanal ne čekaju jedno drugo zbog nje.

**Redosled brava:** sesija → zajednica (pri uklanjanju člana i brisanju zajednice; pri ulasku preko poziva `FOR KEY SHARE`) → član → kanal (za upis u kanal) → redovi modula koji upisuje. Uklanjanje člana i brisanje zajednice tako čekaju na isti red `guild.guild` pre nego što bilo koji od njih zaključa člana. Obično slanje poruke ne zaključava red zajednice. Pri ponovljenom napuštanju drugi zahtev čeka na prvu bravu člana i zatim proverava novo stanje (§12, odluka 53).

Sve tri metode zahtevaju već otvorenu transakciju pozivaoca i ne otvaraju novu. Brave se drže do njenog commit-a ili rollback-a. Za Message i File poziva ih servis koji vrši upis; za zaštićene izmene u Guild-u API sloj otvara transakciju i poziva Auth, a Guild u njoj proverava dozvolu pozivaoca i menja svoje redove. Obično čitanje i WS dostava koriste `check_session` i `resolve` bez ovih brava.

---

### 7.3. Message

**Opseg:** poruke, istorija, izmena i brisanje, prilozi, nepročitano.

#### Redni broj `seq`

`seq` dobija samo **nova poruka**; izmena i brisanje ga ne troše (inače bi menjali nepročitano).

```sql
INSERT INTO message.channel_state (channel_id, guild_id, last_seq, last_message_at)
VALUES (:c, :g, 1, now())
ON CONFLICT (channel_id) DO UPDATE
  SET last_seq = channel_state.last_seq + 1, last_message_at = now()
RETURNING last_seq;
```

Red je zaključan do commit-a, pa dve poruke ne mogu dobiti isti broj, a redosled commit-a je jednak redosledu `seq`. Ako upis poruke ne uspe, poništava se i uvećanje, pa nema rupa.

#### Slanje poruke

```
POST /channels/{c}/messages {body, attachments: [resource_id], client_id}

  1. Guild.get_channel(c) → nema: 404; Guild.resolve(user, guild, write) → 403
  2. Validacija: telo ili bar jedan prilog; dužina ≤ 4.000 znakova; ≤ 10 priloga (predlog)
  3. File.authorize_attach(user, guild, resource_ids)
     → svaki resurs postoji, pripada istoj zajednici, a pozivalac ima files.read;
       vraća resource_id, version_id i metapodatke
  4. SendMessageService otvara transakciju (user i sid dobija od API sloja):
       Auth.lock_session_for_write(user, sid)
       Guild.resolve_for_write(user, guild, write); za priloge proveriti i files.read
       Guild.lock_channel_for_write(c) → NotFound: 404 channel_not_found
         (kanal obrisan posle rane provere, §5.9)
       Ako provera ne uspe: rollback, bez dodele seq, poruke i događaja.
       a. uzeti seq (gore)
       b. INSERT message {id, channel_id, guild_id, seq, author_id, client_id, body}
       c. INSERT attachment za svaki prilog
       d. objaviti message.posted {poruka, prilozi, seq}
     COMMIT
  5. 201 {message}

Ponovljen zahtev sa istim (author_id, client_id): UNIQUE pada, transakcija se
  poništava, vraća se postojeća poruka (200).
```

Član može priložiti **bilo koji materijal zajednice** koji sme da vidi: svoj tek otpremljen fajl ili materijal iz foldera. Rana validacija prethodi transakciji; konačna provera sesije, prava pisanja i postojanja kanala iz §7.2 prethodi dodeli `seq` u samoj transakciji.

#### Izmena i brisanje

```
PATCH /messages/{id} {body}     aktivan član, autor i write
  transakcija: lock_session_for_write → resolve_for_write(write) → lock_channel_for_write (NotFound: 404 channel_not_found)
    UPDATE message SET body = :b, edited_at = now(), revision = revision + 1
     WHERE id = :id AND author_id = :u AND deleted_at IS NULL
     RETURNING seq, revision
    1 red    → događaj message.edited {message_id, seq, body, edited_at, revision}; 200
    0 redova → poruka obrisana: 409 message_deleted; nije autor: 403; ne postoji: 404 message_not_found

DELETE /messages/{id}           aktivan član: (autor i write) ili message.manage
  ista transakcija i iste brave
    UPDATE message SET body = '', deleted_at = now(), deleted_by = :u,
                       revision = revision + 1
     WHERE id = :id AND deleted_at IS NULL
     RETURNING seq, revision
    DELETE attachment WHERE message_id = :id
    1 red    → događaj message.deleted {message_id, seq, deleted_at, revision}; 204
    0 redova, poruka već obrisana → 204 bez novog događaja (idempotentno)
```

Obrisana poruka se u istoriji vraća kao `{id, seq, revision, deleted: true}`, bez teksta i priloga. Sve poruke u istoriji nose `revision`; po njoj klijent odbacuje zakasnele događaje (§5.9). Prilozi obrisane poruke se brišu; resursi ostaju (§11).

#### Nepročitano

```
PUT /channels/{c}/read {seq}
  Guild.get_channel(c) → nema: 404
  transakcija (user i sid dobija od API sloja):
    Auth.lock_session_for_write(user, sid)
    Guild.resolve_for_write(user, guild, read) → 403 (§7.2)
    Guild.lock_channel_for_write(c) → NotFound: 404 channel_not_found
      (kanal obrisan posle rane provere, §5.9)
    INSERT INTO message.read_state (user_id, channel_id, guild_id, last_read_seq)
    SELECT :u, cs.channel_id, cs.guild_id, :seq
    FROM message.channel_state cs
    WHERE cs.channel_id = :c AND :seq BETWEEN 0 AND cs.last_seq
    ON CONFLICT (user_id, channel_id)
    DO UPDATE SET last_read_seq = GREATEST(read_state.last_read_seq, EXCLUDED.last_read_seq)
    RETURNING guild_id, last_read_seq
    + događaj read_state.updated
  COMMIT
  Nijedan red: seq = 0 → uspeh bez upisa i događaja (kanal još nema channel_state);
               inače 422 read_seq_invalid {last_seq}, gde se last_seq čita
               iz channel_state (0 ako reda nema)
```

`GREATEST` sprečava pomeranje unazad kad više sesija šalje različite vrednosti. Opseg `0 ≤ seq ≤ last_seq` proverava ista naredba koja čita `channel_state`; `last_seq` samo raste, pa konkurentno slanje ne može narušiti proveru. Prevelik `last_read_seq` bi buduće poruke prikazao kao pročitane. Klijent zna samo `seq` potvrđenih poruka (`message.posted` se objavljuje posle commit-a), pa je broj van opsega greška klijenta; server ga odbija umesto da ga tiho svede na `last_seq`, da greška ne ostane skrivena. Odgovor nosi `last_seq`, pa se klijent usklađuje bez poruke korisniku (§9.5). `guild_id` se uzima iz `channel_state`, ne iz zahteva. Lista nepročitanih kanala je jedan spoj `channel_state` ⟕ `read_state` za korisnika u zajednici; klijent prikazuje oznaku, ne broj.

#### Kanal pre obrade `channel.created`

Kanal postoji od commit-a u Guild-u, a red `channel_state` nastaje obradom `channel.created` ili pri prvoj poruci (§6.6); ako slušalac zakaže, a poruke nema, tek posle restarta (§11). Postojanje kanala i pravo pristupa zato određuju `Guild.get_channel` i provera prava iz §7.2, ne red `channel_state`. Dok reda nema, kanal nema poruka, pa ga Message pri otvaranju smatra praznim, sa `last_seq = 0`:

| Radnja | Ponašanje bez `channel_state` |
|---|---|
| `GET /channels/{c}/messages` | 200 sa praznom listom |
| WS `subscribe` | `subscribed` sa `last_seq = 0` (`Message.last_seq`, §8.1) |
| `GET /guilds/{g}/unread` | kanal nije nepročitan |
| `PUT /channels/{c}/read` | `seq = 0`: uspeh bez upisa; ostalo: 422 `read_seq_invalid` |

Pre nastanka `channel_state` nijedna radnja ne upisuje `read_state`, a posle brisanja kanala upis odbija brava kanala (§5.9), pa FK `read_state → channel_state` ne pada.

#### Nadoknada propuštenog

```
GET /channels/{c}/messages?after_seq=:s&limit=100   nove poruke po seq
GET /channels/{c}/messages?before_seq=:s&limit=50   starija istorija
GET /channels/{c}/messages?limit=50                 poslednja strana
```

Klijent pamti poslednji primljen `seq` po kanalu. Posle ponovnog povezivanja, okvira `resync` ili kad primeti rupu (`seq` događaja > poslednji + 1), preuzima nove poruke i ponovo učitava poslednju stranu, koja nosi i izmene i brisanja.

#### Slušaoci

- `channel.created` → u transakciji `Guild.lock_channel_for_write(channel_id)`; `NotFound` → ništa; inače `INSERT channel_state … ON CONFLICT DO NOTHING` (§5.9).
- `channel.deleted` → briše `attachment`, `message`, `read_state`, `channel_state` po `channel_id`. Zbog brave kanala posle commit-a brisanja nema novih upisa za kanal, pa jedno brisanje obuhvata sve.
- `guild.deleted` → isto po `guild_id`.

#### Ograničenje brzine

20 poruka u 30 s po korisniku po kanalu → 429. Brojač je u memoriji.

#### Konkurentnost

Konkurentna slanja u isti kanal serijalizuje samo uzimanje `seq`-a, ne cela obrada. Brava kanala je deljena; čeka je samo brisanje kanala. Izmene iste poruke serijalizuje brava reda `message`, pa `revision` raste redom commit-a. Događaji idu kroz outbox, pa slanje ne čeka dostavu.

---

### 7.4. File

**Opseg:** otpremanje i preuzimanje preko potpisanih URL-ova, folderi, resursi, deduplikacija.

#### BlobStore interfejs

File modul vidi skladište fajlova samo kroz ovaj interfejs. Ugovor koji implementacija mora da ispuni (U1–U9) i spisak implementacija su u §3.4.

```
BlobStore:
  // direktan prenos klijent ↔ skladište (U2, U3)
  presign_put(key, ttl, content_length, content_type) → URL
  presign_get(key, ttl, response_headers) → URL

  // rad sa servera (U4, U5)
  stat(key) → {exists, size}
  open(key) → stream        // SAMO slušalac verifikacije; nikad u putanji zahteva
  copy(src, dst)            // unutar skladišta; način bira implementacija
  delete(key)               // brisanje nepostojećeg ključa nije greška

  // podešavanje i zdravlje (U6–U9)
  provision(policy)         // pri startu, idempotentno; policy = {expire_prefixes: ["staging/", "verify/"],
                            //   expire_after: 1d, cors_origin: "https://<domen>"}
  health() → up | down

  greške: StorageUnavailable, StorageFull, NotFound

Implementacije: S3BlobStore (referentna, nad RustFS-om), InMemoryBlobStore (testovi)
```



Interfejs pripada File modulu i opisan je pojmovima aplikacije (ključ, rok, veličina), ne pojmovima S3-a. Zato:

- nijedan modul, ni ostatak File modula, ne zavisi od S3 biblioteke ni od RustFS-a;
- testovi modula koriste `InMemoryBlobStore`;
- zamena skladišta je nova implementacija koja prolazi ugovorni test (§10.1), bez izmene tokova ispod.

#### Tok otpremanja

Klijent nikad ne piše direktno u ključ po hešu. Inače bi mogao da tvrdi tuđi heš i prepiše tuđ sadržaj, a deduplikacija bi grešku proširila na sve koji ga dele.

```
  1. POST /files/uploads {guild_id, file_name, size, mime_type, sha256, target_folder_id?}
     (bez target_folder_id: prilog za poruku)
  2. Provere: files.write u zajednici; size ≤ konfigurisan maksimum (413);
     folder postoji i pripada istoj zajednici (404)
  3. INSERT upload {status = 'pending', expires_at = now + 1h, mime_type, ...}
     presign_put(staging/{upload.id}, ttl = 15 min,
                 content_length = upload.expected_size, content_type = upload.mime_type)
  4. 201 {upload_id, upload_url}
  5. Klijent PUT-uje bajtove na upload_url (blob.<domen>)
     URL istekao → POST /files/uploads/{id}/upload-url daje nov samo otpremaocu
     sa files.write dok otpremanje ima status pending i rok nije istekao
     (rok istekao ili expired: 410 upload_expired; verifying ili completed: 409 upload_not_pending)
     Obnova koristi expected_size i mime_type sačuvane u upload redu, ne nove vrednosti klijenta.
  6. POST /files/uploads/{id}/complete
     transakcija: Auth.lock_session_for_write(user, sid)
                  → Guild.resolve_for_write(user, upload.guild_id, files.write); pozivalac = otpremalac
       UPDATE upload SET status = 'verifying', updated_at = now()
        WHERE id = :id AND status = 'pending' AND expires_at > now()
       1 red    → događaj upload.completed {upload_id, sid, expected_sha256, expected_size}; COMMIT; 202 {status: verifying}
       0 redova → bez događaja; odgovor po trenutnom stanju reda:
                  pending posle roka → UPDATE … status = 'expired', failure_reason = 'deadline_exceeded'
                                       WHERE status = 'pending'; 410 upload_expired {failure_reason}
                  verifying          → 202 {status: verifying}
                  completed          → 200 {status: completed, resource_id}
                  expired            → 410 upload_expired {failure_reason}
     202 nije potvrda da resurs postoji.
  7. Slušalac verifikacije (upload.completed):
     a. upload je completed → delete(staging/{id}), delete(verify/{id}) → kraj
        upload je expired ili red ne postoji → čišćenje neuspelog otpremanja (ispod) → kraj
        (ponovljena isporuka posle ishoda; brisanje nepostojećeg ključa nije greška)
     b. snimak: ako verify/{id} ne postoji → copy(staging/{id}, verify/{id})
        staging ne postoji (NotFound) → neuspeh content_missing
     c. stat(verify/{id}).size = expected_size        → inače neuspeh size_mismatch
     d. open(verify/{id}) → SHA-256 = expected_sha256  → inače neuspeh hash_mismatch
     Od koraka b dalje se čita samo verify/{id}; staging se više ne čita.
  8. Finalizacija, jedna transakcija:
       Auth.lock_session_for_write(upload.uploaded_by, sid iz complete)
       → Guild.resolve_for_write(upload.uploaded_by, upload.guild_id, files.write) (§7.2)
       → SELECT … FROM upload WHERE id = :id FOR UPDATE; status ≠ 'verifying' ili nema reda
         → rollback, zatim postupak iz koraka 7a; bez nove kopije
       Sesija ne važi ili nema prava (i stara objava bez sid) → neuspeh access_revoked.
       target_folder_id postavljen, a folder ne postoji u zajednici otpremanja
       (SELECT … WHERE id = target_folder_id AND guild_id = upload.guild_id
        FOR KEY SHARE) → neuspeh target_folder_missing (§6.13).
       Privremeni kvar baze ili skladišta nije neuspeh: rollback, status ostaje
       verifying, ponavljanje po §5.3.
       Ako su provere prošle:
       INSERT blob {sha256, size_bytes, storage_key = files/<sha256>}
         ON CONFLICT (sha256) DO UPDATE SET size_bytes = EXCLUDED.size_bytes   // zaključava i postojeći red
       INSERT resource {id = upload.id, guild_id, name = file_name, created_by}
       INSERT resource_version {number = 1, blob_sha256, size_bytes, mime_type = upload.mime_type,
                                original_name, uploaded_by}
       UPDATE resource SET current_version_id
       INSERT folder_item (ako je target_folder_id postavljen)
       UPDATE upload SET status = 'completed' WHERE id = :id AND status = 'verifying'
       događaj resource.created
     Kopija je van transakcije, pod bravom je samo kratka provera:
       pre transakcije, bez brava: stat(files/<sha256>); ako ne postoji → copy(verify/{id}, files/<sha256>)
       u transakciji, pod bravom reda blob: stat(files/<sha256>) sa kratkim rokom (predlog 2 s)
         postoji     → nastavak upisa i commit
         ne postoji  → rollback; ponovo od kopije (najviše 3 puta, zatim privremeni kvar)
         rok istekao → rollback, privremeni kvar: status ostaje verifying (§5.3)
     Posle commit-a: delete(staging/{id}), delete(verify/{id}).
     Neuspeh (b–d ili provere u 8), jedna transakcija:
       UPDATE upload SET status = 'expired', failure_reason = :r
        WHERE id = :id AND status = 'verifying'
       + događaj upload.rejected {reason = :r}, samo ako je UPDATE promenio red
       posle commit-a: čišćenje neuspelog otpremanja (ispod); bez nove kopije
  9. Klijent čeka resource.created ili upload.rejected preko WebSocket-a, ili proverava
     GET /files/uploads/{id} → {upload_id, status, failure_reason?, resource_id?,
                                expires_at, updated_at}
```

**Klijent uvek otprema bajtove**, čak i kad blob sa tim hešom postoji. Preskakanje bi učinilo poznavanje heša ključem za tuđu datoteku. Deduplikacija štedi prostor, ne mrežu.

#### Stanja otpremanja

```
pending ──complete (prvi uspešan)──> verifying ──provera i finalizacija──> completed
   │                                     └──neuspeh provere ili prava──> expired {failure_reason}
   └──istek roka, utvrđuje se pri pristupu──> expired {deadline_exceeded}
```

`completed` i `expired` su konačna stanja; `expired` zadržava usvojeno značenje (istek ili neuspela verifikacija), a `failure_reason` kaže koje. Svaki prelaz je uslovni `UPDATE … WHERE status = <prethodno>`, pa od dva konkurentna prelaza iz istog stanja uspeva tačno jedan. Neuspelo otpremanje se ne ponavlja nad istim `upload_id`; klijent počinje novo.

**Ponovljeni i istovremeni `complete`:** red `upload` je zaključan tokom uslovnog `UPDATE`-a, pa iz `pending` u `verifying` prelazi samo prvi poziv i samo on objavljuje `upload.completed`. Ostali pozivi ne objavljuju događaj i vraćaju trenutno stanje (tabela u koraku 6). Zato po otpremanju postoji jedna verifikacija i jedan pokušaj finalizacije, a dvostruki klik ili ponovljen zahtev posle prekida mreže je bezbedan. Posle prelaska u `verifying` nov URL za otpremanje se ne izdaje.

**Šta korisnik vidi** (`GET /files/uploads/{id}`; aktivan član, otpremalac i `files.read`; odgovor je uvek `200`, a stanje je podatak, ne greška):

| `status` | `failure_reason` | Značenje | Šta klijent radi |
|---|---|---|---|
| `pending` | — | čeka bajtove i `complete` | otprema, pa zove `complete` |
| `verifying` | — | provera u toku; ako dugo traje, čeka se oporavak skladišta ili restart (§11) | čeka `resource.created` / `upload.rejected` |
| `completed` | — | resurs postoji (`resource_id` = `upload_id`) | prikazuje materijal |
| `expired` | `size_mismatch` | veličina snimka ≠ najavljene | ponovno otpremanje |
| `expired` | `hash_mismatch` | SHA-256 snimka ≠ najavljenog (fajl izmenjen tokom prenosa) | ponovno otpremanje |
| `expired` | `content_missing` | u `staging/` nema objekta: bajtovi nisu stigli pre `complete` ili ih je uklonio istek (U6) | ponovno otpremanje |
| `expired` | `access_revoked` | pri finalizaciji sesija iz `complete` ne važi ili otpremalac nema `files.write` | ponovna prijava, pa novo otpremanje ako pravo postoji |
| `expired` | `target_folder_missing` | ciljni folder je obrisan pre finalizacije | izbor drugog foldera i novo otpremanje |
| `expired` | `deadline_exceeded` | `complete` nije stigao u roku od 1 h | novo otpremanje |

`pending` posle `expires_at` se u odgovoru prikazuje kao `expired` sa `deadline_exceeded` (bez upisa); trajno ga označava `complete`. Korisnik koji više nije aktivan član dobija `403 forbidden`, pa `access_revoked` vidi samo kad mu je opozvana samo sesija iz `complete`.

**Zašto se proverava snimak:** potpisan PUT URL za `staging/{id}` važi do 15 min i ne opoziva se (odluka 43), pa klijent može prepisati staging i posle `complete`, između provere heša i kopije u `files/`. Bez zaštite bi pod ključem `files/<sha256>` završio neproveren sadržaj, a deduplikacija bi ga dala svakom ko kasnije otpremi pravi fajl sa tim hešom. Zato se veličina i heš proveravaju nad snimkom `verify/{id}`: za njega se nikad ne izdaje potpisan URL i piše ga samo File modul. Provera i kopija u `files/` čitaju isti, nepromenljiv objekat, pa kasniji upis u staging ne može da promeni ono što je provereno. Ispravnost ne zavisi od toga šta `copy` uradi ako se staging prepisuje baš tokom snimanja: heš se računa nad samim snimkom, pa pomešan ili zamenjen sadržaj daje `hash_mismatch`, a ne neproveren blob. Rešenje koristi samo standardne S3 operacije (`CopyObject`, `HeadObject`, `GetObject`, `DeleteObject`) i ne traži posebne sposobnosti implementacije. Cena je jedna dodatna kopija u skladištu po otpremanju (§11).

**Zašto kopija pre transakcije:** kopija u skladištu može da traje dugo, a finalizacija drži brave sesije, člana, otpremanja, foldera i bloba. Da kopija ne bi držala te brave (i konekciju ka bazi), radi se pre transakcije; pod bravom reda `blob` ostaje samo `stat` sa kratkim rokom. Objekat može da nestane između kopije i brave samo ako ga je čišćenje bloba (odluka 49) obrisalo u tom trenutku; čišćenje radi pod istom bravom, pa ga provera otkriva i kopija se ponavlja. Posle commit-a blob ima referencu i čišćenje ga ne briše. Ako aplikacija padne posle kopije a pre commit-a, slušalac se ponavlja pri restartu; kopija je idempotentna (isti verifikovan sadržaj na istom ključu). Kopija posle commit-a bi mogla da ostavi resurs bez sadržaja.

#### Čišćenje neuspelog otpremanja (odluka 57)

Kopija u `files/` može nastati pre nego što finalizacija odbije sesiju, članstvo ili ciljni folder. Zbog toga završetak sa `expired`, kao i nestanak reda `upload` usled brisanja zajednice, zahteva i proveru te kopije. Postupak izvršava isti slušalac `upload.completed`, bez novog događaja ili pozadinskog posla:

1. Ishod `expired` i `upload.rejected` commit-uju se pre čišćenja, u zasebnoj transakciji. Ako reda više nema, nema upisa ishoda ni korisničkog događaja. Pre svakog novog pokušaja rada slušalac prvo primenjuje korak 7a; konačan ishod ne pokreće novo kopiranje.
2. U novoj kratkoj transakciji (`REQUIRES_NEW`), koristeći heš i veličinu iz trajnog događaja, izvršiti `INSERT INTO file.blob AS b (sha256, size_bytes, storage_key) VALUES (:h, :size, :key) ON CONFLICT (sha256) DO UPDATE SET sha256 = b.sha256`. Time se pravi i zaključava nedostajući red ili zaključava postojeći bez promene njegovih metapodataka. Ovo nije objavljivanje resursa.
3. Pod tom bravom zasebnim upitom proveriti `resource_version`: ako postoji referenca, sačuvati objekat i red. Inače obrisati `files/<h>` uz isti kratak rok kao pri čišćenju resursa, pa red `blob`, i commit-ovati. Nepostojeći objekat nije greška. Nova finalizacija istog sadržaja koristi istu bravu i proveru objekta iz koraka 8.
4. Obrisati `staging/<id>` i `verify/<id>`. Greška čišćenja se prosleđuje registru: `upload.completed` ostaje nezavršen i ponavlja se pri restartu. Već commit-ovan ishod otpremanja se ne poništava. Događaj se uspešno završava tek posle čišćenja; njegovi podaci omogućavaju oporavak i bez reda `upload`.

Privremeni kvar dok je otpremanje još `verifying` ne pokreće ovo čišćenje: sadržaj ostaje za nastavak verifikacije. Ograničenje zakasnelog brisanja iz odluke 49 važi i ovde; potpuno rešenje ostaje posle MVP-a.

**Nastavak posle prekida:** stanje je u redu `upload`, trajnom događaju i ključevima skladišta, pa ponovljena isporuka `upload.completed` (restart, §5.3) nastavlja od mesta prekida:

| Prekid posle | Šta radi ponovljena isporuka |
|---|---|
| commit-a `complete`, pre slušaoca | status je `verifying`, red objave postoji → slušalac kreće od koraka 7 |
| snimka, pre provere heša | `verify/{id}` postoji i ceo je (atomičan upis, U4) → koristi se postojeći snimak; heš se računa ponovo |
| kopije u `files/`, pre transakcije ili pre commit-a | finalizacija se ponavlja; `files/<sha256>` postoji, kopija se preskače; provera pod bravom se radi ponovo |
| commit-a ishoda, pre čišćenja | korak 7a: za `completed` samo privremeni ključevi; za `expired` ili nestao red i provera/čišćenje `files/` bez referenci (odluka 57); podaci su u trajnom događaju |
| privremenog kvara skladišta ili baze | status ostaje `verifying`, red objave `FAILED`; nastavak pri restartu (§11) |
| restarta posle isteka U6 (snimak i staging obrisani) | `expired` sa `content_missing` |

Staging objekte i snimke koje niko ne završi briše istek po prefiksu u skladištu (§3.4, U6); neiskorišćeni redovi `upload` ostaju `pending` dok ih `complete` ne označi kao istekle.

#### Tok preuzimanja

```
  1. GET /resources/{id}/download
  2. aktivan član zajednice resursa sa files.read
  3. presign_get(blob.storage_key, ttl = 300 s, response_headers = {
       Content-Disposition: attachment; filename*=<original_name>,
       Content-Type: <mime_type> })
  4. 302 na potpisan URL; pregledač preuzima direktno sa blob.<domen>
```

Ključ je heš, pa ime i tip dolaze iz potpisanih zaglavlja. Posle opoziva ne izdaje se nov URL. Za prethodno izdate GET i PUT URL-ove važe rokovi iz §11 (odluka 43).

#### Folderi

| Radnja | Dozvola | Upis |
|---|---|---|
| pravljenje foldera | `files.write` | `folder` (roditelj iz iste zajednice, §6.13) |
| preimenovanje, premeštanje | (autor i `files.write`) ili `files.manage` | `folder` (novi roditelj iz iste zajednice; provera da ne postane sopstveni potomak) |
| brisanje foldera | (autor i `files.write`) ili `files.manage`; samo prazan (409 inače) | `folder` |
| dodavanje materijala u folder | `files.write` | `folder_item` (resurs iz zajednice foldera, §6.13) |
| uklanjanje iz foldera | (dodavalac i `files.write`) ili `files.manage` | briše `folder_item`, ne resurs |

Svaka radnja objavljuje `folder.changed`.

#### Brisanje resursa (trajno)

```
DELETE /resources/{id}   aktivan član: (otpremalac i files.write) ili files.manage
  File servis, jedna transakcija:
    Auth.lock_session_for_write(user_id, sid)               // opozvana sesija: 401 token_revoked
    g = SELECT guild_id FROM file.resource WHERE id = :id   // bez brave; nema reda: 404 resource_not_found
    manage = Guild.resolve_for_write(user_id, g, files.manage)
    ako nije manage: zahtevati Guild.resolve_for_write(user_id, g, files.write); deny → 403 forbidden
    SELECT created_by FROM file.resource WHERE id = :id AND guild_id = :g FOR UPDATE
      → nema reda: 404 resource_not_found; ako nije manage i created_by != user_id: 403 forbidden
    // Na odbijanje: rollback, bez brisanja i bez događaja. Na uspeh, pod istim bravama:
    DELETE folder_item, resource_version, resource
    događaj resource.deleted {…, blob_sha256[]}        // red blob ostaje

Slušalac čišćenja (resource.deleted), transakcija po h:
  SELECT … FROM file.blob WHERE sha256 = :h FOR UPDATE   → nema reda: kraj
  postoji resource_version sa blob_sha256 = :h           → kraj (sadržaj ponovo u upotrebi)
  delete(files/<h>), kratak rok                          → greška ili istek: rollback, objava FAILED
  DELETE FROM file.blob WHERE sha256 = :h; COMMIT
```

**Zaštita od brisanja ponovo upotrebljenog sadržaja** (odluka 49). FK `resource_version → blob` štiti samo bazu, ne objekat u skladištu. Zato je red `blob` brava za `files/<h>`: finalizacija ga drži od upisa do commit-a, a čišćenje od provere referenci do brisanja objekta. Ako čišćenje dobije bravu prvo, briše objekat i red, a finalizacija zatim pravi nov red; `stat` pod bravom ne nalazi objekat, pa se transakcija poništava i kopija iz `verify/{id}` ponavlja (odluka 55). Ako finalizacija dobije bravu prvo, čišćenje vidi novu referencu i ne briše ništa.

**Granica zaštite** (§11). Brava u bazi ne može da zaustavi zahtev koji je već poslat skladištu. Ako `delete` istekne (kratak rok, kao `stat` u odluci 55), čišćenje se poništava i oslobađa bravu, a ne zna da li je skladište zahtev primilo. Ako se zakasneli `delete` izvrši posle finalizacije istog sadržaja, novi resurs ostaje bez objekta. To traži istek poziva i ponovno otpremanje istog fajla baš u tom razmaku, pa je retko. Sledeće otpremanje istog sadržaja ga popravlja, jer `stat` pod bravom ne nalazi objekat i kopira ga ponovo. Ovo je poznato ograničenje MVP-a; potpuno rešenje, jedinstven ključ objekta po kopiji, planirano je posle MVP-a. Ponovno otpremanje može vratiti sadržaj, ali nije garantovan automatski oporavak.

**Oporavak kad baza uspe, a skladište ne.** Brisanje resursa i `resource.deleted` su u istoj transakciji (§5.3), a red `blob` se briše tek posle objekta, pa red bez referenci ostaje zapis da objekat čeka brisanje. Ako `delete` ne uspe, transakcija čišćenja se poništava, a objava ostaje `FAILED` i ponavlja se pri restartu (§11). Ako je objekat obrisan, a commit nije stigao, ponovljeno čišćenje briše nepostojeći ključ (nije greška) i red. Do tada objekat samo zauzima mesto, jer resurs ne postoji.

Prilozi u porukama koje pokazuju na obrisan resurs dobijaju od `File.describe` oznaku `Deleted`; preuzimanje vraća 404 `resource_deleted`.

`guild.deleted` → slušalac radi u dva koraka, jer zasebna transakcija čišćenja ne vidi brisanje koje još nije commit-ovano:

1. u sopstvenoj transakciji (`REQUIRES_NEW`) briše sve u šemi `file` po `guild_id`, osim redova `blob`, i commit-uje;
2. zatim za svaki red `blob` bez referenci (upit nad indeksom `blob_sha256`, §6.11) izvršava gornje čišćenje, svaki heš u svojoj transakciji.

Greška skladišta u koraku 2 baca izuzetak, pa objava ostaje `FAILED`. Pri ponovnoj isporuci korak 1 nema šta da briše, a korak 2 nalazi preostale redove `blob` bez referenci.

#### Konkurentnost

Bajtovi nisu u putanji zahteva: potpisan URL prepušta prenos skladištu fajlova. Bajtove čita samo slušalac verifikacije; broj istovremenih verifikacija ograničava izvršilac (executor) slušalaca (predlog: 2). `INSERT … ON CONFLICT DO UPDATE` nad `blob` čini istovremena otpremanja istog sadržaja bezbednim i serijalizuje ih sa čišćenjem istog heša. Konkurentne `complete` pozive i ponovljene isporuke istog otpremanja serijalizuje red `upload` (uslovni `UPDATE` u `complete`, `FOR UPDATE` u finalizaciji), pa nastaje najviše jedan resurs.

---

### 7.5. Real-time

**Opseg:** WebSocket konekcije, pretplate na kanale, dostava događaja, prisustvo. Modul nema tabele; sve stanje je u memoriji instance.

```
Real-time modul
├── Veze        (životni ciklus konekcije, stanje po konekciji)
├── Pretplate   (mapa kanal → konekcije)
├── Dostava     (slušalac događaja → konekcije)
└── Prisustvo   (ko je na mreži)
```

#### Životni ciklus konekcije

```
Povezivanje:
  1. Klijent otvara WS ka /ws
  2. Prvi okvir u roku od 5 s: {type: "auth", token}
     (ne kao query parametar — završio bi u logovima proxy-ja)
  3. Auth.verify_access(token): potpis, istek, opoziv
  4. conn_id; stanje {account_id, sid, token_exp, pretplate} u memoriji
  5. Prisustvo: dodati konekciju; ako je prva za korisnika → presence online
     članovima njegovih zajednica
  6. {type: "ready", conn_id}; pokrenuti otkucaj srca

Otkucaj srca: server šalje ping svakih 30 s; bez pong-a u 10 s → zatvoriti (4003)

Ponovna autentifikacija: klijent šalje {type: "auth", token} pre token_exp;
  bez nje → zatvoriti (4005)

Pretplata:
  1. {type: "subscribe", channel_id, after_seq?}
  2. Proveriti važenje sesije (opozvana: zatvoriti 4006); Guild.get_channel + Guild.resolve(user, guild, read) → deny: {type: "error", code: "forbidden"}
  3. dodati u mapu channel_id → conn_id
  4. {type: "subscribed", channel_id, last_seq}
     ako je last_seq > after_seq, klijent nadoknađuje preko REST-a

Prekid: ukloniti iz mapa; ako korisnik nema više konekcija → presence offline
```

#### Dostava

```
message.posted / edited / deleted     → konekcije pretplaćene na kanal
read_state.updated                    → konekcije tog korisnika
channel.created / updated / deleted, folder.changed, resource.*  → konekcije aktivnih članova zajednice
upload.rejected                       → konekcije otpremaoca
```

Dostava upisuje okvir `{type: "event", name, data}` u bafer svake konekcije **bez blokiranja**.

Pretplata određuje kandidate za dostavu, ne dokazuje pravo pristupa. Korutina za slanje, posle vađenja okvira iz bafera i neposredno pre predaje transportu, proverava istek tokena, sesiju (`Auth.check_session`) i pravo primaoca za ciljnu zajednicu (`read` za kanale, `files.read` za materijale). Bafer čuva kontekst za tu proveru, uključujući `guild_id` za korisničke događaje poput `read_state.updated` i `upload.rejected`. Za `presence` primalac i dalje mora deliti aktivnu zajednicu sa korisnikom čije se prisustvo šalje. Provera obuhvata i odgovor `subscribed` koji nosi `last_seq`. Za okvire vezane za kanal (`message.*`, `channel.created`, `channel.updated`, `subscribed`) provera obuhvata i postojanje kanala (`Guild.get_channel`); za obrisan kanal okvir se odbacuje, a postojeća pretplata uklanja uz `unsubscribed {reason: channel_deleted}` (§5.9). Okvir `channel.deleted` je izuzetak: za njega se proverava samo `read` primaoca u zajednici, ne postojanje kanala, pa ga dobijaju i članovi koji kanal nisu otvorili. Okvir već predat transportu nije moguće povući.

Ako slušalac `member.left` ili `session.revoked` zakaže, naredna zaštićena dostava ipak prolazi ovu proveru. Po gubitku članstva server odbacuje neposlate okvire pogođene zajednice, uklanja njene pretplate i šalje `unsubscribed`; ostale zajednice ostaju dostupne. Po opozivu sesije odbacuje bafer i zatvara vezu kodom `4006`. I na neaktivnoj vezi server proverava sesiju i pretplate pri svakom redovnom otkucaju (30 s). To je rok za otkrivanje na neaktivnoj vezi, ne dozvola za dostavu još 30 s. Ako baza nije dostupna, server ne šalje zaštićeni okvir i zatvara vezu kodom `1011`.

#### Reakcija na upravljačke događaje

| Događaj | Reakcija |
|---|---|
| `session.revoked` | zatvoriti konekcije sesije (4006) |
| `member.left` | ukloniti pretplate korisnika na kanale zajednice → `unsubscribed {reason}` |
| `member.role_changed` | ponovo razrešiti `read` za pretplate korisnika u zajednici; bez `read` → `unsubscribed {reason: forbidden}` |
| `channel.deleted` | dostaviti `channel.deleted` konekcijama aktivnih članova zajednice; ukloniti sve pretplate kanala → `unsubscribed {reason: channel_deleted}` |
| `guild.deleted` | ukloniti sve pretplate zajednice → `unsubscribed {reason: guild_deleted}` |

#### Prisustvo

- Skup korisnika na mreži je u memoriji; izvor istine je otvorena konekcija, a otkucaj srca hvata mrtve konekcije.
- Promena (prva konekcija ili poslednji prekid) šalje `presence {user_id, online}` konekcijama korisnika koji dele zajednicu (`Guild.list_user_guilds` + `list_members`).
- Za `GET /guilds/{g}/members` **API sloj** prvo poziva `Guild.resolve(user_id, g, read)`, sa identitetom iz proverene sesije i zajednicom iz putanje. Na `deny` odmah vraća `403 forbidden`, bez čitanja članova ili prisustva. Na `allow` poziva `Guild.list_members(g)` i prosleđuje samo dobijene identifikatore u `Realtime.filter_online(user_ids)`, pa svakom članu dodaje `online`. `online` nije podatak Guild modula; Guild ne zna za Real-time, jer bi poziv Guild → Real-time sa postojećim Real-time → Guild napravio ciklus (§4.3).
- Posle restarta skup je prazan i puni se kako se klijenti ponovo povezuju. Prisustvo ne ide kroz outbox: to je prolazno stanje.

#### Konkurentnost

Svaka konekcija ima korutinu sa ograničenim baferom za slanje (predlog: 256 okvira).

**Ključna invarijanta:** dostava nikad ne blokira — spor klijent ne usporava ostale. Kad bafer preplavi, konekcija se zatvara (4007), a klijent se ponovo povezuje i nadoknađuje po `seq`. Prekid je jeftin jer je nadoknada ugrađena.

---

## 8. Interfejsi

Tri sloja: unutrašnji API-ji modula (pozivi u procesu), događaji (§5.7) i spoljni API ka klijentu (REST + WebSocket).

### 8.1. Unutrašnji API-ji modula

```
Auth
  verify_access(token) → {account_id, sid}       // potpis + istek + opoziv (PK upit)
                                                  //   greške: TokenInvalid, TokenExpired, TokenRevoked
  check_session(account_id, sid) → važi | TokenRevoked   // bez zaključavanja; za WS
  lock_session_for_write(account_id, sid) → važi | TokenRevoked   // u transakciji upisa (§7.2)
  revoke_sessions(account_id)                     // blokada naloga

Users
  create_profile(user_id, display_name)           // samo Auth, u transakciji registracije;
                                                  //   ArchUnit proverava da ga ne zove niko drugi
  get_profiles(user_ids[]) → [{user_id, display_name}]   // bez provere dozvole; pozivalac ju je razrešio

Guild
  resolve(user_id, guild_id, action) → allow | deny     // čitanje, bez zaključavanja
  resolve_for_write(user_id, guild_id, action) → allow | deny   // ista pravila, uz zaključavanje (§7.2)
  get_channel(channel_id) → {channel_id, guild_id, type, name} | NotFound
  lock_channel_for_write(channel_id) → {guild_id} | NotFound   // FOR KEY SHARE u transakciji
                                                        //   pozivaoca; čeka ga samo brisanje kanala (§7.2)
  list_members(guild_id) → [{user_id, role}]            // aktivni članovi; ne proverava pravo pozivaoca
  list_user_guilds(user_id) → [guild_id]                // prisustvo
  is_active_member(user_id, guild_id) → bool
  shares_guild(user_id_a, user_id_b) → bool             // oba aktivni članovi bar jedne iste
                                                        //   zajednice; za GET /users/{id}

Message
  last_seq(channel_id) → bigint                         // za WS `subscribed`; 0 dok `channel_state` ne postoji

Real-time
  filter_online(user_ids[]) → [user_id]                 // presek sa skupom u memoriji;
                                                        //   bez baze, bez blokiranja

File
  authorize_attach(user_id, guild_id, resource_ids[])
      → [{resource_id, version_id, name, size_bytes, mime_type}]
      // Invalid(resource_id): ne postoji, druga zajednica ili pozivalac nema files.read
  describe(resource_ids[]) → [{resource_id, name, size_bytes, mime_type} | Deleted]
```

Ko koga sme da zove: §4.3. Dve rute spaja API sloj, jer vlasnici podataka ne smeju da zovu jedan drugog: `GET /users/{id}` = `Guild.shares_guild` + `Users.get_profiles`; `GET /guilds/{g}/members`: `Guild.resolve(user_id, g, read)` → `deny`: `403 forbidden`; `allow`: `Guild.list_members(g)` pa `Realtime.filter_online(user_ids)`.

### 8.2. REST

**Konvencije**

- Prefiks `/api/v1`; JSON; id-evi UUIDv7; vreme ISO 8601 u UTC.
- `Authorization: Bearer <access_token>` na svim rutama osim registracije, prijave i obnove.
- Liste koriste `limit` i kursor (`before_seq` / `after_seq` za poruke, `before` za ostalo).
- Idempotentnost slanja poruke: `client_id` u telu.
- Sve zaštićene radnje nad sadržajem zajednice zahtevaju aktivno članstvo u zajednici ciljnog objekta, uz uslov iz kolone „Dozvola“. Autorstvo, vlasništvo i prethodni početak otpremanja nisu izuzeci.
- Greške: §9.

| Modul | Metoda i putanja | Svrha | Dozvola |
|---|---|---|---|
| Auth | `POST /auth/register` | 201, prazno telo, bez prijave | — |
| | `POST /auth/login` | 200, telo `{"access_token": "…"}` i kolačić `refresh_token` | — |
| | `POST /auth/refresh` | obnova (kolačić) | — |
| | `POST /auth/logout` | opoziv tekuće sesije | prijavljen |
| | `GET /auth/sessions` | moji uređaji | prijavljen |
| | `DELETE /auth/sessions/{id}` | „ubij sesiju" | vlasnik sesije |
| Users | `GET /users/me`, `PATCH /users/me` | profil (`display_name`) | prijavljen |
| | `GET /users/{id}` | javni profil | dele zajednicu (`Guild.shares_guild`, proverava API sloj) |
| Guild | `POST /guilds` | kreiranje (+ uloge + „opšte") | prijavljen |
| | `GET /guilds` | moje zajednice | prijavljen |
| | `DELETE /guilds/{g}?confirm=true` | trajno brisanje | Vlasnik |
| | `GET /guilds/{g}/channels` | lista kanala | `read` |
| | `POST /guilds/{g}/channels` | nov kanal | `channel.create` |
| | `PATCH /channels/{c}`, `DELETE /channels/{c}` | ime, pozicija / brisanje | `channel.manage` |
| | `GET /guilds/{g}/members` | članovi i uloge (Guild) + `online` (Real-time), spaja API sloj | API sloj prvo zove `Guild.resolve(user_id, g, read)`; `deny` → `403 forbidden` |
| | `PUT /guilds/{g}/members/{u}/role` | dodela uloge | `member.manage` (Administrator: Vlasnik) |
| | `DELETE /guilds/{g}/members/{u}` | uklanjanje člana | `member.manage` |
| | `DELETE /guilds/{g}/members/me` | napuštanje | član (ne Vlasnik) |
| | `POST /guilds/{g}/invites` | nov poziv | `invite.create` |
| | `DELETE /invites/{code}` | opoziv poziva | `invite.create` |
| | `POST /invites/{code}/join` | pridruživanje: 201 nov član ili povratak iz `left`; 200 već aktivan član (§7.2) | prijavljen |
| Message | `GET /channels/{c}/messages?before_seq=&after_seq=&limit=` | istorija / nadoknada | `read` |
| | `POST /channels/{c}/messages` | slanje | `write` |
| | `PATCH /messages/{id}` | izmena | autor i `write` |
| | `DELETE /messages/{id}` | brisanje | (autor i `write`) ili `message.manage` |
| | `PUT /channels/{c}/read` `{seq}` | oznaka pročitanog | `read` |
| | `GET /guilds/{g}/unread` | kanali sa nepročitanim | `read` |
| File | `POST /files/uploads` | početak otpremanja | `files.write` |
| | `POST /files/uploads/{id}/upload-url` | nov potpisan URL | otpremalac i `files.write` |
| | `POST /files/uploads/{id}/complete` | završetak: 202 / 200 / 410 po stanju (§7.4) | otpremalac i `files.write` |
| | `GET /files/uploads/{id}` | `status`, `failure_reason`, `resource_id` (§7.4) | otpremalac i `files.read` |
| | `GET /guilds/{g}/folders` | folderi na vrhu | `files.read` |
| | `GET /guilds/{g}/folders/{f}` | sadržaj foldera | `files.read` |
| | `POST /guilds/{g}/folders` | nov folder | `files.write` |
| | `PATCH /folders/{f}`, `DELETE /folders/{f}` | preimenovanje, premeštanje / brisanje praznog | (autor i `files.write`) ili `files.manage` |
| | `PUT /folders/{f}/items/{resource}` | dodavanje u folder | `files.write` |
| | `DELETE /folders/{f}/items/{resource}` | uklanjanje iz foldera | (dodavalac i `files.write`) ili `files.manage` |
| | `GET /resources/{id}` | metapodaci | `files.read` |
| | `GET /resources/{id}/download` | 302 na potpisan URL | `files.read` |
| | `DELETE /resources/{id}` | trajno brisanje | (otpremalac i `files.write`) ili `files.manage` |

API ne izlaže ništa što model ne podržava: izmenu definicija uloga, verzije resursa, prenos vlasništva, pretragu.

#### Kreiranje i listanje zajednica (T08, odluka 63)

`POST /guilds` prima `{"name":"Sekcija"}`. Vlasnik je korisnik iz proverene sesije. Naziv je obavezan string prema §6.5. Neispravan zahtev vraća `400 invalid_request` bez upisa i bez objave događaja. Posle potvrde transakcije odgovor je `201 Created` sa poljima `guild_id`, `name` (sačuvani naziv) i `channel_id` (ID kanala „opšte”).

`GET /guilds` vraća `200 OK` i objekat sa poljima `items` i `next_before`. Svaka stavka sadrži `guild_id` i `name`. Lista obuhvata samo aktivna članstva pozivaoca, opadajuće po UUIDv7 zajednice.

- `limit` je ceo broj od 1 do 100, podrazumevano 20. Neispravna vrednost daje `400 invalid_request`.
- Za sledeću stranicu klijent šalje prethodni `next_before` kao `before`. Uključuju se samo zajednice sa ID-jem manjim od kursora. Neispravan UUID daje `400 invalid_id`.
- Ako postoji još rezultata, `next_before` je ID poslednje vraćene zajednice. Inače je `null`, čak i kada poslednja stranica ima tačno `limit` stavki. Prazna lista je `{"items":[],"next_before":null}`.

### 8.3. WebSocket (`/ws`)

Okviri su JSON `{type, ...}`. Klijent šalje samo kontrolne okvire; sve što menja podatke ide REST-om (jedan put pisanja, jedan skup provera).

| Smer | `type` | Sadržaj |
|---|---|---|
| klijent → server | `auth` | `token` (prvi okvir i ponovo pre isteka) |
| | `subscribe` | `channel_id, after_seq?` |
| | `unsubscribe` | `channel_id` |
| | `pong` | — |
| server → klijent | `ready` | `conn_id` |
| | `subscribed` | `channel_id, last_seq` |
| | `unsubscribed` | `channel_id, reason` (`left`, `removed`, `forbidden`, `channel_deleted`, `guild_deleted`) |
| | `event` | `name` (iz §5.7), `data` |
| | `presence` | `user_id, online` |
| | `ping` | — |
| | `resync` | — (klijent nadoknađuje po `seq` za sve pretplate) |
| | `error` | `code, detail` (npr. `forbidden` za pretplatu) |

Kodovi zatvaranja: §9.4.

### 8.4. Verzionisanje i kompatibilnost

- REST: odgovori se šire dodavanjem polja; klijent ignoriše nepoznata polja. Nekompatibilna promena = `/api/v2`.
- Događaji: §5.8.
- Unutrašnji API-ji nemaju verzije (isti binarni fajl), ali su ugovor pod proverama iz §10.1.

---

## 9. Obrada grešaka

### 9.1. Format odgovora

Struktura po uzoru na RFC 9457 (Problem Details for HTTP APIs), `Content-Type: application/problem+json`:

```json
{
  "status": 404,
  "code": "channel_not_found",
  "title": "Kanal nije pronađen",
  "detail": "Kanal ne postoji ili je obrisan."
}
```

| Polje | Tip | Namena |
|---|---|---|
| `status` | number | HTTP status |
| `code` | string | mašinski kod; **frontend se grana samo po njemu** |
| `title` | string | kratak naslov za prikaz |
| `detail` | string | objašnjenje za korisnika |
| dodatna polja | — | po kodu, npr. `resource_id`, `max`, `retry_after` |

Odgovor nikad ne sadrži stack trace, SQL ni interne id-eve sesija. Pun opis greške ide u log sa id-jem zahteva, koji se vraća u zaglavlju `X-Request-Id`.

### 9.2. Mapiranje grešaka

Moduli bacaju tipizirane greške; samo API sloj (`@RestControllerAdvice`) ih pretvara u HTTP odgovor.

| Greška modula | HTTP |
|---|---|
| `Invalid` (format) | 400 |
| `TokenInvalid`, `TokenExpired`, `TokenRevoked`, `InvalidCredentials` | 401 |
| `Forbidden`, `AccountDisabled` | 403 |
| `NotFound` | 404 |
| `Conflict` | 409 |
| `Gone` | 410 |
| `TooLarge` | 413 |
| `Unprocessable` (validacija sadržaja) | 422 |
| `RateLimited` | 429 |
| `DependencyUnavailable` (baza; skladište fajlova kao `StorageUnavailable`) | 503 |
| `InsufficientStorage` (`StorageFull` iz `BlobStore`-a) | 507 |
| neočekivan izuzetak | 500 |

### 9.3. Katalog REST grešaka

| Status | `code` | Uslov | Modul |
|---|---|---|---|
| 400 | `invalid_id` | id nije ispravan UUID | svi |
| 400 | `invalid_request` | neispravan JSON, nedostaje obavezno polje, pogrešan tip ili vrednost van pravila iz §7.1, neispravan naziv zajednice (§6.5) ili `limit` za listu zajednica (§8.2) | svi |
| 401 | `unauthenticated` | nema `Authorization` zaglavlja | API sloj |
| 401 | `invalid_credentials` | pogrešna lozinka ili nepoznat email (ista poruka i vreme) | Auth |
| 401 | `token_invalid` | neispravan format ili potpis pristupnog tokena, ili nepoznat `kid`; isti javni opis | Auth |
| 401 | `token_expired` | istekao access token → klijent obnavlja | Auth |
| 401 | `token_revoked` | sesija je istekla ili je opozvana (uključujući opoziv pri blokadi naloga), ili je refresh token nepoznat | Auth |
| 403 | `account_disabled` | samo pri prijavi blokiranog naloga sa ispravnim kredencijalima | Auth |
| 403 | `forbidden` | nije aktivan član zajednice ili nema dozvolu za radnju | Guild (preko svih) |
| 404 | `channel_not_found` | kanal ne postoji | Guild, Message |
| 404 | `guild_not_found` | zajednica ne postoji | Guild |
| 404 | `message_not_found` | poruka ne postoji | Message |
| 404 | `folder_not_found` | folder ne postoji ili je u drugoj zajednici (§6.13) | File |
| 404 | `resource_not_found` | resurs ne postoji ili je u drugoj zajednici (§6.13) | File |
| 404 | `resource_deleted` | preuzimanje obrisanog materijala | File |
| 404 | `upload_not_found` | otpremanje ne postoji | File |
| 409 | `email_taken` | email već postoji | Auth |
| 409 | `owner_cannot_leave` | Vlasnik napušta zajednicu | Guild |
| 409 | `role_name_taken` | duplo ime uloge | Guild |
| 409 | `folder_name_taken` | isti naziv u istom roditelju | File |
| 409 | `folder_not_empty` | brisanje foldera sa sadržajem | File |
| 409 | `folder_cycle` | premeštanje u sopstvenog potomka | File |
| 409 | `message_deleted` | izmena obrisane poruke | Message |
| 409 | `upload_not_pending` | nov URL za otpremanje u stanju `verifying` ili `completed` | File |
| 410 | `invite_invalid` | poziv istekao ili opozvan, i za već aktivnog člana | Guild |
| 410 | `upload_expired` | `complete` ili nov URL za otpremanje posle roka ili posle neuspele verifikacije (`failure_reason`) | File |
| 413 | `file_too_large` | veličina iznad maksimuma, pre prenosa | File |
| 422 | `content_too_long` | poruka duža od 4.000 znakova (`max`) | Message |
| 422 | `message_empty` | ni teksta ni priloga | Message |
| 422 | `attachment_invalid` | prilog ne postoji, druga zajednica ili nema `files.read` (`resource_id`) | Message |
| 422 | `read_seq_invalid` | `seq` oznake pročitanog je negativan ili veći od poslednje poruke kanala (`last_seq`) | Message |
| 429 | `rate_limited` | ograničenje brzine (`retry_after`; za prijavu u sekundama prema §7.1) | Auth, Message |
| 500 | `internal_error` | neočekivana greška | svi |
| 503 | `database_unavailable` | baza nedostupna ili istek čekanja na konekciju | svi |
| 503 | `storage_unavailable` | skladište fajlova nedostupno | File |
| 507 | `storage_full` | nema mesta u skladištu, pre prenosa | File |

**Greške koje ne dolaze od aplikacije:**

| Uslov | Ko odgovara | Ponašanje klijenta |
|---|---|---|
| potpisan URL istekao | skladište fajlova (kod S3: 403) | zatraži nov URL (`/upload-url`) |
| veličina pri upisu ne odgovara potpisu | skladište fajlova odbija | prijavi grešku, ponovi otpremanje |
| heš ili veličina ne odgovaraju, nedostaje sadržaj, opozvano pravo, obrisan ciljni folder | događaj `upload.rejected` preko WS i `status = expired` u `GET /files/uploads/{id}` | prikaži razlog iz `failure_reason` (§7.4) |

### 9.4. WebSocket kodovi zatvaranja

| Kod | Razlog | Šta klijent radi |
|---|---|---|
| 4001 | `auth_timeout` — auth okvir nije stigao u 5 s | obnovi token, poveži se jednom ponovo |
| 4002 | `auth_invalid` — neispravan token | obnovi token, poveži se jednom ponovo; ako opet → prijava |
| 4003 | `heartbeat_timeout` — nema pong-a | ponovno povezivanje sa rastućim razmakom |
| 4004 | `frame_too_large` | greška klijenta; poveži se ponovo, prijavi u log |
| 4005 | `token_expired` — nije stigla nova auth poruka | obnovi token, poveži se ponovo |
| 4006 | `session_revoked` | **bez ponovnog povezivanja**; odvedi na prijavu |
| 4007 | `slow_consumer` — bafer pun | ponovno povezivanje + nadoknada po `seq` |
| 1011 | privremeno nije moguće proveriti pristup | ponovno povezivanje sa rastućim razmakom; nije odjava |
| 1006 / mreža | prekid veze, restart servera | ponovno povezivanje sa rastućim razmakom + nadoknada |

Rastući razmak (predlog): 1 s, 2 s, 4 s… do 30 s, sa slučajnim odstupanjem ±20% da se posle restarta svi klijenti ne vrate u istom trenutku.

### 9.5. Ponašanje frontenda

| Situacija | Ponašanje |
|---|---|
| Server nedostupan (nema odgovora) | traka „Nema veze sa serverom. Pokušavam ponovo…"; zahtevi za čitanje se ponavljaju; slanje poruke ostaje u redu sa istim `client_id` |
| 401 `token_invalid` | bez automatske obnove ili ponavljanja zahteva |
| 401 `token_expired` | jedna obnova (`/auth/refresh`), zatim ponovo isti zahtev |
| 401 `token_revoked` ili neuspela obnova | brisanje stanja, stranica za prijavu |
| 403 `forbidden` | poruka „Nemate pristup"; ako je zajednica nestala iz liste, osvežiti listu zajednica |
| 404 | poruka iz `detail` umesto sadržaja; ukloniti stavku iz lokalnog stanja |
| 409, 410, 413, 422 | poruka iz `detail` uz polje na koje se odnosi |
| 422 `read_seq_invalid` | bez poruke korisniku; ponovo učitati poslednju stranu kanala i poslati najveći `seq` sa nje, a ako je strana prazna, ne slati ništa; najviše jedan ponovni pokušaj (§7.3) |
| 429 | poruka i ponovni pokušaj posle `retry_after` (pri prijavi u sekundama, §7.1) |
| 500, 503 | poruka „Privremena greška. Pokušajte ponovo."; čitanja se ponavljaju sa rastućim razmakom |
| WS prekid | indikator „Veza uživo je prekinuta. Povezujem se ponovo…" i postupak iz §9.4 |
| WS `resync` | nadoknada po `seq` za sve pretplaćene kanale |
| Rupa u `seq` | nadoknada `after_seq` za taj kanal |

### 9.6. Matrica za testiranje

| Scenario | Uzrok | Očekivan odgovor | Očekivano ponašanje frontenda |
|---|---|---|---|
| Neispravan id | loš format u putanji | 400 `invalid_id` | poruka o neispravnom zahtevu |
| Bez tokena | poziv bez prijave | 401 `unauthenticated` | prijava |
| Pogrešni kredencijali | `POST /auth/login` sa pogrešnom lozinkom blokiranog naloga ili nepoznatim emailom | 401 `invalid_credentials` | ista poruka o neispravnim kredencijalima |
| Prijava blokiranog naloga | `POST /auth/login` sa ispravnim emailom i lozinkom blokiranog naloga | 403 `account_disabled` | prikazuje poruku o blokadi na stranici za prijavu |
| Obnova posle blokade naloga | prijaviti se dok je nalog aktivan, blokirati nalog, zatim pozvati `POST /auth/refresh` sa sačuvanim kolačićem opozvane sesije | 401 `token_revoked` | briše stanje sesije i vraća korisnika na prijavu |
| Neispravan token | nečitljiv token, nepoznat ključ ili neispravan potpis čak i uz prošli `exp` | 401 `token_invalid`, pre čitanja sesije | bez zahteva za obnovu |
| Istekao token | prošlo 15 min | 401 `token_expired` | obnova i ponovljen zahtev, bez vidljive greške |
| Opozvana sesija | „ubij sesiju" na drugom uređaju | 401 `token_revoked`; WS 4006 | prijava, bez ponovnog povezivanja |
| Ne-član | tuđa zajednica | 403 `forbidden` | „Nemate pristup" |
| Uklonjen član | administrator ga uklonio | WS `unsubscribed`; REST 403 | zajednica nestaje iz liste |
| Nepostojeći kanal | obrisan kanal | 404 `channel_not_found` | poruka, kanal uklonjen iz liste |
| Nepostojeći folder | obrisan folder | 404 `folder_not_found` | poruka, povratak na roditelja |
| Predugačka poruka | > 4.000 znakova | 422 `content_too_long` | poruka uz polje za unos |
| Ponovljeno slanje | mreža pala posle slanja | 200 sa istom porukom | jedna poruka, bez duplikata |
| Prevelik fajl | iznad maksimuma | 413 `file_too_large` | poruka pre prenosa |
| Pogrešan heš | izmenjen fajl tokom prenosa | `upload.rejected` preko WS | poruka i ponuda ponovnog otpremanja |
| Istek otpremanja | `complete` posle 1 h | 410 `upload_expired` | ponovno otpremanje |
| Ponovljen `complete` | dvostruki klik, ponovljen zahtev | 202 dok traje provera, zatim 200 sa istim `resource_id` | jedna stavka, bez duplikata |
| Kanal obrisan tokom slanja | brisanje commit-ovano pre upisa | 404 `channel_not_found` | kanal uklonjen iz liste; tekst ostaje u polju za unos |
| Izmena obrisane poruke | drugi korisnik obrisao poruku | 409 `message_deleted` | prikaz „poruka je obrisana" |
| Baza nedostupna | prekid veze sa PostgreSQL | 503 `database_unavailable` | privremena greška, ponavljanje |
| Skladište nedostupno | skladište fajlova ne odgovara | 503 `storage_unavailable` | poruka o nedostupnosti fajlova; poruke rade |
| Server isključen | nema odgovora | — | traka „Nema veze" |
| Prekid WS | mreža ili restart | `CloseEvent` 1006 | ponovno povezivanje + nadoknada |
| Spor klijent | ne čita okvire | WS 4007 | ponovno povezivanje + nadoknada |
| Uspešan zahtev | postojeći kanal | 200 sa podacima | lista poruka |

---

## 10. Provera arhitekture i performansi

### 10.1. Fitness funkcije

Fitness funkcija je automatski test koji proverava da kod i dalje poštuje arhitekturno pravilo. Sve rade u CI-u (Continuous Integration, automatsko pokretanje testova pri svakoj izmeni); pad blokira spajanje u glavnu granu.

| Pravilo | Provera |
|---|---|
| **Granice modula** | `ApplicationModules.of(App::class.java).verify()` (Spring Modulith): nema pristupa `internal` paketima drugih modula, nema ciklusa među modulima |
| **Dozvoljene zavisnosti** | ArchUnit test prema tabeli iz §4.3 (npr. File ne zavisi od Message; Users nema nijednu izlaznu zavisnost; Guild ne zavisi od `app.realtime`) |
| **Uske tačke poziva** | ArchUnit: `Users.create_profile` zove samo `app.auth`; `Realtime.filter_online` i `Guild.shares_guild` zove samo API sloj. Integracioni testovi: `GET /users/{id}` bez zajedničke zajednice → 403 `forbidden`; `GET /guilds/{g}/members`: prijavljen korisnik bez `read` u ciljnoj zajednici (uključujući nečlana i bivšeg člana) → `403 forbidden`, bez poziva `list_members` i `filter_online`; sa `read` i praznim skupom prisustva → 200 i svi `online = false` |
| **Modul samo u svojoj šemi** | ArchUnit: repozitorijumi modula su samo u njegovom paketu; integracioni test pokreće modul (`@ApplicationModuleTest`) sa korisnikom baze koji ima prava samo na šemu modula i na tabelu `platform.event_publication` (registar događaja je čita pri startu i upisuje u nju u transakciji modula, §5.2; odluka 62) |
| **Nema FK između šema** | posle svih migracija upit nad katalogom (vidi niže) mora vratiti 0 redova |
| **Objava događaja samo u transakciji** | test: svaki servis koji objavljuje trajni događaj je `@Transactional`; integracioni test za svaki tok proverava da je red u `platform.event_publication` nastao i nestao |
| **Idempotentni slušaoci** | za svaki `@ApplicationModuleListener`: isti događaj isporučen 2× → stanje baze isto kao posle 1× |
| **Događaj se ne gubi pri padu** | test: slušalac baca izuzetak → red ostaje `FAILED`; posle restarta konteksta isporučen i obrisan |
| **Napuštanje i uklanjanje člana (odluka 53)** | Dve konkurentne transakcije napuštaju isto članstvo: jedna promena i jedan `member.left`, drugi zahtev vidi `left`. Uklanjanje člana pokrenuti istovremeno sa brisanjem zajednice u oba redosleda: drugi zahtev čeka na red zajednice; ako je zajednica obrisana, dobija 404. Nijedan od ovih scenarija ne završava se greškom međusobnog čekanja ili odgovorom 500. |
| **Brisanje resursa i opoziv (odluka 54)** | Ako opoziv sesije ili uklanjanje otpremaoca prvi bude potvrđen, `DELETE /resources/{id}` vraća 401 odnosno 403; resurs ostaje i nema `resource.deleted`. Aktivan član sa `files.write` ne može da obriše tuđi resurs; otpremalac sa `files.write` ili član sa `files.manage` može. |
| **Upis i konkurentni opoziv** | Dve transakcije: ako opoziv sesije, uklanjanje člana ili oduzimanje potrebne dozvole prvi dobije bravu i bude potvrđen, slanje ne menja `last_seq` i ne upisuje poruku ni događaj. Ako slanje prvo zaključa redove sesije i člana, promena prava čeka kraj upisa. |
| **Opoziv bez uspešnog slušaoca** | izazvati pad slušaoca `member.left` odnosno `session.revoked`; bez restarta proveriti REST 403/401, novu WS pretplatu, odbacivanje zaštićenog okvira već u baferu i čišćenje neaktivne veze pri otkucaju. Druga zajednica odnosno druga sesija ostaje dostupna. Pri nedostupnoj bazi nema dostave. |
| **Autorstvo ne čuva pristup** | bivši član ne može izmeniti svoju poruku, obrisati svoj resurs, dobiti nov URL ni pozvati `complete`. Zaustaviti verifikaciju posle `202`, potvrditi uklanjanje ili opoziv sesije, pa nastaviti: resurs ne nastaje. |
| **Rok već izdatog URL-a** | proveriti da aplikacija posle opoziva ne izdaje nov URL i da skladište odbija nove zahteve po prvobitnom isteku potpisa: GET posle 300 s, a PUT za `staging/` posle 15 min od izdavanja (§11). |
| **`seq` bez rupa** | 50 konkurentnih slanja u isti kanal → `seq` 1…50, bez rupa i duplikata |
| **Zakasneli događaji kanala** | isporučiti `channel.deleted` pa `channel.created` istog kanala, obrnuto i istovremeno: nema reda `channel_state`; WS klijent ne dobija `channel.created` posle `channel.deleted` (§5.9). Aktivan član koji kanal nije otvorio dobija `channel.deleted`; nečlan ga ne dobija |
| **Brisanje kanala tokom upisa** | zaustaviti slanje posle `resolve_for_write`, commit-ovati brisanje kanala, nastaviti: 404, nema `seq`-a, poruke ni događaja. Obrnuto: brisanje čeka commit poruke, a slušalac `channel.deleted` je briše. Isto za izmenu, brisanje i oznaku pročitanog |
| **Revizija poruke** | dve konkurentne izmene i izmena uz brisanje: `revision` strogo raste, izmena obrisane → 409. Test klijenta: događaji obrnutim redom i posle REST snimka → konačno stanje ima najveću reviziju; obrisana ostaje obrisana |
| **Konkurentan `complete`** | 10 istovremenih poziva → jedan `upload.completed`, jedan resurs; poziv posle ishoda vraća isto stanje bez novog događaja |
| **Prepis staging-a posle `complete`** | posle snimka PUT drugog sadržaja na isti URL: resurs ima verifikovan sadržaj ili ishod je `hash_mismatch`; pod `files/<sha256>` nikad nije neproveren sadržaj |
| **Nastavak verifikacije** | prekid procesa na svakoj tački iz tabele §7.4 → posle restarta tačno jedan ishod (`completed` ili `expired` sa razlogom), bez duplog resursa |
| **Trajnost tipa fajla** | započeti otpremanje sa `mime_type`, restartovati aplikaciju, obnoviti URL i završiti otpremanje: `content_type` potpisa i `resource_version.mime_type` odgovaraju početnoj vrednosti. Ponoviti restart posle `complete`; finalizacija koristi sačuvani tip, bez ponovnog slanja metapodataka od klijenta |
| **Kopija van brava (odluka 55)** | zadržati `copy` u skladištu tokom finalizacije: opoziv sesije i uklanjanje otpremaoca se commit-uju bez čekanja, a finalizacija zatim daje `access_revoked`. Obrisati `files/<sha256>` između kopije i brave: provera pod bravom ga ne nalazi, kopija se ponavlja i resurs ima sadržaj. Usporen `stat` duži od roka → rollback, status ostaje `verifying` |
| **Čišćenje odbijene finalizacije (odluka 57)** | kopija uspe, zatim sesija bude opozvana ili ciljni folder obrisan: `expired`, nema resursa ni zaostalog objekta bez referenci. Ako drugi resurs koristi isti heš, njegov objekat ostaje. Prekinuti proces posle kopije i posle commit-a odbijanja, kao i obrisati zajednicu pre nastavka: ponovljeni događaj završava čišćenje. Kvar skladišta pri čišćenju ostavlja događaj nezavršen za restart; korisnički ishod se ne vraća na `verifying`. |
| **Moduli ne zavise od implementacije skladišta** | ArchUnit: AWS SDK samo u `file.internal.blob.s3`; ostatak koda vidi samo `BlobStore`; testovi modula prolaze sa `InMemoryBlobStore` |
| **Ugovor skladišta** | ugovorni test (contract test, isti skup testova za svaku implementaciju interfejsa) prolazi nad `InMemoryBlobStore` i nad `S3BlobStore` sa RustFS-om u Testcontainers-u (biblioteka koja u testu podiže kontejner). Pokriva U1–U5 i U9, uključujući istek potpisanog URL-a i odbijanje pogrešne veličine; U6–U8 se proveravaju jednom, pri izboru implementacije |
| **Bajtovi van putanje zahteva** | ArchUnit: `BlobStore.open` se zove samo iz slušaoca verifikacije |
| **Izložena vrata** | posle `docker compose up`, `nmap` iz spoljnog kontejnera: otvoreni samo 443 i 22 |
| **Zaglavlja blob domena** | `curl -I https://blob.<domen>/…` vraća `nosniff` i `Content-Disposition: attachment` |
| **Tajne nisu u repozitorijumu** | `gitleaks` |

```sql
-- pada ako vrati ijedan red: FK koji prelazi granicu šeme
SELECT con.conname, src.nspname AS from_schema, dst.nspname AS to_schema
FROM pg_constraint con
JOIN pg_class      sc  ON sc.oid = con.conrelid
JOIN pg_namespace  src ON src.oid = sc.relnamespace
JOIN pg_class      dc  ON dc.oid = con.confrelid
JOIN pg_namespace  dst ON dst.oid = dc.relnamespace
WHERE con.contype = 'f' AND src.nspname <> dst.nspname;
```

Izuzeci se beleže u `arch/allowlist.txt` sa razlogom i datumom isteka, da prečice ne postanu trajne.

Spring Modulith dodatno generiše dokumentaciju modula (`Documenter`) iz istog koda; dijagram modula se time ne održava ručno.

### 10.2. Testovi performansi

**Faza: posle prvog pilota/MVP-a (odluka od 26. novembra 2026).** Svi testovi opterećenja iz ovog poglavlja, uključujući performance smoke, load, soak, spike i stress, uvode se tek posle MVP-a i nisu uslov za njegovu implementaciju ili puštanje u pilot. Profili i pragovi ispod ostaju polazni predlog za tu fazu; potvrđuju se prema stvarnoj upotrebi i raspoloživom serveru. Funkcionalne, bezbednosne i provere integriteta podataka ostaju deo razvoja MVP-a (§10.5).

**Okruženje**

| Element | Izbor | Zašto |
|---|---|---|
| Orkestracija | Docker Compose profil `perf`: aplikacija, proxy, PostgreSQL, skladište fajlova (produkciona implementacija) | isti raspored kao produkcija |
| Resursi | fiksni limiti kontejnera, isti kao na produkcionom serveru | rezultati se porede samo uz isti limit |
| Generator opterećenja | zasebna mašina ili bar zasebni CPU-ovi | generator ne sme da deli CPU sa sistemom |
| Podaci | deterministička `seed` skripta: 2.000 korisnika, 50 zajednica, 500 kanala, 2M poruka, 50.000 fajlova | prazna baza lažno daje dobre rezultate |

**Alat: k6** (open-source alat za opterećenje). Pokriva REST i WebSocket u jednoj skripti; pragovi (`thresholds`) direktno daju prolaz/pad, pa izlazni kod ≠ 0 obara CI.

```js
export const options = {
  scenarios: {
    rest_read:  { executor: 'constant-arrival-rate', rate: 300, timeUnit: '1s',
                  duration: '10m', preAllocatedVUs: 200, exec: 'restRead' },
    rest_write: { executor: 'constant-arrival-rate', rate: 40,  timeUnit: '1s',
                  duration: '10m', preAllocatedVUs: 100, exec: 'restWrite' },
    websocket:  { executor: 'ramping-vus',
                  stages: [{ duration: '3m', target: 2000 }, { duration: '7m', target: 2000 }],
                  exec: 'wsClient' },
    upload:     { executor: 'constant-vus', vus: 20, duration: '10m', exec: 'upload' },
  },
  thresholds: {
    'http_req_duration{kind:read}':  ['p(95)<200'],
    'http_req_duration{kind:write}': ['p(95)<500'],
    'ws_delivery_ms':                ['p(95)<100'],
    'upload_confirm_ms':             ['p(95)<5000'],
    'http_req_failed':               ['rate<0.01'],
  },
};
```

**SLO** (Service Level Objective, ciljna vrednost kvaliteta) su pragovi iz skripte: čitanje p95 < 200 ms, pisanje p95 < 500 ms, WS isporuka p95 < 100 ms, potvrda otpremanja p95 < 5 s, greške < 1%. p95 znači da je 95% zahteva brže od praga.

Ključne odluke:

- **Otvoren model opterećenja** (`constant-arrival-rate`): zahtevi stižu zadatom brzinom bez obzira na odgovore. U zatvorenom modelu spor server dobija manje zahteva i izgleda bolje nego što jeste.
- **Miks saobraćaja:** ~80% čitanje, ~15% slanje poruka, ~5% fajlovi; konstante na vrhu skripte.
- **Merenje WS isporuke:** pošiljalac stavlja vreme u poruku; drugi virtuelni korisnik na istoj mašini beleži razliku kad stigne događaj. Meri ceo put: commit → registar događaja → dostava → klijent.
- **Otpremanje:** ceo tok iz §7.4; `upload_confirm_ms` je od `complete` do `resource.created`.
- **Realističan WS klijent:** 3–5 pretplata, ponovna auth pre isteka, ~5% klijenata se prekida i nadoknađuje po `seq`.

**Tipovi testova**

| Test | Profil | Prolazi ako | Kada |
|---|---|---|---|
| Smoke | 1 min, 10% opterećenja | nema grešaka, pragovi ispunjeni | posle MVP-a: svako spajanje u glavnu granu |
| Load | 10 min, 100% ciljnog opterećenja | svi pragovi | posle MVP-a: pre izdanja |
| Soak | 4–8 h, 60% | memorija raste < 5% posle zagrevanja; broj konekcija ka bazi ravan; p95 se ne pomera > 10% | posle MVP-a: pre izdanja |
| Spike | skok sa 10% na 100% za 10 s | 5xx < 1%; p95 se vraća u SLO za 2 min | posle MVP-a: pre izdanja |
| Stress | +10% svaka 2 min dok SLO ne padne | rezultat je **broj**: kapacitet instance | posle MVP-a: pre proširenja korisnika i posle većih promena |

Stress test daje stvaran kapacitet jedne instance i time okidač za više instanci (§13).

Posle MVP-a, nakon usvajanja pragova: k6 `--summary-export` upisuje `perf-results/<datum>-<commit>.json`; skripta poredi sa prethodnim izdanjem. Za izdanja u toj fazi neuspešan obavezni prag blokira objavu. Produkcijske metrike nisu potrebne za ovo merenje: k6 meri sam.

### 10.3. Testovi otkaza

Alat: Toxiproxy (proxy koji simulira mrežne kvarove) između aplikacije i zavisnosti, plus `docker restart`/`docker pause`. Za MVP se osnovne provere oporavka iz §10.5 izvršavaju sa malim funkcionalnim skupom podataka, bez zahteva za opterećenjem i performansnim pragovima. Posle MVP-a scenariji se proširuju pozadinskim opterećenjem (30% load profila).

| Scenario | Akcija | Provera |
|---|---|---|
| Restart aplikacije | `docker restart app` usred opterećenja | klijenti se povezuju za < 10 s; nijedna poruka izgubljena (svaki `seq` primljen ili nadoknađen); `event_publication` se isprazni posle starta |
| Pad usred slušaoca | prekid procesa dok verifikacija radi | posle restarta otpremanje završeno tačno jednom; nema duplog resursa |
| Skladište nedostupno | Toxiproxy `down` | novo otpremanje 503 `storage_unavailable`; REST i WS rade; posle povratka verifikacija nastavlja (posle restarta, §11) |
| Spora baza | Toxiproxy `latency` 200 ms | pool konekcija se ne iscrpljuje beskonačno: zahtevi dobijaju 503 posle isteka, ne vise |
| Pun disk skladišta | kvota na volumenu | 507 pri početku otpremanja |
| Spor WS klijent | klijent ne čita | zatvaranje 4007; ostalim klijentima kašnjenje ne raste |

### 10.4. Komponentni benchmarkovi

**Faza: posle MVP-a.** Benchmarkovi, osnovne vrednosti i CI pragovi iz ovog poglavlja nisu uslov za prvi pilot.

| Cilj | Kako |
|---|---|
| Plan upita za istoriju, folder, nepročitano | `EXPLAIN (ANALYZE, BUFFERS)` nad seed bazom u CI-u; pad ako plan ima `Seq Scan` nad velikom tabelom ili je trajanje > 2× osnovno |
| `resolve()` | JMH (Java Microbenchmark Harness, alat za mikro-merenja na JVM-u): ≤ 2 upita |
| Dostava | 1 događaj → 10.000 lažnih konekcija; vreme upisa u bafere i alokacije |
| Pražnjenje outbox-a | 100.000 redova u `event_publication`; događaja u sekundi |
| Verifikacija blob-a | SHA-256 nad 100 MB: MB/s po jezgru; određuje broj paralelnih verifikacija |
| Pool konekcija | opterećenje jednog endpointa dok pool ne dostigne 100%; tačka loma |

Osnovne vrednosti su u repozitorijumu (`bench/baseline.json`); CI upozorava pri regresiji > 15%.

### 10.5. Redosled uvođenja

1. **Od prvog dana:** `ApplicationModules.verify()`, test FK između šema, testovi idempotentnosti slušalaca, test `seq`, `gitleaks`.
2. **Pre pilota/MVP-a:** ostale fitness funkcije, funkcionalne i bezbednosne provere korisničkih tokova i osnovni testovi oporavka pri restartu i nedostupnom skladištu fajlova, bez testova opterećenja i performansnih pragova.
3. **Posle pilota/MVP-a:** potvrditi profile i pragove, pa uvesti k6 smoke, load, soak, spike i stress, komponentne benchmarkove i testove otkaza pod opterećenjem.

Ulaganje u proveru ostaje srazmerno veličini sistema: prvi korak su dani rada, ne nedelje.

---

## 11. Poznata ograničenja MVP-a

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
| **Zakasneli `delete` u skladištu može da ukloni ponovo upotrebljen objekat** (odluka 49) | ako poziv `delete` pri čišćenju istekne, a skladište ga izvrši posle finalizacije istog sadržaja, resurs može ostati bez objekta; ponovno otpremanje može vratiti sadržaj, ali automatski oporavak nije garantovan (§7.4). Poznato ograničenje MVP-a | posle MVP-a: ključ objekta jedinstven po kopiji |
| **Finalizacija pod bravom zove skladište** (`stat`, odluka 55) | brave sesije, člana i bloba drže se najduže koliko traje kratka provera (predlog 2 s); spor `stat` daje privremeni kvar i ponavljanje pri restartu, ne blokira opoziv duže od roka | ključ objekta jedinstven po kopiji, pa provera pod bravom nije potrebna |

---

## 12. Dnevnik odluka

| # | Odluka | Razlog | Odbačena alternativa |
|---|---|---|---|
| 1 | Modularni monolit | granice servisa po ceni monolita; tim i budžet | mikroservisi, običan monolit |
| 2 | Jedna instanca | dovoljno za pilot; bez Redis-a i deljenog stanja | više instanci od početka |
| 3 | Kotlin + Spring Boot 4.1 + Spring Modulith 2.1.x | provera granica i registar događaja iz kutije; 2.1 je poslednja stabilna linija | 2.2 (u RC fazi u trenutku odluke) |
| 4 | Jedna PostgreSQL baza, šema po modulu | outbox traži istu transakciju; šema omogućava izdvajanje | baza po modulu; MongoDB za poruke |
| 5 | FK samo unutar šeme | moduli se ne blokiraju; izdvajanje moguće | FK preko šema |
| 6 | UUIDv7 iz aplikacije | id pre upisa; bez sudara | `bigint` iz baze |
| 7 | Transakcioni outbox preko Spring Modulith registra | događaj nastaje ako i samo ako je promena commit-ovana; ne gubi se pri padu | direktno obaveštavanje posle commit-a; sopstveni outbox |
| 8 | `completion-mode: delete`, tabelu pravi Flyway u šemi `platform` | tabela ne raste, nema posla čišćenja; šema pod kontrolom migracija | `update` + posao čišćenja |
| 9 | Ponovna isporuka samo pri restartu | nema pozadinskih poslova u MVP-u | periodično ponovno slanje |
| 10 | Bez pozadinskih poslova | čišćenje rešavaju istek pri pristupu, istek po prefiksu u skladištu (U6) i `completion-mode` | worker sa tabelom poslova |
| 11 | Skladište fajlova iza interfejsa `BlobStore` sa ugovorom U1–U9; prvobitni izbor Garage-a zamenjen je RustFS-om (odluka 56) | aplikacija ne zavisi od dobavljača; promena referentnog skladišta ne menja ugovor ni tokove aplikacije | S3 API direktno u File modulu; lokalni disk |
| 12 | Direktan prenos preko potpisanih URL-ova, staging pa verifikacija | aplikacija ne prenosi bajtove; klijent ne može da prepiše tuđ sadržaj | prenos kroz aplikaciju; direktan upis u ključ po hešu |
| 13 | Deduplikacija po SHA-256, klijent uvek otprema | ušteda prostora bez curenja pristupa | preskakanje otpremanja za poznat heš |
| 14 | Trajno brisanje; blob se briše odmah ako nema referenci | jednostavnost; FK sprečava trku (u bazi; za objekat u skladištu dopunjeno odlukom 49) | korpa; brisanje sa odlaganjem |
| 15 | Poruka se briše kao oznaka, `body` se prazni | `seq` bez rupa; tekst se ne čuva | brisanje reda |
| 16 | `seq` po kanalu iz `channel_state` | nadoknada i nepročitano poređenjem brojeva | globalna sekvenca; vreme |
| 17 | `channel_state` nastaje na `channel.created`, upsert pri slanju | `read_state` FK ne puca na praznom kanalu | samo pri prvoj poruci |
| 18 | Nepročitano kao oznaka, bez broja | obrisane poruke kvare broj | tačan broj |
| 19 | Server pravi `message.id`; duplikate hvata `client_id` | jedan mehanizam idempotentnosti | id od klijenta |
| 20 | Sinhroni poziv Message → File za priloge | prilog se proverava pre upisa poruke | samo događaji između File i Message |
| 21 | Prilog = bilo koji materijal zajednice uz `files.read` | isti materijal u folderu i porukama | samo sopstveni otpremljeni fajl |
| 22 | Moduli sami dopunjuju imena (`get_profiles`); izuzeci su 22b i 22c, gde spaja API sloj | bez posebnog sloja spajanja | spajanje u API sloju |
| 22a | Auth → Users dozvoljen zbog registracije | nalog i profil u istoj transakciji; Users je list grafa, pa nema ciklusa | događaj `account.registered` (profil bi nastao posle commit-a); registracija u API sloju |
| 22b | Zajedničko članstvo za `GET /users/{id}` proverava Guild, poziva API sloj | Users ostaje bez dozvola i bez izlaznih zavisnosti; Users → Guild bi bio ciklus | provera u Users modulu |
| 22c | Članove i prisustvo spaja API sloj (`list_members` + `filter_online`) | Guild ne zna za Real-time; Guild → Real-time bi bio ciklus | `online` iz Guild modula; prisustvo u bazi |
| 23 | Tri fiksne uloge, jedinstvena tabela dozvola | dovoljno za MVP; tabela uloga spremna za proširenje | kolona `member.role`; prilagođene uloge |
| 24 | Nema dozvola po kanalu i folderu | jednostavnost | privatni kanali |
| 25 | Uklanjanje člana kao zasebna ruta; `member.left {reason}` | administrator mora moći da ukloni člana | samo napuštanje |
| 26 | Pri kreiranju zajednice nastaje kanal „opšte" | zajednica je odmah upotrebljiva | prazna zajednica |
| 27 | JWT 15 min + PK upit za opoziv na svakom zahtevu | trenutan opoziv uz jeftin upit | opoziv tek pri isteku; keš opoziva |
| 28 | Refresh token u HttpOnly kolačiću | XSS ne može da ga ukrade | token u telu odgovora i `localStorage` |
| 29 | Argon2id | savremen standard za lozinke | bcrypt |
| 30 | Prisustvo u MVP-u, u memoriji, van outbox-a | tražena funkcija; prolazno stanje | bez prisustva; prisustvo u bazi |
| 31 | Bez pretrage | nije u obimu; kolona i indeksi se dodaju kasnije | full-text u MVP-u |
| 32 | Samo web klijent | radi svuda, bez instalacije | desktop i mobilni |
| 33 | Bez glasa i videa | nije u obimu | LiveKit u MVP-u |
| 34 | Nadzor: logovi i provera zdravlja | dovoljno za pilot | Prometheus, Grafana, alarmi |
| 35 | Format grešaka `{status, code, title, detail}` | standard (RFC 9457) + mašinski kod za frontend | samo `{error}`; samo tekst |
| 36 | 503 za nedostupnu bazu i skladište fajlova, 422 za validaciju sadržaja | razlikuje privremeno od trajnog | 500/502 za sve |
| 37 | Ograničenje brzine na prijavi i slanju poruka | zaštita od pogađanja lozinke i preplavljivanja kanala | samo prijava |
| 38 | Slanje kroz REST, WebSocket samo dostavlja | jedan put pisanja i jedan skup provera | slanje preko WebSocket-a |
| 39 | Poseban blob domen + CORS na skladištu fajlova | zaštita od XSS-a kroz otpremljene fajlove; direktno otpremanje | isti domen kao aplikacija |
| 40 | Autorstvo ne zamenjuje aktivno članstvo: bivši član ne može da izmeni ili obriše svoju poruku, obriše svoj materijal, obnovi URL za otpremanje niti pozove `complete` (§7.2–7.4, §8.2). Pri upisu se pravo potvrđuje u istoj transakciji. | ranije autorstvo ostaje zabeleženo, ali ne čuva pravo izmene posle uklanjanja | dozvola samo na osnovu identiteta autora ili otpremaoca |
| 41 | `202` prihvata zahtev za proveru, ne objavljuje materijal. Pre finalizacije File ponovo proverava sesiju iz zahteva `complete` i dozvolu `files.write` u ciljnoj zajednici (§7.4). | ako je u međuvremenu opozvana sesija ili ukinuto pravo, resurs ne nastaje ni kada su bajtovi već otpremljeni | oslanjanje samo na proveru pri pozivu `complete` |
| 42 | Opoziv važi od commit-a: uklanjanje člana uskraćuje pristup zajednici na svim uređajima (`403 forbidden`); opoziv sesije uskraćuje pristup samo toj sesiji (`401 token_revoked`). WS proverava pravo i neposredno pre slanja zaštićenog okvira (§7.1–7.5). | pad slušaoca odlaže čišćenje, ne opoziv; otkucaj na 30 s služi proveri neaktivnih veza, nije dodatni rok za dostavu | čekanje na događaj, restart ili istek JWT-a |
| 43 | Već izdati potpisani URL ne opoziva se pojedinačno: GET važi najduže 300 s od izdavanja, a PUT najduže 15 min od izdavanja i samo za `staging/` (§7.4, §11). | zadržava se direktan prenos iz odluke 12; istek sprečava nov zahtev, ali ne prekida nužno prenos u toku | ponovna provera članstva i sesije na putanji svakog prenosa |
| 44 | Pri zaštićenom upisu redosled je sesija → članstvo → poslovni upis, u jednoj transakciji (§7.2–7.4). | upis i konkurentni opoziv imaju određen redosled, a obična čitanja ne zahtevaju brave | provera samo pre transakcije ili u zasebnoj transakciji |
| 45 | Redosled različitih događaja se ne pretpostavlja. Svaki upis u Message koji se odnosi na kanal i slušalac `channel.created` zaključavaju red `guild.channel` sa `FOR KEY SHARE` (`Guild.lock_channel_for_write`) u istoj transakciji; redosled brava je onaj iz §7.2 (§5.9, §7.2, §7.3). | brisanje kanala čeka upise u toku, a posle njegovog commit-a nijedan upis ni zakasneli slušalac ne može da vrati podatke kanala; bez nove tabele; dopunjuje odluku 17 | tabela obrisanih kanala u Message-u; provera postojanja bez brave; jedan izvršilac slušalaca |
| 46 | `message.revision` raste pri svakoj izmeni i brisanju; događaji i REST ga nose; klijent primenjuje samo veću reviziju, a brisanje je konačno; izmena obrisane poruke vraća `409 message_deleted` (§5.9, §7.3). | zakasneli `message.edited` ne vraća stariji tekst niti tekst obrisane poruke; jeftino (jedna kolona) | poređenje `edited_at`; brojač izmena po kanalu (posle MVP-a); optimističko zaključavanje |
| 47 | Otpremanje dobija međustanje `verifying`: `pending → verifying → completed / expired`. `expired` i dalje pokriva istek i neuspelu verifikaciju (§6.7); razlog je u novoj koloni `failure_reason`. Samo prvi `complete` (uslovni `UPDATE`) objavljuje `upload.completed`; ostali vraćaju trenutno stanje (§6.7, §7.4). | jedna verifikacija po otpremanju; korisnik dobija tačan razlog neuspeha kroz `GET /files/uploads/{id}`; nastavak posle prekida iz stanja u bazi; postojeće značenje `expired` i greška `410 upload_expired` ostaju | događaj za svaki `complete` uz idempotentan slušalac; poseban status `failed` (menja usvojeno značenje `expired`); brava u memoriji |
| 48 | Veličina i heš se proveravaju nad snimkom `verify/<upload_id>` (`copy` iz `staging/`), za koji se ne izdaje potpisan URL; u `files/` se kopira samo snimak (§3.4, §7.4). | već izdat PUT URL ne može da promeni sadržaj između provere i kopije, pa deduplikacija ne širi neproveren sadržaj; koristi samo standardne S3 operacije, bez novog zahteva prema implementaciji skladišta | uslovna kopija po ETag-u (kod običnog upisa ETag je MD5, čiju koliziju napadač može sam da napravi); S3 verzionisanje objekata (nije deo ugovora U1–U9 i ne podržava ga svaka S3-kompatibilna implementacija); prenos kroz aplikaciju; opoziv potpisanog URL-a (odluka 43) |
| 49 | Objekat `files/<h>` briše slušalac `resource.deleted` pod bravom reda `blob`, samo ako blob nema referenci; red se briše tek posle objekta. Finalizacija zaključava isti red (`ON CONFLICT DO UPDATE`) i pod bravom proverava objekat (§7.4). | naknadno brisanje ne uklanja ponovo upotrebljen sadržaj, osim u retkom slučaju zakasnelog `delete` koji je skladište primilo pre isteka poziva (§11); red bez referenci je zapis za oporavak kroz postojeći outbox; dopunjuje odluku 14 | brisanje objekta posle commit-a bez brave (dosadašnji tok) |
| 50 | Ponovljen `join` aktivnog člana: `200`, uloga se čuva, bez događaja. Član u `left` ulazi ponovo preko važećeg poziva kao Član (`201`). Bez sistema zabrana (§7.2). | ponovljen zahtev ne menja ulogu; povratak ne vraća ranija prava; povratak sprečava opoziv poziva | resetovanje uloge pri svakom `join`; zabrana ponovnog ulaska |
| 51 | `upload.target_folder_id` je veza po id-ju bez FK. File traži ciljni folder u zajednici otpremanja na početku otpremanja i ponovo pri finalizaciji, pod bravom `FOR KEY SHARE`; trajnu vezu foldera i resursa čuva složen FK u `folder_item` (§6.7, §6.13, §7.4). | redovi `upload` se ne brišu, pa bi FK zauvek sprečio brisanje foldera koji je bio cilj otpremanja, a ishod `target_folder_missing` (odluka 47) ne bi bio moguć; trka brisanja foldera i finalizacije uvek ima određen ishod (409 `folder_not_empty` ili `target_folder_missing`) | FK sa `ON DELETE SET NULL` (resurs tiho završi van foldera); FK uz zabranu brisanja foldera dok otpremanje traje (`target_folder_missing` ne bi bio moguć); `ON DELETE CASCADE` (briše stanje otpremanja koje korisnik čita) |
| 52 | Pre prikaza članova i prisustva API sloj proverava `read` preko `Guild.resolve`; na `deny` vraća `403 forbidden` pre oba čitanja (dopuna odluke 22c; §4.3, §7.5, §8.1–8.2). | lista članova i njihovo prisustvo dostupni su samo ovlašćenom korisniku | oslanjanje na `list_members(guild_id)`, koji nema identitet pozivaoca |
| 53 | Pri izmeni sopstvenog članstva odmah uzeti `FOR UPDATE`; uklanjanje člana i brisanje zajednice prvo zaključavaju isti red zajednice posle sesije (§7.2). | izbegava međusobno čekanje pri dvostrukom napuštanju i pri uklanjanju tokom brisanja zajednice | nadogradnja brave člana ili zaključavanje zajednice posle člana |
| 54 | Pri brisanju resursa File proverava sesiju i dozvolu u zajednici resursa, zatim zaključava sam resurs i proverava autorstvo ako pozivalac nema `files.manage` (§6.13, §7.4). | istovremeno važe pravila o opozivu i zaštita od konkurentnog dodavanja u folder | provera prava izvan transakcije brisanja |
| 55 | Pri finalizaciji se kopija `verify/<id>` → `files/<sha256>` radi pre transakcije, bez brava; pod bravom reda `blob` ostaje samo `stat` sa kratkim rokom, a ako objekta nema, rollback i nova kopija (§7.4). Dopuna odluka 48 i 49. | spora kopija u skladištu ne drži brave sesije i člana, pa ne odlaže odjavu, opoziv ni uklanjanje člana; provera pod bravom i dalje štiti od istovremenog čišćenja bloba | samo kratak rok na kopiju u transakciji (brave se drže koliko traje kopija); kopija posle commit-a (resurs bez sadržaja) |
| 56 | Referentna implementacija je `S3BlobStore` nad RustFS-om; zamenjuje izbor Garage-a iz odluke 11. Ugovor U1–U9 i tokovi iz §7.4 ostaju obavezni. | probni projekat [s3-prokol-primer](https://github.com/DSRM-Sekcija-RAF/s3-prokol-primer) daje osnovu za direktan prenos; pokrivenost celog ugovora proverava se tokom implementacije | Garage i druga S3-kompatibilna skladišta, uz iste ugovorne provere |
| 57 | Posle odbijene finalizacije slušalac `upload.completed` čisti kopiju `files/<sha256>` samo ako nema referenci, pod bravom reda `blob`. Događaj nosi `expected_sha256` i `expected_size`; nezavršen zapis događaja omogućava ponavljanje i kada red `upload` više ne postoji (§7.4). | kopija pre transakcije ne ostaje trajno bez zapisa za čišćenje; drugi resurs sa istim sadržajem se čuva | bezuslovno brisanje ključa; čišćenje samo `staging/` i `verify/` |
| 58 | Usvojeno 3. decembra 2026. Za blokiran nalog `POST /auth/login` vraća `403 account_disabled` tek posle provere ispravnih kredencijala. Obnova prethodno opozvane sesije preko `POST /auth/refresh` vraća `401 token_revoked` i kada je sesija opozvana blokadom naloga (§7.1, §9.3, §9.6). | Provera lozinke pre provere statusa sprečava otkrivanje blokade pri pogrešnim kredencijalima. Blokada opoziva sve sesije naloga, pa za obnovu važi pravilo opoziva iz odluke 42. | Zamenjeno je ranije pravilo iz §9.3 po kojem je i obnova sesije blokiranog naloga vraćala `403 account_disabled`. |
| 61 | Usvojeno 10. decembra 2026 (T06, #22). Registracija i prijava su odvojene. §7.1 definiše validaciju (uključujući NFC lozinke), brojanje neuspeha i format i rok kolačića. REST razlikuje neispravan pristupni token od isteklog (§8.1–8.2, §9.2–9.6). | T06, T07 i klijent dele ponašanje koje mogu nezavisno da testiraju. NFC omogućava prijavu kada dva uređaja različito kodiraju isto slovo. | Automatska prijava pri registraciji, poređenje lozinki po izvornom Unicode zapisu i obnova sesije pri svakom odgovoru 401. |
| 62 | Usvojeno 15. decembra 2026 (T04, #18). Trajni događaji (§5.2–§5.6, §10.1): pri startu, pre ponovnog slanja, Flyway skripta `afterMigrate__platform_resubmitted.sql` vraća redove zaostale u `RESUBMITTED` u `FAILED`. Korisnik baze u testu modula ima, uz svoju šemu, i prava na tabelu `platform.event_publication`. Ispravljeni su ime anotacije u §5.5, opis objave van transakcije u §5.6 i broj pokušaja u §5.2. | Spring Modulith 2.1.1 pri startu preskače redove koji su već `RESUBMITTED`, pa bi zastoj tokom ponovnog slanja ostavio događaje neisporučenim, suprotno §5.3. Registar čita tabelu pri startu i upisuje red istom vezom kao modul (§5.2), pa korisnik samo za šemu modula ne može da pokrene aplikaciju. Ponašanje je provereno testovima `TrajnostDogadjajaTest` (S8–S10). | Nadzor zastarelih redova iz biblioteke (zakazani posao, suprotno odluci 10); posebna veza ka bazi za registar (događaj više ne bi bio u transakciji sa podatkom, §5.3); isključeno ponovno slanje u testovima pristupa (prva objava i dalje pada). Zamenjen je raniji tekst §10.1 po kojem korisnik u testu modula ima prava samo na šemu modula. |
| 63 | Usvojeno 17. decembra 2026 (T08, #25). Pri kreiranju zajednice API vraća i ID kanala „opšte”. Lista aktivnih članstava ima isključivi kursor i `next_before` (§8.2). Naziv posle uklanjanja spoljnih razmaka i NFC normalizacije ima 1–80 kodnih tačaka. Kontrolni znakovi, prelomi reda i `Bidi_Control` odbijaju se pre obrade (§6.5). | Klijent odmah otvara početni kanal i zna kada je stigao do kraja liste. Granica dužine ograničava veličinu odgovora. Naziv ne može da ubaci prelom reda ili oznaku za promenu smera teksta u prikaz liste. | Samo ID zajednice uz naknadni zahtev za kanale, niz bez kursora i neograničen naziv. |

---

## 13. Posle MVP-a

Kompatibilnost je cilj, ali su izmene postojećeg modela i arhitekture dozvoljene uz dokumentovano obrazloženje i usvajanje odluke. Pre nastavka implementacije zasnovane na promeni, sva dokumentacija na koju promena utiče mora biti usaglašena, bez protivrečnih ugovora. Postupak i uslov za nastavak rada definisani su u [dnevniku odluka](odluke.md#promena-arhitekturne-odluke).

| Funkcija ili potreba | Okidač | Šta se dodaje |
|---|---|---|
| Više instanci aplikacije | stress test pokazuje da jedna instanca ne pokriva korisnike, ili je potrebna dostupnost tokom izdanja | magistrala između instanci (Redis ili NATS; izbor merenjem), deljeno stanje za prisustvo i ograničenja, isključen `republish-on-restart` u korist koordinisanog ponovnog slanja i uklonjen `afterMigrate__platform_resubmitted.sql` koji pri startu vraća `RESUBMITTED` u `FAILED` (§5.5, odluka 62), `platform.job` i `scheduler_lock` |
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
