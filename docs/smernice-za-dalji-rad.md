# DSRM sekcija — kako nastavljamo rad na tiketima

Ćao svima,

Na osnovu dosadašnjeg rada i vaših izlaganja na sekciji, odlučio sam da napravimo nekoliko izmena u načinu rada na projektu.

Primetio sam da nam se često dešava da rešavanjem jednog problema otkrijemo još nekoliko, a rešavanjem svakog od njih još poneki. Tako se na istom zadatku zadržimo mnogo duže nego što smo planirali.

Druga stvar koju sam primetio jeste da LLM agenti često generišu veliki broj vrlo detaljnih testova. Ponekad vam je potrebno više vremena da razumete te testove nego samu implementaciju. Zbog toga se dešava da prihvatite i testove koje ne razumete u potpunosti.

Evo kako ćemo ubuduće pristupati ovim problemima.

## 1. Kako da znate kada je zadatak završen

Pre početka implementacije dogovorite sa agentom koje konkretne slučajeve obrađujete i šta treba da bude ispunjeno da biste zadatak smatrali završenim.

Ako tokom implementacije ili pregleda agent otkrije dodatni slučaj koji izlazi iz dogovorenog obima, **zabeležite ga i nastavite sa radom**. Nema potrebe da ga dalje istražujete, pišete testove za njega ili odmah menjate kod.

Dovoljna je kratka napomena u opisu PR-a ili u komentaru na postojećem PR-u ili tiketu. Koristite sledeći oblik zapisa.

> Odloženi nalaz · [deo aplikacije] · [kada se javlja] · [šta korisnik primeti] · [zašto osnovni tok ostaje upotrebljiv]

Ako je neko već zabeležio isti slučaj, dovoljan je link do tog zapisa. Detalje i linkove za pregled ranijih beleški pronaći ćete u odeljku [Odloženi nalazi](https://github.com/DSRM-Sekcija-RAF/platforma/blob/dev/docs/nacin-rada.md#odloženi-nalazi).

**Izuzetak su problemi koji ozbiljno ugrožavaju osnovno funkcionisanje aplikacije**, poput nepovratnog gubitka podataka ili mogućnosti da neko menja podatke na tuđem nalogu. U tim situacijama zaustavite spajanje i javite mi se.

Sasvim je u redu da aplikacija u ovoj fazi razvoja ne pokriva svaki zamislivi slučaj. Odloženim nalazima možemo da se vratimo mnogo kasnije, ako zajedno procenimo da za tim postoji potreba.

## 2. Manje testova koje je lakše razumeti

Nastavljamo da radimo po principima TDD-a. Pre nego što agent počne da piše testove, dogovorite sa njim nekoliko konkretnih primera opisanih običnim jezikom.

Za jednu funkcionalnost često će biti dovoljno **2–5 scenarija**. To je samo orijentir. Nekad je dovoljan i jedan, a nekad je opravdano imati više.

Krenite od uobičajenog uspešnog slučaja. Dodajte tipičnu grešku ako je primenljiva i neku važnu granicu koja menja ishod. Ako agent predloži još jedan test, pitajte ga koju bi konkretnu grešku taj test otkrio, a da je ostali već ne otkrivaju.

Za svaki novi test koji prihvatite treba da umete svojim rečima da odgovorite na četiri pitanja.

- Kakvo je početno stanje?
- Koja radnja se izvršava?
- Koji rezultat očekujemo?
- Zašto je ta provera važna i koju grešku može da otkrije?

Recimo da ste poslali poruku, ali je veza prekinuta pre nego što ste dobili odgovor. Ponovite slanje sa istim identifikatorom poruke. U istoriji treba da se vidi samo jedna poruka. Već iz tog kratkog opisa jasno je šta proveravate i kako biste prepoznali grešku.

**Ako ne razumete test koji je agent napisao, prvo tražite da ga pojednostavi.** Zatim tražite da vam na istom primeru ukratko objasni deo koji vam je još nejasan. Ako i dalje imate poteškoća, slobodno mi se obratite.

Složenije provere će ponekad biti neophodne, posebno kada više zahteva istovremeno menja iste podatke ili kada proveravamo prava pristupa. Takve provere ćemo izdvojiti i po potrebi zajedno dogovoriti ko će ih preuzeti.

## 3. Šta pokazujete na izlaganju

**Sve što ste već izlagali smatra se završenim. Niko neće morati ponovo da izlaže svoj rad.** Ako ste pokazali samo deo zadatka, sledeći put pokazujete samo ono što je preostalo.

Ako ste nešto već implementirali, ali još niste izlagali, izaberite reprezentativan primer iz postojećih testova. Po potrebi pokažite i jedan važan neuspešan slučaj. Nema potrebe da prolazimo kroz svaki pojedinačni test.

Na izlaganju pokažite kako funkcionalnost radi, gde je to ponašanje implementirano i kako pokrećete test. Objasnite koju bi grešku test otkrio i zašto ste doneli ključne odluke u implementaciji.

## 4. Kako da nastavite sa radom

Ažurirao sam dokumentaciju, uputstva i promptove za LLM agente, kao i opise preostalih MVP tiketa na GitHubu.

1. Otvorite svoj tiket na [tabli zadataka](https://github.com/orgs/DSRM-Sekcija-RAF/projects/1) ili u [spisku tiketa](https://github.com/DSRM-Sekcija-RAF/platforma/issues). Pogledajte ažuriran opis i pročitajte smernice sa grane `dev` navedene ispod.
2. Ako nastavljate već započet razgovor sa agentom, naglasite mu da ponovo pročita ažurirani tiket i smernice pre sledeće izmene.
3. Nastavite tamo gde ste stali. Nova pravila primenjujte od sledeće izmene na svom tiketu.

**Uputstva za dalji rad**

- [Kako izabrati razumljive testove](https://github.com/DSRM-Sekcija-RAF/platforma/blob/dev/docs/razumljivi-testovi.md)
- [Vodič za rad sa LLM agentima i primeri promptova](https://github.com/DSRM-Sekcija-RAF/platforma/blob/dev/docs/vodic-za-rad-sa-llm.md)
- [Način rada sekcije i kriterijumi za završetak tiketa](https://github.com/DSRM-Sekcija-RAF/platforma/blob/dev/docs/nacin-rada.md)
- [Pregled tiketa i njihovih zavisnosti](https://github.com/DSRM-Sekcija-RAF/platforma/blob/dev/docs/roadmap-mvp.md)
- [Priprema grane i predaja PR-a](https://github.com/DSRM-Sekcija-RAF/platforma/blob/dev/CONTRIBUTING.md)

Nema potrebe da se vraćate na stare testove, brišete ih, prepravljate ili naknadno dopunjavate beleške. I dalje važi pravilo da svi postojeći automatski testovi moraju da prođu pre spajanja.

---

Želim da napravimo funkcionalnu aplikaciju koju ćemo zaista moći da koristimo i da kroz taj proces što više naučite.

Mnogo mi je draže da imate nekoliko dobro odabranih testova koje potpuno razumete i umete da objasnite nego nekoliko desetina za koje jedino znate da prolaze. Važno mi je i da svako od vas ima priliku da završi svoj zadatak, pređe na sledeći i upozna se sa različitim delovima projekta.
