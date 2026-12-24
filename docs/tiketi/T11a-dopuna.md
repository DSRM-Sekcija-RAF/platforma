# T11a · Zakasneli odgovori (#29)

Zahtev za kreiranje zajednice krene dok je prijavljena Ana. Dok čeka odgovor,
Ana se odjavi i prijavi se Boris. Kad stigne odgovor da je Anin token istekao,
ponavljanje sa Borisovim tokenom napravilo bi zajednicu na pogrešnom nalogu.

Jedan klijent prati jednu aktivnu sesiju. Prijava i odjava menjaju njen identitet,
a obnova samo menja token unutar iste sesije. Zahtev posle svakog čekanja proverava
da li je njegova sesija i dalje aktivna. Stari odgovor dobija lokalni ishod
`sesija_promenjena`. Klijent ne prikazuje tuđe podatke, ne ponavlja zahtev i ne
odjavljuje novog korisnika. Ovo je oznaka klijenta, bez izmene REST ugovora.
Ako se preklapaju dve prijave, važi poslednji započeti pokušaj.

Iz `frontend/` pokrenuti `npm test -- src/auth`. Testovi sami određuju kada
odgovor stiže. Pre ispravke S11–S13 su u šest slučajeva pokazali ponovljen upis,
povratak starih podataka, odjavu B ili deljenje obnove između sesija. S14 proverava
redosled prijava. S1 i S9 i dalje traže samo jednu obnovu unutar iste sesije.

Pri integraciji T11b/T11 koristiti jedan klijent za životni vek prikaza i
ignorisati ishod zastarelog zahteva. Posebno proveriti stvarni HTTP transport
i promene kolačića u pregledaču. Klijentska provera ne poništava već prihvaćen
upis na serveru.

Nezavisni pregled je otkrio i uski razmak između odbijene obnove i odjave.
S15 je pre ispravke brojao dve obnove. Odbijena obnova sada odmah odjavi
sesiju dok je obećanje još zajedničko. S15 očekuje jednu obnovu i jednu odjavu.
