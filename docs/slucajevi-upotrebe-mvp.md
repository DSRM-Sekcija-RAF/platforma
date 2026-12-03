# Slučajevi upotrebe MVP platforme

Dokument prikazuje ko koristi platformu i koje ciljeve korisnici ostvaruju
pri pristupanju zajednici, komunikaciji u kanalima i deljenju materijala.
Rađeno je po [zadatku „Od slučajeva upotrebe do skice interfejsa"](zadatak-slucajevi-upotrebe-mvp.md),
a prema obimu MVP-a iz [arhitekture, §0.2](MVP_arhitektura.md#02-obim-mvp-a).

## Aktori

**Korisnik** je prijavljen korisnik platforme, osoba sa nalogom. Ostale uloge
se ne odnose na nalog, nego na članstvo u jednoj konkretnoj zajednici: isti
korisnik može biti Član u jednoj i Administrator u drugoj zajednici.

| Aktor | Ko je |
|---|---|
| **Posetilac** | osoba bez naloga koja je došla na stranicu platforme |
| **Korisnik** | prijavljen korisnik; sesije su odvojene po uređaju |
| **Član** | korisnik pridružen zajednici; jednim nalogom je član više zajednica |
| **Administrator** | član sa upravljačkim dozvolama u zajednici |
| **Vlasnik** | član koji je stvorio zajednicu; ne može da je napusti niti da mu se oduzme uloga |
| **Skladište fajlova** | spoljni sistem koji čuva sadržaj fajlova; pregledač mu pristupa direktno, bez prolaska kroz aplikaciju |

Uloge nasleđuju jedna drugu: Vlasnik sve što može Administrator, Administrator
sve što može Član, a Član sve što može Korisnik.

## Dijagram slučajeva upotrebe

![Dijagram slučajeva upotrebe MVP platforme](slike/slucajevi-upotrebe-mvp.png)

Napomene uz dijagram:

1. **Dodela uloga i uklanjanje članova:** samo Vlasnik dodeljuje i oduzima
   ulogu Administratora, a Administrator ne može ukloniti Vlasnika ni drugog
   Administratora.
2. **Prilaganje materijala** proširuje («extend») slanje poruke: poruci se
   opciono prilaže postojeći materijal zajednice koji pošiljalac sme da vidi.
   To je veza između razgovora i materijala, jedan od ciljeva MVP-a.
3. **Brisanje zajednice** je trajno, uz potvrdu, i moguće je samo za Vlasnika.

## Skice interfejsa: „Otpremanje fajla"

Za prikaz kroz skice interfejsa izabran je slučaj **Otpremanje fajla** iz
grupe Deljenje materijala. Skice pokazuju uobičajen tok i jednu situaciju
čekanja i jednu situaciju neuspeha.

![Skice interfejsa: Otpremanje fajla](slike/skica-otpremanje-fajla.png)

**Normalni tok (koraci 1, 2 i 3):**

1. Korisnik pokušava da otpremi fajl: prevlači „predavanje-05.pdf" u folder
   zajednice (zona „Pusti fajl ovde").
2. Prenos napreduje; korisnik to vidi po traci napretka sa procentima.
   Bajtovi idu direktno u skladište fajlova, bez prolaska kroz aplikaciju.
3. Ishod: fajl je u folderu sa oznakom ✓ i sa oznakom da je dostupan za
   prilog uz poruku.

**Situacija čekanja (korak 4):** prenos je završen, ali server još proverava
sadržaj (heš i veličinu). Korisnik vidi stanje „obrađuje se..." i zna da ne
mora ništa da radi. Materijal u tom trenutku nije dostupan za prilog, a
završetak stiže sam, u realnom vremenu, bez osvežavanja stranice.
Ako potvrda preko WebSocket-a izostane ili se veza prekine, interfejs
periodično proverava status otpremanja preko API-ja do konačnog ishoda.
Uspeh prikazuje tek kada server potvrdi da je obrada završena, a u slučaju
neuspeha prikazuje odgovarajuću poruku.

**Situacija neuspeha (korak 5):** fajl je veći od dozvoljenog maksimuma, pa
prenos nije ni počeo (greška 413). Korisnik dobija jasnu poruku šta nije
uspelo i zašto. Dugme „Pokušaj ponovo" sa skice ponovo otvara izbor fajla,
da korisnik izabere drugi ili umanjeni fajl; ne pokreće automatski ponovno
slanje istog prevelikog fajla.

**Otvoreno pitanje:** tačna granica maksimalne veličine fajla je konfiguracija
koju treba uskladiti; označeno je na skici. Pitanja otvorena za usaglašavanje
prate [uputstvo za usaglašavanje dokumentacije](usaglasavanje-dokumentacije-mvp.md).
