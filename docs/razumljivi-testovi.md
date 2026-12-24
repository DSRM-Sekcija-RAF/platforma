# Kako izabrati razumljive testove

**Za novi rad biraj najmanji skup primera kojim možeš da pokažeš da funkcionalnost radi i da bi primetio važnu grešku.** Ako ne razumeš test koji je napisao agent, traži jednostavniju verziju pre nego što ga prihvatiš.

## Šta se menja od sada

- **Već si izlagao svoj deo?** Taj deo je završen. Nema ponovnog izlaganja, dopune objašnjenja ni naknadnog prepisivanja testova. Ako si pokazao samo deo rada, sledeći put pokazuješ samo preostalo.
- **Testovi su već napisani, a tek treba da izlažeš?** Izaberi iz postojećih testova razumljiv primer koji pokazuje glavni tok i po potrebi primer važne greške. Ne prolazi kroz ceo skup. Nema naknadne izrade plana ili ponavljanja TDD ciklusa.
- **Tiket je u toku?** Nastavi od sledeće izmene. Prethodne provere ostaju u projektu i pokreću se kao i do sada.

## Pre pisanja koda

Sa agentom pročitaj kriterijume tiketa i proveri šta već pokrivaju postojeći testovi. Za preostalo dogovorite primere običnim jezikom. Dovoljna je kratka tabela u postojećem radnom zapisu. Nema dodatnog izveštaja.

Primer za slanje teksta u kanal u kome član ima pravo pisanja, prema [§7.3 i §9.3](MVP_arhitektura.md).

| Početno stanje | Radnja | Očekivani rezultat | Zašto je važno |
|---|---|---|---|
| Kanal je prazan. | Pošaljem „Zdravo”. | U istoriji vidim jednu poruku „Zdravo”. | Mogu da pročitam ono što sam poslao. |
| Kanal je prazan. | Pošaljem zahtev bez teksta i priloga. | Dobijam 422 `message_empty`. Kanal ostaje prazan. | Prazna poruka ne zauzima mesto u razgovoru. |
| Poslao sam „Zdravo”, ali nisam dobio odgovor. | Ponovim zahtev sa istim `client_id`. | Dobijam istu poruku sa istim brojem. U istoriji je i dalje samo jedna. | Ponovni pokušaj ne sme da udvostruči poruku. |

**Kako stati na vreme.** Počni od glavnog uspešnog toka. Dodaj tipičnu grešku kad ima smisla i granicu koja stvarno menja ishod. Često su dovoljna **2–5 scenarija po funkcionalnosti**. Dovoljan je i jedan. Broj je orijentir, bez minimuma ili maksimuma. Računaj stvarno različite situacije, uključujući redove u parametrizovanom testu. Nemoj spajati različite priče u jedan dugačak test.

Za svaki sledeći primer pitaj „Koju konkretnu grešku iz našeg dogovora bi samo ovaj primer otkrio?” Ako odgovor ne postoji, stani. Ne nabrajaj kombinacije svih ulaza, uloga i redosleda. Za nov slučaj van dogovora primeni [pravilo o odloženim nalazima i kritičnom izuzetku](nacin-rada.md#kada-je-tiket-završen).

## Kad agent napiše test

1. Pročitaj naziv i kod. Treba da možeš da pokažeš gde se priprema primer, gde se pokreće radnja i gde se proverava rezultat. Traži konkretne podatke i jednu jasnu svrhu po testu. Više provera istog ishoda je u redu.
2. Svojim rečima odgovori na četiri pitanja iz tabele za svaki novi test koji prihvataš. Pokaži koja bi provera pala kada bi se greška vratila. Dovoljno je da znaš šta zajednička priprema obezbeđuje i kako da pokreneš test.
3. Ako se izgubiš u pomoćnim funkcijama, simulacijama ili tajmerima, traži da agent prvo pojednostavi kod uz isto očekivanje. Zatim traži kratko objašnjenje preostalog nepoznatog koraka na istom primeru. Ako i dalje ne razumeš, pokaži mentoru tačno gde si zastao. Nemoj prihvatiti nejasan test samo zato što prolazi.

## Kada je potrebna složenija provera

Za pravilo koje zavisi samo od ulaza dovoljan je direktan poziv funkcije. Integraciju proveri kada je veza delova predmet zadatka ili jednostavniji test ne može da otkrije konkretnu grešku. Na primer, kod T10b dva zahteva menjaju iste podatke. Slanje jednog pa drugog ne pokazuje šta se dešava kada oba već rade. Zato na stvarnoj bazi kontrolišemo ko prvi završava i proveravamo oba dogovorena ishoda. Agent prvo objašnjava sled događaja, zatim mehanizam kojim ga test postiže. Izbegavaj čekanje nasumičan broj sekundi.

**Obavezne provere izdvoji u planu.** Za pristup tuđim podacima, očuvanje podataka, konkurentne upise i druga obavezna pravila navedi šta može poći po zlu i zašto osnovni primer nije dovoljan. Ako odgovarajući test već postoji, poveži ga i pokreni. Ako nedostaje, nosilac sa mentorom dogovara ko ga preuzima i gde će biti rezultat. Mentor ili iskusniji član može preuzeti tehnički deo. Ako je sama provera cilj tiketa, ostaje u njegovom obimu.

Eventualno izdvajanje posla u poseban tiket zahteva dogovor o odgovornosti i zavisnostima. Obavezni dokaz za trenutni tiket mora postojati pre njegovog spajanja. Ne briši, ne preskači i ne slabi testove zbog broja ili težine. Za svaku izmenu i dalje važi [završna provera celog projekta](../CONTRIBUTING.md#završna-provera-pre-spajanja).

## Na sesiji

Za novi deo pokaži jedan reprezentativan primer od početka do rezultata. Objasni koju grešku otkriva, pokaži odgovarajući deo koda i kako se test pokreće. Po potrebi pokaži i važan neuspešan slučaj. Mentor može da pita „Šta bi ovaj test prijavio da smo sačuvali dve poruke?” Za zajedničke provere dovoljno je objasniti koji rizik pokrivaju i pokazati rezultat. Detalji infrastrukture se objašnjavaju kada su predmet tvog zadatka.

[Promptovi za dogovor, implementaciju i pregled](vodic-za-rad-sa-llm.md)
