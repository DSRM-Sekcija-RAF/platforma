# Frontend

Dvoje studenata radi na jednoj veb-aplikaciji za razgovor i materijale. Pre prve podele posla dogovaraju stek. T02 postavlja zajedničku osnovu, a T16a isporučuje izdvojenu logiku prikaza poruka koju je moguće proveriti od prvog dana.

Kriterijumi, sledeći koraci i uvezivanje sa stvarnim API-jem su u [roadmapu](../docs/roadmap-mvp.md). Komande za razvoj, testiranje i izgradnju klijenta stižu uz T02.

Dok test ima samostalnu komandu, u ovaj README pri njegovom spajanju dodaj tu komandu (ili link do uputstva uz test). Kada ga preuzme zajednička komanda, ažuriraj unos.

Okruženje za prvi tiket i nastavak posle spajanja opisani su u [smernicama za lokalni rad](../docs/lokalni-pocetak.md).

## Komande (T02)

Potrebni alati: Node.js ≥ 20 (provereno na v26.14.0) i npm (provereno 12.2.3).
Zahtev je zapisan i u `engines` polju `package.json` — advisory je: npm na
starijem Node-u upozorava, ali ne blokira instalaciju bez `engine-strict`.
Sve komande se pokreću iz direktorijuma `frontend/`:

```sh
npm install     # instalacija zavisnosti — prvi put posle klona
npm test        # svi testovi (Vitest + Testing Library, jednokratan prolaz)
npm run dev     # lokalni razvojni server → http://localhost:5173
npm run build   # provera tipova (tsc -b) + produkcijski build u dist/
```

Provera da sve radi: `npm install && npm test` iz čistog klona prolazi bez
dodatne konfiguracije; `npm run build` proizvodi statički `dist/` koji može
da se posluži iza proxy-ja (§3.2 arhitekture, T26).

## Stek i organizacija

Stek je obrazložen u [dnevniku odluka](../docs/odluke.md), odluka 59:
React + TypeScript, Vite (dev/build), Vitest + React Testing Library (testovi).

| Putanja | Namena |
| --- | --- |
| `src/App.tsx` | početni ekran (naslov, prekidač teme, prekidač jezika); `data-theme` se sinhronizuje na korenom `<html>`-u (odluka 60) |
| `src/settings.ts` | čitanje/upis teme i jezika u `localStorage` (§3.1 — čuva se u pregledaču, ne u bazi) |
| `src/labels.ts` | mini rečnik natpisa sr/en |
| `src/App.module.css` | minimalna vizuelna primena teme — `data-theme` je na `<html>`, pa se atribut u modulu spominje kroz `:global()`; `color-scheme` uvlači scrollbar i native kontrole u temu — odluka 60 u [dnevniku odluka](../docs/odluke.md) |
| `src/global.css` | podrazumevane vrednosti elemenata dokumenta (trenutno samo `body { margin: 0 }`) — bez klasa, da odluka 60 o CSS modulima ostane netaknuta |
| `src/*.test.ts`, `src/*.test.tsx` | testovi stoje uz kod koji proveravaju; `npm test` ih pokreće sve |
| `vitest.setup.ts` | priprema test-okruženja, četiri odgovornosti: (1) jsdom `localStorage` shim (Node ≥ 22 ga senči; jsdom 30), (2) RTL cleanup između testova, (3) **globalni `beforeEach`** koji prazni `localStorage`, (4) isti hook skida `data-theme` sa `<html>` — projektni hook: SVAKI test, uključujući buduće (T16a, T24a), kreće od čistog stanja, jer cleanup demontira komponentu ali ne dira dokument |

`vite.config.ts` uključuje `css: true` za testove i to nije opciono: bez toga
Vitest ne obrađuje CSS module nego vraća proxy koji za bilo koje ime klase daje
istinit string, pa test veze `App.tsx` ↔ `App.module.css` (u S2) tiho postaje
dekoracija — „pojednostavljivanje" te konfiguracije obezvredilo bi test bez
ijednog crvenog signala.

Tema i jezik se čuvaju u pregledaču i preživljavaju ponovno učitavanje;
„reload" u testovima je simuliran remount-om komponente, a pravi reload je
potvrđen ručno u pregledaču nad build-ovanim `dist/` (dokaz uz PR).

Kad T16a stigne na `dev`, njegov samostalni `.test.mjs` test preuzima zajednička
komanda `npm test` (Vitest-ov default include hvata i `.mjs` fajlove); dotle
za njega važi gore navedeni pasus o samostalnim komandama.
