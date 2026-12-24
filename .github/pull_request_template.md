## Šta je promenjeno i zašto

Tiket → `dev` ili kandidat → `main` · povezani tiketi #…

Nosilac i, za par ili trio, doprinos svakog člana:

## Kako je provereno

Ukratko opiši glavni primer i važnu grešku ako je primenljiva. Poveži dogovorene [razumljive testove](https://github.com/DSRM-Sekcija-RAF/platforma/blob/dev/docs/razumljivi-testovi.md), komande i rezultate iz obima. Za posebnu obaveznu proveru navedi rizik, ko ju je proverio i rezultat ili link na postojeći dokaz.

## Odluke, ograničenja i naredni koraci

## Rad uz AI

Gde je AI pomogao, šta ste proverili i koje ste važne pretpostavke ispravili?

## Provera pre spajanja

- [ ] Ispunjeni su kriterijumi zadatka.
- [ ] Svako za svoj novi test ume da objasni početno stanje, radnju, očekivan ishod i zašto je važan.
- [ ] Ažurirana su uputstva i dogovori, ako je potrebno.
- [ ] Svež LLM agent pregledao je izmenu prema ugovorima. Blokade su rešene. [Dodatne primedbe](https://github.com/DSRM-Sekcija-RAF/platforma/blob/dev/docs/nacin-rada.md#odloženi-nalazi) van obima samo su zabeležene.
- [ ] Svi postojeći automatski testovi projekta prošli su na konačnoj izmeni sa aktuelnom ciljnom granom. Posle poslednje promene bilo koje grane proveren je ceo skup.

Uz PR priloži link ka uspešnom izvršavanju u **Checks** i, ako tiket zahteva dodatnu proveru, njen rezultat za isti SHA. [Spisak provera na razvojnoj grani](https://github.com/DSRM-Sekcija-RAF/platforma/blob/dev/docs/automatske-provere.md).

Za izdanje mentor navodi provereni SHA sa `dev`, scenario demonstracije, ishod svoje provere i SHA ciljnog `main`.
