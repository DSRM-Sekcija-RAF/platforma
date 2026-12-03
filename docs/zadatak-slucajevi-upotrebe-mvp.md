# Od slučajeva upotrebe do skice interfejsa

**Rok za otvaranje PR-a je najkasnije dva dana pre naredne sesije, do kraja dana.**

## Zadatak

1. Napravite jedan pregledni UML dijagram slučajeva upotrebe za MVP platforme. Prikažite ko koristi platformu i koje ciljeve korisnici mogu da ostvare pri pristupanju zajednici, komunikaciji u kanalima i deljenju materijala. Izdvojite najvažnije slučajeve tako da kolega koji se tek upoznaje sa projektom može da razume čemu platforma služi.
2. Izaberite jedan slučaj sa dijagrama i prikažite ga kroz jednostavne skice interfejsa. Obuhvatite uobičajen tok i jednu situaciju u kojoj korisnik mora da sačeka ili radnja ne uspe. Iz skica treba da bude jasno šta korisnik pokušava da uradi, po čemu vidi ishod i šta može da uradi dalje.

Za obim MVP-a pogledajte odeljak 0.2 [arhitekture](MVP_arhitektura.md), a za izabrani slučaj i odeljke koji opisuju njegovo ponašanje. Ako tok zavisi od [odluke koja je još otvorena](usaglasavanje-dokumentacije-mvp.md), dovoljno je da uz skicu označite otvoreno pitanje.

## Predlog za rad sa LLM-om

Možete koristiti LLM da istražite različita tumačenja korisničkog cilja ili da preispitate svoj nacrt. Na primer, gde bi neko ko prvi put koristi platformu mogao pogrešno da zaključi da je radnja završena? Procenite predloge prema dokumentaciji i onome što korisnik zaista vidi na ekranu.

## Predaja

Otvorite jedan PR ka grani `main`. Dijagram i skice prikažite u zasebnom dokumentu `docs/slucajevi-upotrebe-mvp.md`. Ako koristite slike, priložite ih u istom PR-u i povežite sa dokumentom tako da se vide pri pregledu na GitHub-u.

U odeljak „Odakle početi” u korenom README-u dodajte samo jedan link ka tom dokumentu. Otvaranjem PR-a zadatak je predat. Mentor će naknadno pregledati i spojiti PR i odlučiti koje delove treba uključiti u arhitekturnu dokumentaciju.
