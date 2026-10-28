# Prva iteracija: lokalna osnova sa dva modula

**Ciljni datum:** 4. novembar 2026, uz potvrdu na sekciji.

**Rezultat:** svaki član može da pokrene jednu aplikaciju sa ekranima
„Komunikacija” i „Materijali”, a oba tima umeju da objasne svoju implementaciju.

Očekivani rad između sesija je tri do šest sati po članu. Prekoračenje ili
blokadu prijavite koordinatoru i mentoru radi prilagođavanja obima.

## Pre početka rada

- Mentor i studenti potvrđuju stek i upisuju ga u [odluke](odluke.md).
- Mentor obezbeđuje pristup repozitorijumu.
- Timovi biraju koordinatore i nosioce zadataka.
- Po jedan predstavnik oba tima zajedno postavlja početnu osnovu.

Za sada nema autentifikacije, baze, stvarnih korisničkih podataka, slanja
poruka, stvarnih fajlova, poziva ni javnog postavljanja.
Backend čuva probne podatke u kodu ili JSON fajlovima.

## 1. Zajednička osnova

**Nosioci:** po jedan imenovani član oba tima; imena upisati u zadatak.

### Rad

1. Postavite frontend i backend u postojeće foldere.
2. Dodajte stranice „Komunikacija” i „Materijali” i navigaciju između njih.
3. Omogućite lokalne pozive frontenda ka backendu.
4. Dodajte `GET /api/health` sa odgovorom `{"status":"ok"}`.
5. U koreni README dodajte tačne verzije alata, komande za instalaciju i
   pokretanje, lokalne adrese i potrebnu konfiguraciju bez tajnih vrednosti.

### Prihvatanje

- Oba procesa mogu da se pokrenu prema uputstvu.
- Navigacija otvara obe stranice.
- Provera zdravlja servera vraća dogovoreni odgovor.
- Drugi član uspeva da ponovi pokretanje.

Zajedničku osnovu spojite rano, da oba tima rade na istom projektu.
Dok se osnova priprema, ostali članovi dogovaraju podatke, skice ekrana i
kriterijume svojih zadataka.

## 2. Komunikacija

**Nosilac:** tim za komunikaciju.

### Rad

1. Pripremite kanale „Opšte” i „Dogovori za sekciju”.
2. Svaki kanal ima `id` i `name`.
3. Svaki kanal ima najmanje dve poruke sa poljima `id`, `channelId`,
   `authorName` i `text`. Koristite izmišljena imena i probni sadržaj.
4. Dodajte `GET /api/channels` koji vraća JSON niz kanala.
5. Dodajte `GET /api/channels/:channelId/messages` koji vraća JSON niz poruka
   izabranog kanala. Za nepostojeći kanal vratite `404`.
6. Na ekranu prikažite kanale. Klik na kanal učitava njegove poruke.
7. Prikažite autora i tekst svake poruke.
8. Ako učitavanje ne uspe, prikažite razumljivu poruku o grešci.

### Prihvatanje

- Izbor svakog kanala prikazuje samo njegove poruke.
- Podaci dolaze sa backenda; frontend ne održava drugu kopiju probnih podataka.
- Zaustavljanje backenda daje razumljivu grešku u interfejsu.
- Na stranici piše „Demonstracioni prikaz — probni podaci”.
- Nema polja za slanje poruke u ovoj iteraciji.
- Članovi umeju da objasne tok zahteva i odgovora.

## 3. Materijali

**Nosilac:** tim za materijale.

### Rad

1. Pripremite foldere „Sesija 1” i „Sesija 2”, sa poljima `id` i `name`.
2. U svakom folderu pripremite najmanje dva zapisa o datotekama sa poljima
   `id`, `folderId`, `name` i `uploadedByName`.
3. Dodajte `GET /api/folders` koji vraća JSON niz foldera.
4. Dodajte `GET /api/folders/:folderId/files` koji vraća JSON niz zapisa o
   datotekama. Za nepostojeći folder vratite `404`.
5. Na ekranu prikažite foldere. Klik na folder učitava njegove zapise.
6. Prikažite naziv datoteke i ime probnog autora.
7. Ako učitavanje ne uspe, prikažite razumljivu poruku o grešci.

### Prihvatanje

- Izbor svakog foldera prikazuje samo njegove datoteke.
- Podaci dolaze sa backenda; frontend ne održava drugu kopiju probnih podataka.
- Zaustavljanje backenda daje razumljivu grešku u interfejsu.
- Na stranici piše „Demonstracioni prikaz — probni podaci”.
- Koristi se jedan nivo foldera. Nema stvarnih fajlova ni dugmadi za
  otpremanje, brisanje ili preuzimanje.
- Članovi umeju da objasne tok zahteva i odgovora.

## 4. Dokumentovanje odluka i objašnjenje modula

**Nosioci:** oba tima za svoj modul.

Pre povezivanja interfejsa sa serverom upišite primer JSON odgovora svake
operacije. Koristite dogovorena polja i dosledne identifikatore. Oblik tela
odgovora sa greškom dogovorite zajednički.

Dodajte po jedan kratak dokument u `docs/` koji odgovara na pitanja:

- Šta modul trenutno omogućava i kako je organizovan kod?
- Kako izgleda jedan ceo tok podataka?
- Koje odluke smo doneli i zašto?
- Šta je probno ili privremeno?
- Koje je sledeće malo proširenje?

## 5. Provera i predaja

**Nosioci:** svi članovi, uz koordinaciju timova.

- Svaki član preuzima repozitorijum i pokreće aplikaciju lokalno.
- Članovi oba tima međusobno proveravaju module.
- Proverite oba kanala, oba foldera, nepostojeći identifikator i nedostupan backend.
- Dopunite README ako nedostaje korak za pokretanje.
- Predajte male pull requestove sa opisom i načinom provere.
- Pregledane izmene spojite pre naredne sesije.

## Predstavljanje na sledećoj sesiji

Svaki tim ima približno deset minuta za demonstraciju, objašnjenje jednog
toka kroz kod, obrazloženje odluke, problem i rešenje, i predlog sledećeg koraka.
Svaki član je spreman da objasni svoj doprinos.

AI koristite prema [pravilima doprinosa](../CONTRIBUTING.md).
Zabeležite jedan koristan doprinos AI alata i važnu ispravku njegovog predloga,
ako je takve ispravke bilo.
