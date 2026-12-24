# T16b · Više rupa u istom kanalu (#41)

Klijent ima poruku 1. Dok po događaju 3 traži propuštene poruke, stiže
događaj 63. Prvi odgovor sadrži samo 2 i 3. Poslednja strana sadrži 14–63.
Ako klijent samo sačeka prvi zahtev i učita tu stranu, ostaje bez 4–13.

Svaki kanal ima jednu petlju nadoknade. Kursor pamti dokle je stiglo
čitanje preko REST-a. Cilj pamti dokle treba proveriti poruke. Kad WebSocket
donese 63, sama poruka 63 je već u stanju, pa cilj raste do 62. Kursor
ostaje na 3. Sledeći zahtev koristi `after_seq=3`. Tek po završetku se čita
i poslednja strana radi izmena i brisanja. Spajanje i dalje radi T16a.

U `frontend/` pokrenuti `npm test -- test/nadoknada.test.mjs`. S15 je
pre popravke ostavio deset poruka van istorije. Sada proverava svih 63
brojeva i redosled upita. S16 dodaje skokove tokom osvežavanja poslednje
strane, a S17 prazan odgovor na raniji zahtev. Testovi kontrolišu redosled
odgovora bez vremenskih pretpostavki. Povezivanje sa serverom ostaje za T16.

Nezavisni pregled je dodao dva scenarija. Ako server samo zatraži novu
sinhronizaciju ili se veza obnovi, cilj nije poznat. S18 je u četiri
kombinacije gubio poruke 4–13. Sada sledeći upit čita dalje od poslednjeg
REST kursora, čak i kada je raniji cilj dostignut. S19 je dobijao grešku
pri čitanju uklonjenog kanala. Takav kanal se sada preskače, a ostale
pretplate se obrađuju do kraja.

S20 pokriva i ponovnu sinhronizaciju tokom pune strane od 100 poruka.
U ponovljenom pregledu isti upit za nastavak pokretao se dvaput. Sada
početak svakog GET-a preuzima sve dotadašnje zahteve za osvežavanje,
pa je za nastavak dovoljan jedan poziv sa `after_seq=100`.
