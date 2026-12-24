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

**[Kako nastavljamo rad na tiketima](docs/smernice-za-dalji-rad.md)** — poruka sekciji o obimu zadataka, izboru testova i izlaganju.

Aktuelni kod i uputstva za studentske tikete nalaze se na [razvojnoj grani `dev`](https://github.com/DSRM-Sekcija-RAF/platforma/tree/dev). Na `main` se objavljuju proverena izdanja. Repozitorijum i [tiketi](https://github.com/DSRM-Sekcija-RAF/platforma/issues) su javni. Pristup radnoj tabli imaju članovi tima.

Na [tabli zadataka](https://github.com/orgs/DSRM-Sekcija-RAF/projects/1) svaki član bira slobodan tiket iz kolone **Spremno za rad**, dodeljuje ga sebi i pomera u **U radu**. U tiketu su opis ponašanja, prethodnici i deo specifikacije koji treba pročitati. Oznake poput T02 koriste se i u roadmapu i u naslovima GitHub tiketa.

| Tema | Uputstvo |
|---|---|
| Izbor tiketa i zavisnosti | [Raspodela i zavisnosti svih MVP tiketa](docs/roadmap-mvp.md) · [Kako se ažurira tabla](docs/nacin-rada.md) |
| Kloniranje, prvi test i nastavak posle spajanja | [Lokalni početak — konkretni koraci za svih osmoro](docs/lokalni-pocetak.md) |
| Kada završiti tiket i gde zabeležiti dodatne primedbe | [Granice pregleda](docs/nacin-rada.md#kada-je-tiket-završen) |
| Koliko primera izabrati i šta pokazati na sesiji | [Razumljivi testovi](docs/razumljivi-testovi.md) · Već prikazani rad se ne izlaže ponovo. |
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

## Lokalno pokretanje

- [Backend](backend/README.md) — JDK, Gradle wrapper, PostgreSQL, pokretanje aplikacije i testovi.
- [Frontend](frontend/README.md) — Node.js, instalacija zavisnosti, Vite i Vitest.
- [Automatske provere](docs/automatske-provere.md) — poslovi na PR-u, tumačenje rezultata i samostalne provere.
