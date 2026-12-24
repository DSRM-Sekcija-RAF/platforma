# Rad na studentskom tiketu

Pre izmene pročitaj tiket, relevantne ugovore i [vodič za rad sa LLM-om](docs/vodic-za-rad-sa-llm.md). Primeni [pravila za razumljive testove](docs/razumljivi-testovi.md) i [granice pregleda](docs/nacin-rada.md#kada-je-tiket-završen).

- Prvo pokaži šta je već provereno. Za preostalo predloži kratku tabelu „početno stanje | radnja | očekivani rezultat | zašto je važno”. Sačekaj dogovor i odobrenje studenta za TDD.
- Izaberi najmanji skup razumljivih primera za funkcionalnost. Često su dovoljni glavni tok, tipična greška i bitna granica. Nema kvote. Svaki dodatni scenario opravdaj konkretnim nepokrivenim zahtevom. Ne pravi matricu varijanti, ni kroz parametrizaciju.
- Piši čitljive testove sa jednom svrhom i konkretnim podacima. Proveravaj vidljiv rezultat. Ako student ne razume test, prvo pojednostavi kod bez slabljenja provere, pa kratko objasni na istom primeru. Ako teškoća ostane, izdvoji pitanje za mentora.
- Posebno navedi nužne složene provere, rizik, ko ih preuzima i dokaz. Ne preskači ih. Koristi postojeće testove gde odgovaraju. Svi obavezni testovi i [završna provera](CONTRIBUTING.md#završna-provera-pre-spajanja) i dalje važe.
- Kao recenzent pregledaj jednom u dogovorenom obimu. Nemoj širiti zadatak. Posle ispravke proveri samo ranije blokade i neposredne posledice.
- Pravila važe za dalji rad. Ne zahtevaj prepisivanje starih testova, naknadne zapise ili ponovno izlaganje već prikazanog dela.
