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
5. Pošalji granu, otvori PR sa ciljnom granom `dev`, navedi stvarni issue broj (npr. `#42`) i zabeleži rezultate. Svež agent pregleda konačnu izmenu prema aktuelnom `dev`. Ispravi potvrđene nalaze, ponovi pogođene testove i nezavisnu proveru. Ako `dev` u međuvremenu dobije povezanu izmenu, ponovi integraciju i relevantne provere.
6. Nosilac spaja svoj PR kada su kriterijumi ispunjeni, provere na konačnoj verziji uspešne i nalazi razrešeni. Predlog za ovaj projekat je squash merge kako bi jedan tiket ostavio jednu celinu u istoriji grane `dev`. Posle spajanja u `dev` zatvori implementacioni issue i proveri status „Spojeno u dev” na tabli. Ako je podrazumevana grana `main`, ključna reč Closes u opisu PR-a prema `dev` neće automatski zatvoriti issue. Na sesiji pokaži scenario, test i rezultat pregleda.

Pre spajanja izvrši funkcionalne i integracione provere koje zahteva obim tiketa i zabeleži komande i rezultate. Dok T03 ne uvede CI, provere pokreni lokalno. Kada je CI uveden, mora proći na ažurnom PR-u. Za izdanje mentor bira konkretan SHA sa `dev`, proverava kandidata i spaja ga u `main`.

Za primere i demonstraciju koristi sintetičke podatke. Ključeve, lozinke i privatne studentske podatke čuvaj izvan repozitorijuma.

Postupak provere izdanja opisan je u [načinu rada sekcije](docs/nacin-rada.md).
