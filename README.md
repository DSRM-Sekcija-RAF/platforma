# Platforma DSRM sekcije RAF

Zajednički projekat za razvoj veb-platforme za komunikaciju i deljenje sadržaja.
Prvi korisnici su članovi sekcije. Aplikaciju oblikujemo tako da kasnije može da
posluži i drugim zajednicama.

## Specifikacija MVP-a

- [Arhitektura MVP-a](docs/MVP_arhitektura.md) — moduli, model podataka, API, događaji, greške i očekivano ponašanje.
- [Obim MVP-a](docs/obim.md) — šta isporučujemo u prvoj verziji, koja ograničenja prihvatamo i šta ostaje za kasnije.
- [Dnevnik odluka](docs/odluke.md) — koje smo odluke doneli, zašto i kako predložiti promenu.
- [Slučajevi upotrebe i skice interfejsa](docs/slucajevi-upotrebe-mvp.md) — šta korisnik može da uradi i kako izgleda tok otpremanja fajla.

[Sva dokumentacija u direktorijumu `docs/`](docs/)

## Počni ovde

Na [tabli zadataka](https://github.com/orgs/DSRM-Sekcija-RAF/projects/1) svaki član bira slobodan tiket iz kolone **Spremno za rad**, dodeljuje ga sebi i pomera u **U radu**. U tiketu su opis ponašanja, prethodnici i deo specifikacije koji treba pročitati. Oznake poput T02 koriste se i u roadmapu i u naslovima GitHub tiketa.

| Tema | Uputstvo |
|---|---|
| Izbor tiketa i zavisnosti | [Raspodela i svih 47 tiketa](docs/roadmap-mvp.md) · [Kako se ažurira tabla](docs/nacin-rada.md) |
| Kloniranje, prvi test i nastavak posle spajanja | [Lokalni početak — konkretni koraci za svih osmoro](docs/lokalni-pocetak.md) |
| Dogovor sa LLM agentom, TDD i nezavisan pregled | [Rad sa LLM-om — promptovi i obrađen primer](docs/vodic-za-rad-sa-llm.md) |
| Grana tiketa i predaja PR-a | [Grane i predaja](CONTRIBUTING.md) · [Završna provera svih testova](CONTRIBUTING.md#završna-provera-pre-spajanja) |

## Prethodni zadaci

- [Završno usaglašavanje specifikacije](docs/usaglasavanje-dokumentacije-mvp.md)
- [Zadatak za dijagram i skice](docs/zadatak-slucajevi-upotrebe-mvp.md)
- [Raniji plan prve iteracije](docs/prva-iteracija.md)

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
