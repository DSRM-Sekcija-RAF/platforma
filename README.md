# Platforma DSRM sekcije RAF

Zajednički projekat za razvoj veb-platforme za komunikaciju i deljenje sadržaja.
Prvi korisnici su članovi sekcije. Aplikaciju oblikujemo tako da kasnije može da
posluži i drugim zajednicama.

## Specifikacija MVP-a

[Arhitektura MVP-a](docs/MVP_arhitektura.md) definiše module, model podataka,
tokove, API-je, greške i provere. [Dnevnik odluka](docs/odluke.md) beleži važeći
dizajn i obrazloženja; [obim](docs/obim.md) izdvaja ograničenja i dalji razvoj.

## Prethodni zadaci za razradu dokumentacije

- [Završno usaglašavanje dokumentacije](docs/usaglasavanje-dokumentacije-mvp.md)
- [Od slučajeva upotrebe do skice interfejsa](docs/zadatak-slucajevi-upotrebe-mvp.md)

Ovi zadaci čuvaju kontekst predaje; važeće ponašanje definiše specifikacija.

## Trenutno stanje

Repozitorijum sadrži specifikaciju i početne direktorijume za frontend i backend.
**Aplikacija još nije implementirana i nema komandu za pokretanje.**

Sledeći korak je priprema implementacionih zadataka i lokalnog razvojnog
okruženja prema specifikaciji. Provereno uputstvo za pokretanje dodaje se
uz implementaciju osnove.

## Odakle početi

1. Pročitajte [ciljeve i granice projekta](docs/obim.md).
2. Pročitajte relevantne tokove i ugovore u arhitekturi.
3. Proverite važeće [odluke dizajna](docs/odluke.md).
4. [Prva iteracija](docs/prva-iteracija.md) je istorijski plan, ne aktuelna specifikacija.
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

## Lokalno pokretanje — dopuniti nakon postavljanja osnove

Uputstvo za lokalno pokretanje treba da sadrži:

- potrebne alate i njihove proverene verzije;
- tačne komande za instalaciju i pokretanje frontenda i backenda;
- potrebnu konfiguraciju i primer bez tajnih vrednosti, ako je potreban;
- lokalne adrese i način provere da sve radi;
- način pripreme probnih podataka i rešavanje poznatih problema.

Pokretanje treba proveriti u čistom lokalnom okruženju.
