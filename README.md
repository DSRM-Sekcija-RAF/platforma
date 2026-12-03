# Platforma DSRM sekcije RAF

Zajednički projekat za razvoj veb-platforme za komunikaciju i deljenje sadržaja.
Prvi korisnici su članovi sekcije. Aplikaciju oblikujemo tako da kasnije može da
posluži i drugim zajednicama.

## Počni ovde

Otvori [tablu zadataka](https://github.com/orgs/DSRM-Sekcija-RAF/projects/1), izaberi slobodan tiket iz **Spremno za rad**, dodeli ga sebi i pomeri u **U radu**. U tiketu su opis ponašanja, prethodnici i deo specifikacije koji treba pročitati. Oznake poput T02 koriste se i u roadmapu i u naslovima GitHub tiketa.

| Šta želiš da uradiš | Gde da pogledaš |
|---|---|
| Izaberem prvi ili naredni tiket, vidim šta je spremno i koga moj rad otključava | [Raspodela i svih 47 tiketa](docs/roadmap-mvp.md) · [Kako se ažurira tabla](docs/nacin-rada.md) |
| Prvi put kloniram repo, pokrenem svoj lokalni test ili nastavim posle spajanja | [Lokalni početak — konkretni koraci za svih osmoro](docs/lokalni-pocetak.md) |
| Dam agentu tiket, razjasnim očekivanja, sprovedem TDD i pokrenem nezavisan pregled | [Rad sa LLM-om — promptovi i obrađen primer](docs/vodic-za-rad-sa-llm.md) |
| Otvorim granu, uskladim je sa dev, predam PR i demonstriram rezultat | [Grane, provere i spajanje](CONTRIBUTING.md) |
| Proverim ponašanje, API, podatke ili raniju odluku | [Arhitektura](docs/MVP_arhitektura.md) · [Dnevnik odluka](docs/odluke.md) · [Obim MVP-a](docs/obim.md) |
| Razumem korisnički cilj i šta prikazati tokom otpremanja | [Slučajevi upotrebe i skice interfejsa](docs/slucajevi-upotrebe-mvp.md) |

### Prolazak na prvoj sesiji · oko pet minuta

1. **Tabla.** Otvorite kolonu **Spremno za rad** i pokažite jedan tiket, recimo T02. Pronađite kriterijum prihvatanja i kartice koje posle njegovog spajanja mogu da krenu.
2. **Lokalna grana.** U smernicama za lokalni početak pronađite komandu za otvaranje grane iz `origin/dev` i red za svoj zadatak. Frontend T02 i T16a mogu početi istovremeno.
3. **Razgovor sa agentom.** Otvorite prvi prompt iz LLM vodiča. Na jednom scenariju objasnite šta student treba da potvrdi pre pisanja prvog testa i kako prepoznaje očekivani pad.
4. **Predaja.** Pokažite gde nosilac beleži testove i nezavisni pregled. Student spaja svoj PR u `dev` i pomera spremne naslednike. Mentor proverava povezanu verziju za `main`.

Zajedničke komande za pokretanje aplikacije stižu kroz T01 i T02. Dok ti tiketi traju, koristite lokalne korake za svoju karticu.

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
