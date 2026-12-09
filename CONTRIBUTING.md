# Kako doprinosimo projektu

Tiket obično radi jedan student. Kada dele nedeljiv tok, mogu ga preuzeti u paru, a po potrebi i utroje (najviše troje ukupno). Svako odgovara za svoj deo i njegove provere. Jedan nosilac koordinira rad, organizuje svež LLM pregled cele izmene i spaja PR u `dev`. Ljudski pregled je dobrovoljan.

Pre prve raspodele mentor (ili administrator po dogovoru) objavljuje usvojenu dokumentaciju i otvara zajednički `dev` sa proverenog komita `main` koji je sadrži. Student posle `git fetch origin` može proveriti `git rev-parse origin/dev`. Kada grana već postoji, koristi se njeno trenutno stanje.

1. Za ovu nedelju izaberi tiket iz [roadmapa](docs/roadmap-mvp.md) čiji su prethodnici već na `dev`. Pri nedeljnoj podeli svako dobija odmah spreman posao. Ako završiš ranije, možeš preuzeti novootključanu karticu. U tiketu navedi nosioca i podelu posla ako vas je više. Granu otvori sa `origin/dev`. Ne zasnivaj rad na nespojenoj tuđoj grani. Ako planiraš menjanje istog ugovora ili migracije kao kolega, dogovorite redosled pre pisanja koda.
2. Iz čistog radnog stabla otvori kratkotrajnu granu za taj tiket. Na primer, ako je stvarni broj GitHub issue-a 42, upotrebi sledeće komande.

   ```sh
   git status --short --branch
   git fetch origin
   git switch --no-track -c feat/42-pozivi origin/dev
   ```

3. U paru ili utroje unapred podelite fajlove između agenata. Za zajednički fajl dogovorite redosled i predaju pre sledeće izmene. Dogovori scenarije i prođi kroz TDD prema [studentskom vodiču](docs/vodic-za-rad-sa-llm.md). U PR uključi kod, njegove testove i prateću dokumentaciju. Izbegni masovno preformatiranje i usputne izmene tuđih modula. Dok radiš, možeš otvoriti draft PR da ostali vide obim i datoteke.
4. Pred završnu proveru sačuvaj svoj rad u komitima i proveri novosti na razvojnoj grani. Na svojoj grani pokreni `git fetch origin`, pa `git merge origin/dev`. Za konflikt proveri nameru obe izmene pomoću tiketa, diff-a i ugovora. Ako se dva ispravna ponašanja kose, razjasni sa nosiocem drugog tiketa. Pokreni testove oba toka čak i kada Git sam spoji tekst. Kod Flyway migracija proveri i jedinstvenost verzija i podizanje baze sa svim migracijama.
5. Pošalji granu, otvori PR sa ciljnom granom `dev`, navedi stvarni issue broj (npr. `#42`) i zabeleži rezultate. Svež agent pregleda konačnu izmenu prema aktuelnom `dev`. Ispravi potvrđene nalaze, ponovi pogođene testove i nezavisnu proveru.
6. Nosilac spaja svoj PR kada su kriterijumi ispunjeni, svi testovi prošli prema [završnoj proveri](#završna-provera-pre-spajanja) i nalazi razrešeni. Predlog za ovaj projekat je squash merge kako bi jedan tiket ostavio jednu celinu u istoriji grane `dev`. Posle spajanja u `dev` zatvori implementacioni issue i proveri status „Spojeno u dev” na tabli. Ako je podrazumevana grana `main`, ključna reč Closes u opisu PR-a prema `dev` neće automatski zatvoriti issue. Na sesiji pokaži scenario, test i rezultat pregleda.

## Završna provera pre spajanja

**Svaki PR prema `dev` sme da se spoji tek kada svi do tada uvedeni automatski testovi projekta prođu na kombinaciji izmene i aktuelnog `dev`.** To obuhvata backend i frontend, ranije i nove testove, uključujući integracione i izvršive arhitektonske provere. Tokom TDD-a slobodno pokreći samo test za scenario koji upravo razvijaš.

**Dok GitHub automatski ne blokira zastarele PR-ove, dogovorite redosled spajanja** u zajedničkom kanalu sekcije. Kada dođe tvoj red, potvrdi sa ostalim nosiocima da samo ti spajaš, pa kreni od koraka 1. Javi kada završiš ili prepustiš red. Ostali za to vreme nastavljaju rad na svojim granama.

1. Na grani tiketa sačuvaj sve izmene u komitima. Pokreni `git fetch origin`, zatim `git merge origin/dev`. Razreši eventualne konflikte i pošalji konačnu granu na GitHub.
2. **Dok T03 ne uvede GitHub Actions**, lokalno pokreni sve postojeće testove. Komande potraži u [backend](backend/README.md) i [frontend uputstvu](frontend/README.md). Ako raniji tiket još ima samostalnu proveru izvan zajedničke komande, pokreni i nju prema njegovom uputstvu. U PR upiši SHA grane tiketa (`git rev-parse HEAD`) i SHA ciljnog `dev` (`git rev-parse origin/dev`), komande i rezultate.
3. **Kada T03 uvede GitHub Actions**, otvori karticu **Checks** na svom PR-u. Otvori detalje svakog očekivanog posla prema [spisku iz projektnog uputstva](docs/automatske-provere.md). U izlazu proveri da su se testovi zaista izvršili i prošli. Ako posla nema ili piše `skipped`, otkloni uzrok sa nosiocem CI-ja i sačekaj novo izvršavanje. U PR priloži link do uspešnog izvršavanja. Ako uvodiš novi test, proveri u izlazu da ga zajednička komanda pokreće.
4. Ako obavezan test padne, bude preskočen ili se ne pokrene, PR ostaje otvoren. Pogledaj izlaz, ponovi proveru lokalno i ispravi uzrok. Ako isti test pada i na čistom `origin/dev`, zabeleži komandu i rezultat i javi nosiocu pogođenog tiketa. Posle ispravke ponovi ceo skup. Neposredno pre spajanja pokreni `git fetch origin` pa `git log --oneline HEAD..origin/dev`. Prazan izlaz druge komande znači da tvoja grana uključuje najnoviji preuzeti `dev`. Ako vidiš komite, vrati se na korak 1. Svaka nova izmena u PR-u ili na `dev` zahteva novu kompletnu proveru kombinovane verzije.

Za primere i demonstraciju koristi sintetičke podatke. Ključeve, lozinke i privatne studentske podatke čuvaj izvan repozitorijuma.

Postupak provere izdanja opisan je u [načinu rada sekcije](docs/nacin-rada.md).
