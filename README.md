# Platforma DSRM sekcije RAF

Zajednički projekat za razvoj veb-platforme za komunikaciju i deljenje sadržaja.
Prvi korisnici su članovi sekcije. Aplikaciju oblikujemo tako da kasnije može da
posluži i drugim zajednicama.

## Aktuelni zadatak — završno usaglašavanje dokumentacije

[Uputstvo za studente: završno usaglašavanje dokumentacije za MVP](docs/usaglasavanje-dokumentacije-mvp.md)
sadrži pitanja, smernice, rok i način predaje za narednu sesiju.
To je polazna tačka za aktuelni rad na dokumentaciji, pre implementacije MVP-a.

## Aktuelni zadatak za frontend

[Od slučajeva upotrebe do skice interfejsa](docs/zadatak-slucajevi-upotrebe-mvp.md)

## Trenutno stanje

Repozitorijum sadrži organizaciju projekta, dogovoreni pravac i zadatke prve
iteracije. **Implementacija i tehnološki stek još nisu postavljeni.** Projekat
trenutno nema komandu za pokretanje.

Prvi zajednički zadatak je izbor tehnologija i postavljanje lokalnog razvojnog
okruženja. Kada to proradi, ovde treba dodati provereno uputstvo za pokretanje.

## Odakle početi

1. Pročitajte [ciljeve i granice projekta](docs/obim.md).
2. Prođite kroz [zadatke prve iteracije](docs/prva-iteracija.md).
3. Zapišite izbor tehnologija u [dogovore i odluke](docs/odluke.md).
4. Dogovorite nosioce zadataka prema [načinu rada timova](docs/nacin-rada.md).
5. Izmene predajte prema [uputstvu za doprinos](CONTRIBUTING.md).
6. Specifikacija [arhitekture](docs/MVP_arhitektura.md)
7. [Slučajevi upotrebe i skice interfejsa](docs/slucajevi-upotrebe-mvp.md)

## Struktura

| Putanja | Namena |
| --- | --- |
| `frontend/` | Zajednički korisnički interfejs sa modulima Komunikacija i Materijali |
| `backend/` | Zajednička serverska aplikacija sa odvojenim modulima |
| `docs/` | Zahtevi, odluke, zadaci i objašnjenja |
| `.github/` | Šabloni za zadatke i pregled izmena |

Oba tima rade u jednom repozitorijumu. Svaki tim razvija svoj modul kroz
frontend i backend. Zajedničke delove usklađuju koordinatori oba tima.

## Cilj prve iteracije

Jedna lokalna aplikacija sa dva ekrana i probnim podacima:

- **Komunikacija:** izbor kanala i čitanje njegovih probnih poruka.
- **Materijali:** izbor foldera i pregled probnih zapisa o datotekama.

Podatke vraća lokalni backend. Prijava, baza, slanje poruka i rad sa stvarnim
fajlovima dolaze u narednim iteracijama.

## Lokalno pokretanje — dopuniti nakon postavljanja osnove

Odgovorni za zajedničku osnovu ovde upisuju:

- potrebne alate i njihove proverene verzije;
- tačne komande za instalaciju i pokretanje frontenda i backenda;
- potrebnu konfiguraciju i primer bez tajnih vrednosti, ako je potreban;
- lokalne adrese i način provere da sve radi;
- način pripreme probnih podataka i rešavanje poznatih problema.

Uputstvo proverava član koji nije postavljao okruženje.

## Status dogovora

Polazni dogovor je zabeležen 28. oktobra 2026. Rok prve iteracije je sledeća
sesija, 4. novembra 2026, osim ako mentor i timovi dogovore drugačije.
Širi cilj je upotrebljiv MVP za približno šest do osam nedelja.
