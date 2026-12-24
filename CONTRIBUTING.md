# Kako doprinosimo projektu

Tiket obično radi jedan student. Kada dele nedeljiv tok, mogu ga preuzeti u paru, a po potrebi i utroje (najviše troje ukupno). Svako odgovara za svoj deo i njegove provere. Jedan nosilac koordinira rad, organizuje svež LLM pregled cele izmene i spaja PR u `dev`. Ljudski pregled je dobrovoljan.

Radna grana svakog tiketa kreće sa aktuelnog `origin/dev`. Za izdanje se priprema poseban PR prema `main`.

1. Za ovu nedelju izaberi tiket iz [roadmapa](docs/roadmap-mvp.md) čiji su prethodnici već na `dev`. Pri nedeljnoj podeli svako dobija odmah spreman posao. Ako završiš ranije, možeš preuzeti novootključanu karticu. U tiketu navedi nosioca i podelu posla ako vas je više. Granu otvori sa `origin/dev`. Ne zasnivaj rad na nespojenoj tuđoj grani. Ako planiraš menjanje istog ugovora ili migracije kao kolega, dogovorite redosled pre pisanja koda.
2. Iz čistog radnog stabla otvori kratkotrajnu granu za taj tiket. Na primer, ako je stvarni broj GitHub issue-a 42, upotrebi sledeće komande.

   ```sh
   git status --short --branch
   git fetch origin
   git switch --no-track -c feat/42-pozivi origin/dev
   ```

3. U paru ili utroje unapred podelite fajlove između agenata. Za zajednički fajl dogovorite redosled i predaju pre sledeće izmene. Dogovori [najmanji skup razumljivih primera](docs/razumljivi-testovi.md) i prođi kroz TDD prema [studentskom vodiču](docs/vodic-za-rad-sa-llm.md). U PR uključi kod, njegove testove i prateću dokumentaciju. Izbegni masovno preformatiranje i usputne izmene tuđih modula. Dok radiš, možeš otvoriti draft PR da ostali vide obim i datoteke.
4. Pred završnu proveru sačuvaj svoj rad u komitima i proveri novosti na razvojnoj grani. Na svojoj grani pokreni `git fetch origin`, pa `git merge origin/dev`. Za konflikt proveri nameru obe izmene pomoću tiketa, diff-a i ugovora. Ako se dva ispravna ponašanja kose, razjasni sa nosiocem drugog tiketa. Pokreni testove oba toka čak i kada Git sam spoji tekst. Kod Flyway migracija proveri i jedinstvenost verzija i podizanje baze sa svim migracijama.
5. Pošalji granu, otvori PR sa ciljnom granom `dev`, navedi stvarni issue broj (npr. `#42`) i zabeleži rezultate. Svež agent pregleda konačnu izmenu prema aktuelnom `dev`. Primeni [pravilo o završetku tiketa](docs/nacin-rada.md#kada-je-tiket-završen). Ispravi blokade, ponovi pogođene testove i traži ciljanu proveru tih ispravki.
6. Nosilac spaja svoj PR kada su kriterijumi ispunjeni, svi testovi prošli prema [završnoj proveri](#završna-provera-pre-spajanja) i nema blokirajućih nalaza. Predlog za ovaj projekat je squash merge kako bi jedan tiket ostavio jednu celinu u istoriji grane `dev`. Posle spajanja u `dev` zatvori implementacioni issue i proveri status „Spojeno u dev” na tabli. Ako je podrazumevana grana `main`, ključna reč Closes u opisu PR-a prema `dev` neće automatski zatvoriti issue. Na sesiji pokaži primer, test i rezultat pregleda samo za novi deo. Već prikazani rad se ne izlaže ponovo.

## Završna provera pre spajanja

**Svaki PR prema `dev` sme da se spoji tek kada svi do tada uvedeni automatski testovi projekta prođu na kombinaciji izmene i aktuelnog `dev`.** To obuhvata backend i frontend, ranije i nove testove, uključujući integracione i izvršive arhitektonske provere. Tokom TDD-a slobodno pokreći samo test za scenario koji upravo razvijaš.

**GitHub štiti `dev`.** Svaki tiket prolazi kroz PR. Nosilac ga sam spaja kada njegova grana uključuje najnoviji `dev`, `zavrsna-provera` je zelena i ispunjeni su kriterijumi tiketa. Posebno odobrenje drugog studenta nije obavezno. Ako kolega u međuvremenu spoji drugi PR, ponovi korake za novi `dev`.

1. Na grani tiketa sačuvaj sve izmene u komitima. Pokreni `git fetch origin`, zatim `git merge origin/dev`. Razreši eventualne konflikte i pošalji konačnu granu na GitHub.
2. Proveri da su svi testovi koje tvoj tiket uvodi obuhvaćeni odgovarajućim CI poslom. Samostalni RustFS skup ima svoj posao `rustfs-t05a`. Ako novi test nema posao, dopuni CI prema [uputstvu](docs/automatske-provere.md#kad-dodaješ-test-ili-posao).

3. Otvori **Checks** na PR-u. Otvori detalje svakog očekivanog posla prema [spisku iz projektnog uputstva](docs/automatske-provere.md). U izlazu proveri da su se testovi zaista izvršili i prošli. Ako posla nema ili piše `skipped`, otkloni uzrok sa nosiocem CI-ja i sačekaj novo izvršavanje. U PR priloži link do uspešnog izvršavanja. Ako uvodiš novi test, proveri u izlazu da ga zajednička komanda pokreće.
4. Ako obavezan test padne, bude preskočen ili se ne pokrene, PR ostaje otvoren. Pogledaj izlaz, ponovi proveru lokalno i ispravi uzrok. Ako isti test pada i na čistom `origin/dev`, zabeleži komandu i rezultat i javi nosiocu pogođenog tiketa. Posle ispravke ponovi ceo skup. Neposredno pre spajanja pokreni `git fetch origin` pa `git log --oneline HEAD..origin/dev`. Prazan izlaz druge komande znači da tvoja grana uključuje najnoviji preuzeti `dev`. Ako vidiš komite, vrati se na korak 1. Svaka nova izmena u PR-u ili na `dev` zahteva novu kompletnu proveru kombinovane verzije.

Za primere i demonstraciju koristi sintetičke podatke. Ključeve, lozinke i privatne studentske podatke čuvaj izvan repozitorijuma.

Postupak provere izdanja opisan je u [načinu rada sekcije](docs/nacin-rada.md).
