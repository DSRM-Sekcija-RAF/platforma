# Dogovori i odluke

## Polazni dogovor od 28. oktobra 2026.

| Tema | Dogovor | Razlog |
| --- | --- | --- |
| Proizvod | Jedna veb-aplikacija sa dva modula | Zajednički rad sa sadržajem i komunikacijom |
| Timovi | Komunikacija i Materijali | Jasnije odgovornosti u grupi od osam do deset članova |
| Repozitorijum | Jedan, sa odvojenim folderima | Povezane izmene i zajedničko pokretanje |
| Frontend i backend | Jedan frontend i jedan backend sa modulima | Jedna povezana početna aplikacija |
| Prva iteracija | Lokalni prikaz probnih podataka preko API-ja | Uspostavljanje osnove i razumevanje toka podataka |
| Prvi korisnici | Članovi sekcije | Stvaran i dostupan prvi slučaj upotrebe |
| Hosting prve iteracije | Lokalno | Fokus na razvojnom okruženju i saradnji |

## Dnevnik odluka prema arhitekturi

Osnovne odluke donesene 23.11.2026.
22.a/b/c i 40-44 donesene 01.12.2026.
45–48 dodate 01.12.2026 kao dopune postojećih odluka (12, 17, 44 i §6.2); nijedna usvojena odluka nije zamenjena. Čekaju potvrdu mentora; učesnike i proveru usaglašenosti upisati pri potvrdi.
49–50 dodate 01.12.2026 kao dopune (odluka 14 i §7.2); čekaju potvrdu mentora. Posle pregleda PR-a #11 razlog odluke 49 ograničen je na slučaj bez zakasnelog `delete` (§11).
51 dodata 01.12.2026 kao dopuna (§6.2, §6.7 i odluka 47); čeka potvrdu mentora.
52–55 dodate 02.12.2026 posle pregleda PR-a #11 kao dopune (odluke 22c, 44, 48, 49 i §7.2); čekaju potvrdu mentora.
<span style="color:red">56 dodata 03.12.2026 kao dopuna odluke 11 (menja referentnu implementaciju skladišta u RustFS — posle probnog projekta); čeka potvrdu mentora.</span>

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
| 11 | Skladište fajlova iza interfejsa `BlobStore` sa ugovorom U1–U9; Garage (S3) kao referentna implementacija | aplikacija ne zavisi od dobavljača ni protokola; zamena skladišta je nova implementacija, ne izmena tokova. Garage: otvoren kod, jedan čvor, ispunjava ugovor | S3 API direktno u File modulu; lokalni disk; RustFS i SeaweedFS kao referentna implementacija (nisu potrebni) |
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
| 45 | Redosled različitih događaja se ne pretpostavlja. Svaki upis u Message koji se odnosi na kanal i slušalac `channel.created` zaključavaju red `guild.channel` sa `FOR KEY SHARE` (`Guild.lock_channel_for_write`) u istoj transakciji; redosled brava je onaj iz §7.2 (§5.9, §7.2, §7.3). **Dopuna, čeka potvrdu mentora (1. 12. 2026).** | brisanje kanala čeka upise u toku, a posle njegovog commit-a nijedan upis ni zakasneli slušalac ne može da vrati podatke kanala; bez nove tabele; dopunjuje odluku 17 | tabela obrisanih kanala u Message-u; provera postojanja bez brave; jedan izvršilac slušalaca |
| 46 | `message.revision` raste pri svakoj izmeni i brisanju; događaji i REST ga nose; klijent primenjuje samo veću reviziju, a brisanje je konačno; izmena obrisane poruke vraća `409 message_deleted` (§5.9, §7.3). **Dopuna, čeka potvrdu mentora (1. 12. 2026).** | zakasneli `message.edited` ne vraća stariji tekst niti tekst obrisane poruke; jeftino (jedna kolona) | poređenje `edited_at`; brojač izmena po kanalu (posle MVP-a); optimističko zaključavanje |
| 47 | Otpremanje dobija međustanje `verifying`: `pending → verifying → completed / expired`. `expired` i dalje pokriva istek i neuspelu verifikaciju (§6.7); razlog je u novoj koloni `failure_reason`. Samo prvi `complete` (uslovni `UPDATE`) objavljuje `upload.completed`; ostali vraćaju trenutno stanje (§6.7, §7.4). **Dopuna, čeka potvrdu mentora (1. 12. 2026).** | jedna verifikacija po otpremanju; korisnik dobija tačan razlog neuspeha kroz `GET /files/uploads/{id}`; nastavak posle prekida iz stanja u bazi; postojeće značenje `expired` i greška `410 upload_expired` ostaju | događaj za svaki `complete` uz idempotentan slušalac; poseban status `failed` (menja usvojeno značenje `expired`); brava u memoriji |
| 48 | Veličina i heš se proveravaju nad snimkom `verify/<upload_id>` (`copy` iz `staging/`), za koji se ne izdaje potpisan URL; u `files/` se kopira samo snimak (§3.4, §7.4). **Dopuna, čeka potvrdu mentora (1. 12. 2026).** | već izdat PUT URL ne može da promeni sadržaj između provere i kopije, pa deduplikacija ne širi neproveren sadržaj; koristi samo standardne S3 operacije, bez novog zahteva prema implementaciji skladišta | uslovna kopija po ETag-u (kod običnog upisa ETag je MD5, čiju koliziju napadač može sam da napravi); S3 verzionisanje objekata (nije deo ugovora U1–U9 i ne podržava ga svaka S3-kompatibilna implementacija); prenos kroz aplikaciju; opoziv potpisanog URL-a (odluka 43) |
| 49 | Objekat `files/<h>` briše slušalac `resource.deleted` pod bravom reda `blob`, samo ako blob nema referenci; red se briše tek posle objekta. Finalizacija zaključava isti red (`ON CONFLICT DO UPDATE`) i pod bravom proverava objekat (§7.4). **Dopuna, čeka potvrdu mentora (1. 12. 2026).** | naknadno brisanje ne uklanja ponovo upotrebljen sadržaj, osim u retkom slučaju zakasnelog `delete` koji je skladište primilo pre isteka poziva (§11); red bez referenci je zapis za oporavak kroz postojeći outbox; dopunjuje odluku 14 | brisanje objekta posle commit-a bez brave (dosadašnji tok) |
| 50 | Ponovljen `join` aktivnog člana: `200`, uloga se čuva, bez događaja. Član u `left` ulazi ponovo preko važećeg poziva kao Član (`201`). Bez sistema zabrana (§7.2). **Dopuna, čeka potvrdu mentora (1. 12. 2026).** | ponovljen zahtev ne menja ulogu; povratak ne vraća ranija prava; povratak sprečava opoziv poziva | resetovanje uloge pri svakom `join`; zabrana ponovnog ulaska |
| 51 | `upload.target_folder_id` je veza po id-ju bez FK. File traži ciljni folder u zajednici otpremanja na početku otpremanja i ponovo pri finalizaciji, pod bravom `FOR KEY SHARE`; trajnu vezu foldera i resursa čuva složen FK u `folder_item` (§6.7, §6.13, §7.4). **Dopuna, čeka potvrdu mentora (1. 12. 2026).** | redovi `upload` se ne brišu, pa bi FK zauvek sprečio brisanje foldera koji je bio cilj otpremanja, a ishod `target_folder_missing` (odluka 47) ne bi bio moguć; trka brisanja foldera i finalizacije uvek ima određen ishod (409 `folder_not_empty` ili `target_folder_missing`) | FK sa `ON DELETE SET NULL` (resurs tiho završi van foldera); FK uz zabranu brisanja foldera dok otpremanje traje (`target_folder_missing` ne bi bio moguć); `ON DELETE CASCADE` (briše stanje otpremanja koje korisnik čita) |
| 52 | Pre prikaza članova i prisustva API sloj proverava `read` preko `Guild.resolve`; na `deny` vraća `403 forbidden` pre oba čitanja (dopuna odluke 22c; §4.3, §7.5, §8.1–8.2). **Dopuna, čeka potvrdu mentora (2. 12. 2026).** | lista članova i njihovo prisustvo dostupni su samo ovlašćenom korisniku | oslanjanje na `list_members(guild_id)`, koji nema identitet pozivaoca |
| 53 | Pri izmeni sopstvenog članstva odmah uzeti `FOR UPDATE`; uklanjanje člana i brisanje zajednice prvo zaključavaju isti red zajednice posle sesije (§7.2). **Dopuna, čeka potvrdu mentora (2. 12. 2026).** | izbegava međusobno čekanje pri dvostrukom napuštanju i pri uklanjanju tokom brisanja zajednice | nadogradnja brave člana ili zaključavanje zajednice posle člana |
| 54 | Pri brisanju resursa File proverava sesiju i dozvolu u zajednici resursa, zatim zaključava sam resurs i proverava autorstvo ako pozivalac nema `files.manage` (§6.13, §7.4). **Dopuna, čeka potvrdu mentora (2. 12. 2026).** | istovremeno važe pravila o opozivu i zaštita od konkurentnog dodavanja u folder | provera prava izvan transakcije brisanja |
| 55 | Pri finalizaciji se kopija `verify/<id>` → `files/<sha256>` radi pre transakcije, bez brava; pod bravom reda `blob` ostaje samo `stat` sa kratkim rokom, a ako objekta nema, rollback i nova kopija (§7.4). Dopuna odluka 48 i 49. **Dopuna, čeka potvrdu mentora (2. 12. 2026).** | spora kopija u skladištu ne drži brave sesije i člana, pa ne odlaže odjavu, opoziv ni uklanjanje člana; provera pod bravom i dalje štiti od istovremenog čišćenja bloba | samo kratak rok na kopiju u transakciji (brave se drže koliko traje kopija); kopija posle commit-a (resurs bez sadržaja) |
| <span style="color:red">56</span> | <span style="color:red">Referentna implementacija skladišta menja se iz Garage-a u **RustFS** (S3-kompatibilno), nakon dodatnog probnog projekta u kome je S3 protokol testiran end-to-end ([s3-prokol-primer](https://github.com/DSRM-Sekcija-RAF/s3-prokol-primer) — RustFS + Docker + PostgreSQL + Java/Spring Boot). Prvo je pokušano sa MinIO, ali [nismo uspeli da ga preuzmemo i pokrenemo: slike `minio/minio` i `minio/mc` više nisu dostupne na Docker Hub-u (MinIO ih je 2025. uklonio), a zvanični alternativni izvor je vraćao grešku pristupa] pa je u tom projektu kao alternativa uzet RustFS. Presigned URL obrazac (odluka 12) i ugovor U1–U9 ostaju nepromenjeni; menja se samo implementacija ispod `BlobStore` (§3.4). **Dopuna, čeka potvrdu mentora (3. 12. 2026).**</span> | <span style="color:red">isti ugovorni test prolazi bez izmene koda; RustFS: otvoren kod, napisan u Rust-u, jedan čvor, MinIO-kompatibilan S3 dijalekat; end-to-end tok (upload → potvrda → preuzimanje) proveren u probnom projektu</span> | <span style="color:red">MinIO (slike nisu dostupne za preuzimanje u probnom projektu); Garage ostaje upotrebljiv i spreman kao zamena izmene konfiguracije; SeaweedFS i dalje moguća alternativa</span> |

---

## Dopune dogovora od 26. novembra 2026.

Mentor je potvrdio sledeća pravila:

- Testovi opterećenja (uključujući performance smoke, load, soak, spike i stress) i komponentni benchmarkovi dolaze posle prvog pilota/MVP-a. Njihovi profili i pragovi su predlog za kasniju fazu i ne blokiraju MVP. Funkcionalne, bezbednosne, arhitekturne i osnovne provere oporavka ostaju obavezne u obimu iz §10.5 arhitekture.
- Arhitekturne odluke mogu da se promene uz dovoljno obrazloženje, zabeleženo u dokumentaciji. Pravilo o razvoju isključivo dodavanjem zamenjeno je postupkom ispod.

### Promena arhitekturne odluke

1. Predlagač dokumentuje postojeću odluku, problem, predloženu promenu, razmotrene alternative, razloge i posledice po module, podatke, API-je, događaje i testove.
2. Mentor i predstavnici pogođenih timova razmatraju promenu; u dnevniku se beleže odluka, datum i učesnici. Do usvajanja važi postojeća odluka.
3. Usvojena promena mora biti usaglašena u svim pogođenim delovima arhitekture, obima, API ugovora, uputstava, kriterijuma prihvatanja i povezanih tiketa. Sačuvati trag prethodne odluke i jasno označiti da je zamenjena; neusaglašene verzije ne smeju istovremeno važiti.
4. **Blokirajući uslov:** implementacija zasnovana na promeni ne počinje niti se nastavlja dok pregled dokumentacije ne potvrdi da je celina usaglašena. U zapisu promene navesti ko je to proverio i koje dokumente/tikete je pregledao. Ovo važi i za kod koji priprema LLM.

## Kako beležimo novu odluku

Za važnu odluku dopišite datum, pitanje, izabrano rešenje, kratak razlog,
razmotrenu alternativu i posledice. Navedite ko je učestvovao u odluci.
Ako se odluka promeni, sačuvajte trag prethodne odluke i objasnite promenu.
