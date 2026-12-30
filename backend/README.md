# Backend

Platforma je modularni monolit u Kotlinu sa PostgreSQL-om. Polazni stek i ugovori su u [arhitekturi MVP-a](../docs/MVP_arhitektura.md). Šest studenata bira samostalne kartice iz [nedeljnog rasporeda](../docs/roadmap-mvp.md). Kolega koji radi na S3 nastavlja od T05a, ostali od kartica za osnovu i odgovarajuće module.

**T06a SQL regresioni testovi** — pokreni iz korena repozitorijuma u Bash-u, uz lokalni PostgreSQL 15+ (provereno na 18.0) i `psql` (komandni klijent za PostgreSQL). Skript koristi port `55439` i pravi privremenu bazu.

```bash
bash backend/src/test/sql/t06a/t06a.sh
```

Ako na portu `55439` nemaš PostgreSQL, podigni jednokratni kontejner. Druga komanda čeka da baza primi veze. Posle provere ugasi kontejner, a Docker ga tada sam briše:

```bash
docker run -d --rm --name t06a-provera -e POSTGRES_HOST_AUTH_METHOD=trust -p 127.0.0.1:55439:5432 postgres:18
until docker exec t06a-provera pg_isready -q -h 127.0.0.1 -U postgres; do sleep 1; done
bash backend/src/test/sql/t06a/t06a.sh
docker stop t06a-provera
```

Isti skript pokreće posao `sql-t06a` u CI-ju ([automatske provere](../docs/automatske-provere.md)). Skript sadrži blok koji je ovde stajao do T03, bez izmene.

Pre migracija sva četiri testa očekivano padaju jer šeme nemaju tabele; posle migracija sva četiri prolaze. Pogledaj [prvobitni zapis neuspeha](src/test/sql/t06a/t06a-baseline-failures.txt) i [izlaz ponovljene provere pre i posle migracija](src/test/sql/t06a/t06a-verification.txt).

**T17a SQL testovi** — pokreni iz korena repozitorijuma u Bash-u: `bash backend/src/test/sql/file/run-t17a.sh`. Preduslovi su opisani na početku [skripta](src/test/sql/file/run-t17a.sh). Isti skript pokreće posao `sql-t17a` u CI-ju, i to ovako: kontejner `dsrm-t17a` bez objavljenog porta (skript radi preko `docker exec`, pa mu ne smeta baza na `5432` ili `5433`), čekanje da baza primi veze i skript. Lokalno na kraju obriši i kontejner:

```bash
docker run -d --name dsrm-t17a -e POSTGRES_PASSWORD=lokalni-test postgres:18
until docker exec dsrm-t17a pg_isready -q -h 127.0.0.1 -U postgres; do sleep 1; done
bash backend/src/test/sql/file/run-t17a.sh
docker rm -f dsrm-t17a
```

**T18a SQL testovi** — pokreni iz korena repozitorijuma u Bash-u: `bash backend/src/test/sql/file/run-t18a.sh`. Preduslovi su opisani na početku [skripta](src/test/sql/file/run-t18a.sh). Isti skript pokreće posao `sql-t18a` u CI-ju: kontejner `dsrm-t18a` bez objavljenog porta (skript radi preko `docker exec`), čekanje da baza primi veze i skript; lokalno na kraju obriši kontejner (`docker rm -f dsrm-t18a`). Skript prvo pokreće testove bez migracije (baseline pad na čuvaru), pa primenjuje `V14` i pokreće tri scenario. Pogledaj [izlaz ponovljene provere pre i posle migracije](src/test/sql/file/t18a-verification.txt).

**T12a SQL testovi** — pokreni iz korena repozitorijuma u Bash-u, uz lokalni PostgreSQL 15+ (provereno na 18.7) i `psql`. Skript koristi port `55439`, pravi privremenu bazu i briše je posle sebe:

```bash
bash backend/src/test/sql/t12a/t12a.sh
```

Ako na portu `55439` nemaš PostgreSQL, podigni jednokratni kontejner (isti obrazac kao za T06a iznad). Isti skript pokreće posao `sql-t12a` u CI-ju ([automatske provere](../docs/automatske-provere.md)) i primenjuje samo migracije svog tiketa (`V1` i `V5`).

Testovi pokrivaju: redosled poruka u postojećem kanalu (`last_seq` 0→1→2), nastanak brojača upsertom pri prvom slanju, konkurentnu dodelu u dve transakcije (jedna čeka bravu druge), povraćaj `seq`-a posle rollback-a, dupli `client_id` koji ne troši `seq`, oblik šeme (dva `UNIQUE`, FK unutar šeme, nula FK-ova preko šema) i odbijanje poruke bez brojača. Pogledaj [izlaz ponovljene provere pre i posle migracija](src/test/sql/t12a/t12a-verification.txt).


Dok test ima samostalnu komandu, u ovaj README pri njegovom spajanju dodaj tu komandu (ili link do uputstva uz test). Kada ga preuzme zajednička komanda, ažuriraj unos.

Okruženje za prvi tiket i nastavak posle spajanja opisani su u [smernicama za lokalni rad](../docs/lokalni-pocetak.md).

## Potrebni alati

- **JDK 17 ili noviji** za pokretanje Gradle-a (zahtev Gradle-a 9; isprobano sa 21). Projekat se prevodi za **Javu 25**; ako JDK 25 nije instaliran, Gradle ga preuzima sam (toolchain).
- **Docker** sa Compose v2, upaljen dok radiš: testovi i lokalna baza rade u kontejnerima.
- Gradle se ne instalira: koristi se wrapper (`./gradlew`, na Windowsu u PowerShell-u `.\gradlew.bat`).

## Prvi put

Sve komande se kucaju iz foldera `backend/`.

```sh
cp .env.example .env
```

`.env` drži lozinku lokalne baze i ne ulazi u repo.

## Testovi

```sh
./gradlew test
```

Testovi sami podižu praznu bazu `postgres:18` kroz Testcontainers i posle je brišu. Ne treba ručno pokretati bazu, ali Docker mora da radi.

Pojedinačan test: `./gradlew test --tests 'rs.raf.dsrm.PokretanjeNaPraznojBaziTest'`.

Gradle preskače testove (`Task :test UP-TO-DATE`) ako se ništa nije promenilo od poslednjeg prolaza. Za [završnu proveru pred spajanje](../CONTRIBUTING.md#završna-provera-pre-spajanja) ih zato pokreni ponovo: `./gradlew test --rerun`.

Isti testovi rade u CI-ju, u poslu `backend` ([automatske provere](../docs/automatske-provere.md)).

## Zajednice i dozvole (T08)

Provere [#25](https://github.com/DSRM-Sekcija-RAF/platforma/issues/25) su deo `./gradlew test`. Za Guild i njegove HTTP rute pokreni iz `backend/` uz Docker

```sh
./gradlew test --rerun --tests 'rs.raf.dsrm.guild.*' --tests 'rs.raf.dsrm.api.GuildApiTest'
```

Obe rute zahtevaju `Authorization: Bearer <access_token>`. Ugovor je u [arhitekturi, §6.5 i §8.2](../docs/MVP_arhitektura.md#82-rest).

- `POST /api/v1/guilds` prima `{"name":"Sekcija"}`. Vlasnik dolazi iz sesije. Odgovor 201 sadrži `guild_id`, sačuvani `name` i `channel_id` kanala „opšte”.
- `GET /api/v1/guilds?limit=20` vraća 200 sa nizom `items` (polja `guild_id` i `name`) i `next_before`. Lista obuhvata aktivna članstva, opadajuće po ID-ju zajednice. Dozvoljen je limit 1–100, podrazumevano 20. Za nastavak prosledi `next_before` kao `before`. Granični red se izostavlja. Vrednost `null` označava kraj liste.

Pre upisa API odbija kontrolne znakove, prelome reda i znakove sa svojstvom `Bidi_Control` bilo gde u nazivu. Zatim uklanja spoljne razmake, normalizuje naziv u NFC i prihvata 1–80 Unicode kodnih tačaka. Neispravan naziv daje `400 invalid_request` bez upisa i objave.

Za kreiranje API otvara transakciju i zaključava sesiju. `Guild.create` u istoj transakciji upisuje sedam redova u pet tabela iz V10 i objavljuje `ChannelCreated`. `GuildEventTest` proverava potvrdu i poništavanje zajedno sa registrom. `GuildAccessTest` izvršava kreiranje i provere dozvola kao `modul_guild`.

Za čitanje koristi `Guild.resolve`. Za zaštićeni upis u transakciji pozivaoca prvo pozovi `Auth.lockSessionForWrite`, zatim `Guild.resolveForWrite` (§7.2). Pri odbijanju prekini upis. Promena uloge mora prethodno zaključati člana sa `FOR UPDATE`. Provera za upis drži `FOR SHARE` i čita uloge zasebnom naredbom kako bi videla promenu potvrđenu tokom čekanja. `GuildPermissionTest` i `GuildApiTest` proveravaju oba redosleda pomoću `pg_blocking_pids` u PostgreSQL-u.

### Pozivi, članstvo, uloge i tuđi profil (T09)

Provere [#26](https://github.com/DSRM-Sekcija-RAF/platforma/issues/26) su deo `./gradlew test`. Samo one, iz `backend/` uz Docker:

```sh
./gradlew test --rerun --tests 'rs.raf.dsrm.api.PozivApiTest' --tests 'rs.raf.dsrm.api.ClanstvoApiTest' --tests 'rs.raf.dsrm.guild.internal.ClanstvoAtomarnostTest' --tests 'rs.raf.dsrm.guild.internal.PozivSemaTest' --tests 'rs.raf.dsrm.arhitektura.DozvoljeneZavisnostiTest'
```

Sve rute traže `Authorization: Bearer <access_token>`. Uloge su u JSON-u nazivi iz `guild.role.name`: `Vlasnik`, `Administrator`, `Član`.

| Ruta | Uspeh | Napomena |
|---|---|---|
| `POST /api/v1/guilds/{g}/invites` | 201 `{code, expires_at}` | `invite.create`. Rok je u ISO 8601 sa pomakom, strogo u budućnosti. Bez tela, bez polja ili uz `"expires_at": null` poziv je bez roka i odgovor sadrži `"expires_at": null`. Kod ima 12 slova i cifara iz `SecureRandom`. |
| `DELETE /api/v1/invites/{code}` | 204 | `invite.create` u zajednici poziva. Ponovljen opoziv i opoziv isteklog poziva vraćaju 204, a `revoked_at` ostaje prvo vreme. Nepostojeći kod: 410 `invite_invalid`. |
| `POST /api/v1/invites/{code}/join` | 201 ili 200 `{guild_id, role}` | 201 nov član ili povratak iz `left` (uloga Član, `member.joined`); 200 već aktivan član, bez promene. Istekao, opozvan ili nepostojeći poziv: 410, i za aktivnog člana. |
| `PUT /api/v1/guilds/{g}/members/{u}/role` | 200 `{user_id, role}` | Telo `{role: Administrator \| Član}`, druga vrednost 400. `member.manage`; Administratora dodeljuje i oduzima samo Vlasnik. Ista uloga: bez upisa i događaja. Cilj koji nije aktivan: 403. |
| `DELETE /api/v1/guilds/{g}/members/me` | 204 | Vlasnik: 409 `owner_cannot_leave`; već otišao ili nečlan: 403. |
| `DELETE /api/v1/guilds/{g}/members/{u}` | 204 | `member.manage`; Administrator ne uklanja Administratora ni Vlasnika. Cilj koji nije aktivan: 204 bez promene. Zajednica koja ne postoji: 404 `guild_not_found`. |
| `GET /api/v1/users/{id}` | 200 `{user_id, display_name}` | API sloj zove `Guild.sharesGuild`, pa `Users.getProfiles` (§7.1). Bez zajedničke aktivne zajednice (i za nepostojeći ID): 403. Sopstveni ID: 200 bez provere. |

Izlazak i uklanjanje ostavljaju red `left`, brišu ulogu i objavljuju `member.left {reason: left | removed}`; promena uloge menja red u `member_role` i objavljuje `member.role_changed`. Tabela `guild.invite` je iz `guild/V12`; `guild_id` ima `ON DELETE CASCADE`, pa brisanje zajednice briše i njene pozive.

Brave idu redom sesija → zajednica → član (§7.2). Uklanjanje drži zajednicu `FOR UPDATE`, ulazak i izdavanje poziva `FOR KEY SHARE`, a promena uloge `FOR NO KEY UPDATE`. Izdavanje poziva i promena uloge bi bez te brave zaključali zajednicu tek posle člana (preko FK ili drugog člana), pa bi se sa uklanjanjem istog člana završili deadlock-om. Člana koga menja, zahtev zaključava `FOR UPDATE`; pozivaoca `FOR SHARE`, a uloge čita posebnom naredbom posle brave.

Ulazak najpre proverava važenje poziva po kodu. Posle zaključavanja člana ponovo proverava da poziv nije opozvan i zaključava ga sa `FOR SHARE`. Ako je opoziv već potvrđen, ulazak vraća 410 i cela izmena se poništava. Ako je ulazak prvi zaključao poziv, opoziv čeka kraj te transakcije. Oba toka zaključavaju člana pre poziva.

## Arhitektonske provere

Uvedene u T03 ([#17](https://github.com/DSRM-Sekcija-RAF/platforma/issues/17)), prema [arhitekturi](../docs/MVP_arhitektura.md) §4.2–4.4, §6.9 i §10.1. Deo su `./gradlew test`; samo one: `./gradlew test --tests 'rs.raf.dsrm.arhitektura.*'`.

| Test | Šta proverava |
|---|---|
| `GraniceModulaTest` | Spring Modulith `verify()`: nijedan modul ne koristi `internal` paket drugog modula i nema ciklusa među modulima |
| `DozvoljeneZavisnostiTest` | ArchUnit: modul zove samo module koje mu dozvoljava tabela §4.3 (npr. `users` ne zove nijedan, `guild` samo `users`; `platform` niko ne zove i on ne zove nikoga); paket ispod `rs.raf.dsrm` koji nije modul iz tabele ruši proveru; sav produkcioni kod je u `rs.raf.dsrm`, a u samom osnovnom paketu je samo `PlatformaApplication`, koja ne zavisi od modula; `internal` paket drugog modula ruši proveru i kad ga Spring Modulith-u otvara `@NamedInterface`; slušalac događaj iz §5.7 prima, ali ga ne pravi ni objavljuje |
| `FkIzmedjuSemaTest` | posle svih migracija na praznoj bazi (i iz lokacija koje zadaje konfiguracija aplikacije) nema stranog ključa između šema (upit iz §10.1) |
| `PristupSemiTest` | aplikacija sa korisnikom baze koji ima prava samo na šemu `auth` i na tabelu `platform.event_publication` čita i piše `auth`, a baza joj odbija `users` |
| `IzuzeciTest` | `arch/allowlist.txt` je ispravan: svaki izuzetak ima razlog i rok koji nije istekao |

- **Moduli** su paketi `rs.raf.dsrm.<modul>`, a `internal` podpaket je privatan (§4.4). Spring Modulith (`GraniceModulaTest`) drugim modulima ne izlaže nijedan podpaket modula, ne samo `internal`: tip iz npr. `rs.raf.dsrm.users.dto` drugi modul koristi tek kad ga modul izloži sa `@NamedInterface`. `internal` ostaje zatvoren i tada, jer ga proverava i ArchUnit pravilo. Sav produkcioni kod je u `rs.raf.dsrm`, a u samom osnovnom paketu je samo klasa aplikacije (sa svojim fajlom), koja ne zavisi od modula: klasa van modula nije u tabeli, pa bi prenela poziv koji tabela zabranjuje. Pravila za modul počinju da važe čim njegov paket dobije prvu klasu. Tabela dozvoljenih poziva je u `src/test/kotlin/rs/raf/dsrm/arhitektura/PravilaZavisnosti.kt` i menja se samo uz promenu §4.3. Paket API sloja u §4.4 nije naveden; pravila ga očekuju kao `rs.raf.dsrm.api`. Platform (§4.1, outbox) nije u tabeli §4.3 ni kao pozivalac ni kao cilj, pa poziv ka njemu ili iz njega ruši proveru. §4.3 uređuje sinhrone pozive, a slušanje događaja katalog §5.7: slušalac sme da zavisi od klase događaja koji mu katalog namenjuje (npr. Real-time od `ResourceCreated` iz File-a), ali ne i od ostalih klasa tog modula. Spisak je `DOGADJAJI` u istom fajlu. Slušalac događaj samo prima, a pravi ga i objavljuje izvor. Real-time u §5.7 nije izvor nijednog događaja, pa proveru ruše konstruktor klase događaja, svaka objava (`publishEvent` ili `multicastEvent` na bilo kom tipu, i kao poziv i kao referenca, npr. `bus::publishEvent`) i slušalac koji vraća vrednost (Spring je objavljuje kao nov događaj; `suspend` slušalac koji vraća `Unit` prolazi). Sopstvena metoda tog imena u Real-time-u lažno ruši proveru, pa je treba preimenovati. Čitanje svojstava događaja prolazi.
- **Granice:** ArchUnit čita prevedene klase, pa ne vidi zavisnost koju kompajler ne ostavi u njima (npr. `const val`, čiju vrednost prepisuje, ili telo `inline` funkcije, koje prepisuje u pozivaoca), ni refleksiju (`Class.forName`, `getBean` po imenu, objava preko `Method.invoke`), ni predaju događaja drugom modulu koji ga objavi. SQL nad tuđom šemom iz koda modula hvata tek test modula sa korisnikom samo za njegovu šemu (ispod), koji dodaje autor modula; pogled ili funkcija u sopstvenoj šemi koji čitaju tuđu šemu prolaze i taj test i `FkIzmedjuSemaTest`. Taj korisnik ima i prava na `platform.event_publication` (registar događaja), pa test ne primećuje modul koji tu tabelu čita ili menja sopstvenim SQL-om. Takve izmene vidi pregled PR-a ([granice CI-ja](../docs/automatske-provere.md#granice)).
- **Kontrolni testovi** pokreću iste provere nad namernim povredama u `src/test/kotlin/rs/raf/primeri/` i u probnoj migraciji `src/test/resources/db/fk-preko-sema/`. Tako se vidi da provera i dalje hvata povredu. To nije deo aplikacije.
- **Izuzeci** su u [`arch/allowlist.txt`](arch/allowlist.txt): privremeni poziv koji tabela ne dozvoljava (`zavisnost`) ili strani ključ između šema (`fk`), uvek sa razlogom i rokom. Format je opisan u zaglavlju fajla. Istekao izuzetak ruši `./gradlew test`.
- **Test modula sa korisnikom samo za njegovu šemu:** posle migracija `TestcontainersConfiguration.korisnikSamoZaSemu(postgres, "<šema>")` pravi korisnika baze, a `vezaKa(postgres, kredencijali)` pokreće aplikaciju kao taj korisnik (Flyway i dalje radi kao vlasnik baze). Korisnik ima i prava na tabelu `platform.event_publication`, jer je registar događaja čita pri startu i upisuje u nju u transakciji modula (T04, §10.1, odluka 62). Primer je `PristupSemiTest`.
- Provere uskih tačaka poziva dodaju se uz prve pozivaoce (#17): `Users.createProfile` zove samo Auth, a `Guild.sharesGuild` samo API sloj (T09).

## Trajni događaji

Uvedeni u T04 ([#18](https://github.com/DSRM-Sekcija-RAF/platforma/issues/18)), prema [arhitekturi](../docs/MVP_arhitektura.md) §5.2–§5.6. Registar Spring Modulith-a upisuje po jedan red za svakog slušaoca u `platform.event_publication`, u istoj transakciji kao podatak. Posle commit-a poziva slušaoce, svakog u njegovoj transakciji, i briše red kad slušalac uspe. Red neuspelog slušaoca ostaje `FAILED` i ponovo se šalje tek pri sledećem startu (odluka 9). Tabelu pravi migracija `platform/V9`, a podešavanja su u `application.properties`. Pre ponovnog slanja `platform/afterMigrate__platform_resubmitted.sql` vraća redove zaostale u `RESUBMITTED` u `FAILED` (§5.5, odluka 62).

Deo su `./gradlew test`; samo oni: `./gradlew test --tests 'rs.raf.dsrm.TrajnostDogadjajaTest'`.

| Scenario | Šta proverava |
|---|---|
| S1 | tabelu pravi Flyway migracija `platform/V9`, ne biblioteka; kolone su iz §5.4 |
| S2 | posle commit-a oba slušaoca po jednom obrade događaj; redovi postoje samo u transakciji servisa, imaju po jedan pokušaj i nestanu posle uspeha; običan slušalac primi događaj, a red ne dobija |
| S3 | posle rollback-a nema podatka ni reda, a slušaoci nisu pozvani |
| S4 | kad slušalac padne, podatak ostaje, njegov red je `FAILED`, a red drugog nestaje; dok aplikacija radi, pokušaj se ne ponavlja |
| S5 | posle restarta neuspeli slušalac dobija događaj, a uspešni se ne poziva ponovo |
| S6 | događaj potvrđen pre zastoja aplikacije stiže posle restarta |
| S7 | ako aplikacija stane posle posla slušaoca, a pre oznake završetka, isti događaj stiže ponovo, a posao ostaje jedan |
| S8 | ako aplikacija stane usred ponovnog slanja (jedan red u obradi, tri `RESUBMITTED`), sledeći start ponovo pošalje sva četiri reda i isporuči sve; broj pokušaja raste sa svakim startom (1, 2, 3) |
| S9 | korisnik baze jednog modula (`korisnikSamoZaSemu`) objavi i primi događaj; nad ostalim tabelama u `platform` nema nijedno pravo (čitanje, upis, `TRUNCATE` i ostala), a tuđa šema je odbijena |
| S10 | objava van transakcije upiše redove, ali slušaoci dobijaju događaj tek posle restarta |
| S11 | kad slušalac padne posle svog upisa, upis se poništi, a red ostaje `FAILED`; posle restarta posao postoji jednom (za oba slušaoca) |
| S12 | skripta posle migracija, pokrenuta samo kroz Flyway, vraća zaostale `RESUBMITTED` redove u `FAILED`, a red u obradi i broj pokušaja ne menja |

- **Objava:** trajni događaj se objavljuje samo u `@Transactional` metodi (§5.6, pravilo 1). Ako `@Transactional` izostane, greške nema: redovi se upišu, a slušaoci čekaju sledeći start (S10).
- **Slušalac** drugog modula je `@ApplicationModuleListener` (§5.6, pravilo 2); registar beleži samo takve slušaoce (§5.4). Radi posle commit-a, asinhrono i u svojoj transakciji, pa njegova greška ne poništava izvornu promenu (S4), a poništava njegov upis (S11).
- **Idempotentnost:** isti događaj može stići dva puta (S7), pa posao slušaoca posle druge isporuke mora ostaviti isto stanje (§5.3). Test dvostruke isporuke je obavezan za svakog slušaoca (§5.6, pravilo 3; §10.1). Primer koristi `INSERT … ON CONFLICT DO NOTHING`.
- **Evolucija:** pri izmeni klase događaja proveri da se nezavršeni redovi sa starim JSON-om i dalje čitaju (§5.8).
- **Ograničenje biblioteke:** u Spring Modulith-u 2.1.1 objava iz transakcije koja se poništi ostaje u memoriji registra do gašenja aplikacije. Tabela je ispravna (§5.3, S3), ali memorija raste sa svakim takvim rollback-om ([spring-modulith#2030](https://github.com/spring-projects/spring-modulith/issues/2030)). Ispravka je najavljena za 2.1.4 ([#2035](https://github.com/spring-projects/spring-modulith/issues/2035)).
- **Primer** je u `src/test/kotlin/rs/raf/primeri/trajnost/`: servis koji upiše podatak i objavi događaj, dva `@ApplicationModuleListener` slušaoca i jedan običan `@TransactionalEventListener`, za koji registar ne upisuje red. Paket je van `rs.raf.dsrm`, pa ga aplikacija ne učitava sama; test ga dodaje pri startu.
- **Pomoć za testove** je `RegistarDogadjaja` (`src/test/kotlin/rs/raf/dsrm/`):
  - `redovi(jdbc)` vraća nezavršene redove: slušaoca, status, broj pokušaja i događaj kao JSON;
  - `sacekajDaNestanu(jdbc)` čeka da svi slušaoci završe, jer se završen red briše. Prolazi i kad red nikad nije nastao, pa test pre toga proveri da su redovi upisani (npr. S2, S4);
  - `pokreni(postgres, …)` pokreće aplikaciju nad zadatom bazom; drugi poziv nad istom bazom je restart. Sa `kao = kredencijali` aplikacija radi kao taj korisnik baze.
- **Pad u testu:** `TrajnostDogadjajaTest` ne prekida proces. Prvu aplikaciju „zaledi” u tački pada, pa nad istom bazom pokrene drugu; red u bazi ostavlja sama biblioteka. U S6 slušalac čeka signal, u S7 okidač u bazi odbija brisanje reda, a u S8 druga i treća aplikacija imaju jednu nit i slušaoce zadržane od starta (`primer.trajnost.zadrzi-od-starta=true`). Pre gašenja pusti zadržane slušaoce. Ako zadaci čekaju u redu kao u S8 i S12, sačekaj i da ih izvršilac završi dok je veza sa bazom još otvorena (vidi `zatvoriZadrzanu`).

## Pokretanje aplikacije

```sh
./gradlew bootRun
```

Spring Boot sam pokreće bazu iz `compose.yaml` (PostgreSQL 18), povezuje se na nju i pri startu primenjuje migracije. Provera zdravlja:

```sh
curl http://localhost:8080/actuator/health
```

U Windows PowerShell-u kucaj `curl.exe`: tamo je `curl` drugi alat (`Invoke-WebRequest`), koji odgovor `503` prijavljuje kao grešku umesto da ga samo ispiše.

Kad baza radi, odgovor je `200` sa `"status":"UP"` i `"db":{"status":"UP"}`. Kad baza ne radi, odgovor je `503` sa `"status":"DOWN"` i `"db":{"status":"DOWN"}`. Taj odgovor stiže tek posle oko 30 s, koliko aplikacija čeka na vezu sa bazom (podrazumevani `connection-timeout` za Hikari).

Bazu možeš voditi i ručno: `docker compose up -d`, `docker compose stop`, `docker compose down`. Podaci ostaju u volumenu `pgdata`; briše ih tek `docker compose down -v`. Baza je dostupna samo sa tvog računara (`127.0.0.1`).

## Migracije

Flyway primenjuje migracije automatski pri svakom startu aplikacije i u testovima; posebna komanda ne postoji.

- Mesto: `src/main/resources/db/migration/<šema>/V<broj>__<opis>.sql` (§4.4). Između broja i opisa idu dve donje crte; pogrešno ime ruši start (`Invalid versioned migration name format`), umesto da se migracija tiho preskoči.
- `V1` pravi prazne šeme `auth`, `users`, `guild`, `message`, `file` i `platform` (T01). Tvoja migracija ne pravi šemu.
- Broj verzije je zajednički za ceo backend: dva fajla ne smeju imati isti broj, ni u različitim folderima (aplikacija tada ne startuje: `Found more than one migration with version …`). Ako tiket ima migracije za dve šeme, drugi fajl dobija podverziju, npr. `auth/V2__…sql` i `users/V2_1__…sql` (verzija 2.1).
- Prve SQL kartice imaju različite verzije: `V2` i `V3` T06a (spojeno, [#68](https://github.com/DSRM-Sekcija-RAF/platforma/pull/68)), `V4` T17a ([#43](https://github.com/DSRM-Sekcija-RAF/platforma/issues/43#issuecomment-7489705274)), `V5` T12a ([#32](https://github.com/DSRM-Sekcija-RAF/platforma/issues/32#issuecomment-7491572894)), `V9` T04 (šema `platform`, [#18](https://github.com/DSRM-Sekcija-RAF/platforma/issues/18)). Spajaju se rastućim redom ([raspored](../docs/roadmap-mvp.md), „Dogovor na početku prve sesije”). Ako ranija migracija kasni, kasnija može da se spoji prva; zakašnjela tada pre svog prvog spajanja dobija sledeću slobodnu verziju. Verzija niža od već primenjene ruši start nad postojećom bazom (`Detected resolved migration not applied to database`), a pokretanje nad praznom bazom to ne otkriva.
- Primenjena migracija se ne menja. Ispravka ide kao nova migracija.

### Jednokratna nadogradnja sa main 0110b6d (T01, T13a, T19a)

Prazne baze i baze koje već imaju V6 pokreću se uobičajeno. Izdanje
`0110b6d` ima V7 i V8, ali nema V6 za `message.read_state`. Pri prelasku
na verziju sa V6 i V9–V13 redovan start takve baze prijavljuje
`Detected resolved migration not applied to database: 6`.

1. Zaustavi aplikaciju, sačuvaj rezervnu kopiju i proveri istoriju na ciljnoj bazi.

   ```sql
   SELECT version, script, success FROM flyway_schema_history ORDER BY installed_rank;
   SELECT to_regclass('message.read_state');
   ```

   Nastavi samo za uspešne V1, V2, V3, V4, V5, V7, V8 tim redom i nepostojeću
   tabelu (NULL). Za drugu istoriju proveri uzrok sa timom. Ne menjaj stare
   skripte, istoriju ni volumen baze.
2. Iz `backend/` sa istim podešavanjima baze i JWT ključeva kao za redovan
   start, samo jednom pokreni `./gradlew bootRun --args='--spring.flyway.out-of-order=true'`
   (PowerShell koristi `.\gradlew.bat` umesto `./gradlew`). Ako već prosleđuješ
   argumente aplikaciji, dodaj opciju u isti `--args`. Opcija dozvoljava sve
   zaostale verzije, zato je važna prethodna provera i ne treba je trajno uključiti.
   V6 zavisi od V5, a V7 i V8 se odnose na drugu šemu.
3. Posle uspešnog starta ponovi upite. Očekuj jednu uspešnu V6 posle V8,
   potom V9 do V13 i tabelu `message.read_state`. Proveri ranije podatke.
   Zaustavi aplikaciju i pokreni je redovno, bez dodatne opcije.
   Ako provera ne uspe, obustavi nadogradnju i sačuvaj log za analizu.

Regresiona provera na PostgreSQL-u 18 uz Docker iz `backend/` je
`./gradlew test --rerun --tests '*NadogradnjaSaMainTest'`. Test pravi tačnu
kombinaciju skripti starog izdanja, potvrđuje pad redovnog pokušaja i
proverava jednokratnu nadogradnju i sledeći start sa sačuvanim stanjem kanala.

### Provera pred spajanje migracije

Pri spajanju se proveravaju prazna baza i nadogradnja sa prethodnog stanja na `dev` ([raspored](../docs/roadmap-mvp.md), „Dogovor na početku prve sesije”; [lokalni početak](../docs/lokalni-pocetak.md) §2).

1. **Prazna baza:** `./gradlew test --rerun`. Test `PokretanjeNaPraznojBaziTest` primenjuje sve migracije na praznu bazu.
2. **Nadogradnja:** lokalna baza se prvo dovede na stanje sa `dev`, pa se pokrene tvoja grana (posle `git merge origin/dev`).

   ```sh
   git fetch origin
   git switch --detach origin/dev
   docker compose down -v      # briše lokalnu bazu, da krene od stanja na dev
   ./gradlew bootRun           # kad se u logu pojavi "Started", zaustavi sa Ctrl+C
   git switch <tvoja-grana>
   ./gradlew bootRun
   ```

   U logu drugog starta treba da piše `Migrating schema "public" to version "<tvoja verzija> - …"` i `Successfully applied`, a `curl http://localhost:8080/actuator/health` vraća `200`. Ako koristiš zamenski put iz „Ako nešto ne radi”, oba starta pokreni tom komandom.

## RustFS — korak instalacije skladišta (T05)

Sadržaj fajlova čuva se u RustFS-u (odluka 56) preko ugovornog interfejsa
`BlobStore` (`file/internal/blob/`, §4.4); referentna implementacija je
`S3BlobStore` (`file/internal/blob/s3/`). Sposobnosti ugovora U1–U9 opisane su
u MVP arhitekturi §3.4 i §7.4.

Dok skladište nije povezano sa platformom, važi alternativa iz §3.4: **korak
instalacije**. Podigni RustFS (kontejner, API na portu `9000`) i napravi
bucket; pravila isteka za `staging/` i `verify/` (rok 1 dan) i CORS za domen
aplikacije postavlja `BlobStore.provision(...)` — idempotentno, pa se može
ponavljati. Poziv `provision` pri startu aplikacije i povezivanje sa
compose-om dolaze sa tiketom koji povezuje skladište (T26a). Podešavanje i
stvarno ponašanje su dokazani ugovornim testovima (`c08b`) i T05a proverom
(`backend/test/rustfs/`).

Ugovorne provere (34) pokreće se iz `backend/` sa:
`./gradlew test --tests 'rs.raf.dsrm.file.internal.blob.*'` (RustFS se sam
podiže u Testcontainers-u, slika prikovana digestom iz [`test/rustfs/`](test/rustfs/README.md)).

## Ako nešto ne radi

- **Port 5432 je zauzet** (npr. lokalno instaliran PostgreSQL ili drugi kontejner): u `.env` postavi `POSTGRES_PORT=5433`. Ako port drži drugi kontejner, `docker compose up -d` javlja `port is already allocated`. Ako ga drži PostgreSQL instaliran na Windowsu, a Docker radi u WSL-u, pokretanje baze ne javlja grešku: aplikacija stigne do tog PostgreSQL-a i javi `password authentication failed for user "platforma"` ili da korisnik `platforma` ne postoji.
- **Port 8080 je zauzet:** `./gradlew bootRun --args='--server.port=8081'`.
- **Spring ne može da pokrene `docker`** (`Cannot run program "docker"`, npr. kad Docker radi samo u WSL-u, bez Docker Desktop-a): podigni bazu ručno i isključi automatsko pokretanje. Port i lozinka su iz `.env`.

  ```sh
  docker compose up -d
  SPRING_DATASOURCE_PASSWORD='<POSTGRES_PASSWORD iz .env>' ./gradlew bootRun --args='--spring.docker.compose.enabled=false --spring.datasource.url=jdbc:postgresql://localhost:<POSTGRES_PORT iz .env>/platforma --spring.datasource.username=platforma'
  ```

  U Windows PowerShell-u:

  ```powershell
  docker compose up -d
  $env:SPRING_DATASOURCE_PASSWORD='<POSTGRES_PASSWORD iz .env>'; .\gradlew.bat bootRun --args='--spring.docker.compose.enabled=false --spring.datasource.url=jdbc:postgresql://localhost:<POSTGRES_PORT iz .env>/platforma --spring.datasource.username=platforma'
  ```

  Lozinka ide kroz promenljivu, da ne bi morala da se piše pod navodnicima unutar `--args`.
- **Testcontainers ne nalazi Docker:** Docker mora biti dostupan Javi. Docker Desktop radi bez podešavanja; za druge postavke vidi [podržana Docker okruženja](https://java.testcontainers.org/supported_docker_environment/).

## Isprobane verzije (T01)

| Alat | Verzija |
|---|---|
| Spring Boot | 4.1.3 |
| Spring Modulith | 2.1.1 |
| Kotlin | 2.3.21 |
| Gradle (wrapper) | 9.9.3 |
| JDK | 25.0.3; 25.0.5.1 (Azul Zulu, preuzeo Gradle) |
| PostgreSQL | 18.7 (`postgres:18`) |
| Flyway | 12.4.0 |
| Testcontainers | 2.0.5 |
| ArchUnit (T03) | 1.4.2 |
| Docker Engine | 29.9.3 (u WSL-u, linux/arm64) |
| Docker Compose | v5.7.2 |
| JDK za pokretanje Gradle-a | 21.0.12 |
| Operativni sistem | Windows 11 Pro, ARM64 |

Gde je šta isprobano:
- testovi (`./gradlew test`) i zamenski put iz „Ako nešto ne radi”: Windows 11 ARM64, Docker Engine u WSL-u;
- `./gradlew bootRun` sa automatskim pokretanjem baze: Windows 11 ARM64 sa Docker CLI-jem za Windows i Linux arm64 (kontejner `eclipse-temurin:25-jdk`), oba u nezavisnom pregledu.
