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

Donesene 23.11.2026.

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
| 14 | Trajno brisanje; blob se briše odmah ako nema referenci | jednostavnost; FK sprečava trku | korpa; brisanje sa odlaganjem |
| 15 | Poruka se briše kao oznaka, `body` se prazni | `seq` bez rupa; tekst se ne čuva | brisanje reda |
| 16 | `seq` po kanalu iz `channel_state` | nadoknada i nepročitano poređenjem brojeva | globalna sekvenca; vreme |
| 17 | `channel_state` nastaje na `channel.created`, upsert pri slanju | `read_state` FK ne puca na praznom kanalu | samo pri prvoj poruci |
| 18 | Nepročitano kao oznaka, bez broja | obrisane poruke kvare broj | tačan broj |
| 19 | Server pravi `message.id`; duplikate hvata `client_id` | jedan mehanizam idempotentnosti | id od klijenta |
| 20 | Sinhroni poziv Message → File za priloge | prilog se proverava pre upisa poruke | samo događaji između File i Message |
| 21 | Prilog = bilo koji materijal zajednice uz `files.read` | isti materijal u folderu i porukama | samo sopstveni otpremljeni fajl |
| 22 | Moduli sami dopunjuju imena (`get_profiles`) | bez posebnog sloja spajanja | spajanje u API sloju |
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
