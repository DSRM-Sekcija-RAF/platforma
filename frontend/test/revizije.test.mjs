// T16a · primena revizija poruke na klijentu
// Scenario 1 (iz docs/lokalni-pocetak.md, red F2 · T16a):
// za istu poruku stigne REST snimak sa revision 0, pa WS brisanje sa
// revision 2, pa zakasnela WS izmena sa revision 1 — poruka mora da
// ostane obrisana na reviziji 2. Isti ishod važi i ako potom ponovo
// stigne stari REST snimak (revision 0).
//
// Ugovor revizija: docs/odluke.md (odluka 46) i docs/MVP_arhitektura.md
// §5.9 — klijent primenjuje samo VEĆU reviziju; brisanje je konačno.

import { test } from 'node:test';
import assert from 'node:assert/strict';

import { primiIzmenu, primiNaKanal } from '../src/revizije.mjs';

test('zakasnela izmena ne može da vrati obrisanu poruku, a ponovljeni REST snimak ne menja stanje', () => {
  // Okvir 1: REST snimak — poruka tek poslata, revision = 0
  let poruka = primiIzmenu(undefined, {
    type: 'rest.snapshot',
    message: { id: 'm1', body: 'prvi tekst', deleted: false, revision: 0 },
  });
  assert.equal(poruka.body, 'prvi tekst');
  assert.equal(poruka.revision, 0);
  assert.equal(poruka.deleted, false);

  // Okvir 2: WS brisanje — revision 2 (izmena 1 je negde usput izgubljena)
  poruka = primiIzmenu(poruka, {
    type: 'message.deleted',
    message_id: 'm1',
    revision: 2,
  });
  assert.equal(poruka.deleted, true);
  assert.equal(poruka.revision, 2);

  // Okvir 3: zakasnela WS izmena — revision 1 stiže POSLE brisanja (§5.9, slučaj 3)
  // Server garantuje pošiljku starijeg događaja — klijent ga MORA ignorisati.
  poruka = primiIzmenu(poruka, {
    type: 'message.edited',
    message_id: 'm1',
    body: 'izmenjen tekst',
    revision: 1,
  });
  assert.equal(poruka.deleted, true, 'brisanje je konačno — izmena se ne primenjuje');
  assert.equal(poruka.revision, 2, 'najveća poznata revizija ostaje sačuvana');
  assert.equal(poruka.body, 'prvi tekst', 'tekst obrisane poruke se ne vraća');

  // Okvir 4: ponovo stigne stari REST snimak (revision 0 ≤ 2) — stanje ne sme da promeni
  poruka = primiIzmenu(poruka, {
    type: 'rest.snapshot',
    message: { id: 'm1', body: 'prvi tekst', deleted: false, revision: 0 },
  });
  assert.equal(poruka.deleted, true);
  assert.equal(poruka.revision, 2);
});

// Scenario 2: dve izmene stižu obrnutim redom (§5.9, slučaj 3).
// Novija izmena (revision 2) stigne PRE starije (revision 1) — klijent
// mora da zadrži tekst iz revizije 2 i ignoriše zakasnelu reviziju 1.
test('izmene obrnutim redom: zadržava se tekst najveće revizije', () => {
  let poruka = primiIzmenu(undefined, {
    type: 'rest.snapshot',
    message: { id: 'm1', body: 'cao', deleted: false, revision: 0 },
  });

  // Prvo stigne NOVIJA izmena
  poruka = primiIzmenu(poruka, {
    type: 'message.edited',
    message_id: 'm1',
    body: 'cao, izmena 2',
    revision: 2,
  });
  assert.equal(poruka.body, 'cao, izmena 2');
  assert.equal(poruka.revision, 2);

  // Zatim stigne STARija izmena — mora se ignorisati
  poruka = primiIzmenu(poruka, {
    type: 'message.edited',
    message_id: 'm1',
    body: 'cao, izmena 1',
    revision: 1,
  });
  assert.equal(poruka.body, 'cao, izmena 2', 'starija izmena ne prepisuje noviju');
  assert.equal(poruka.revision, 2);
});

// Scenario 3: registar dostavlja „bar jednom" (§5.9) — isti okvir može
// stići više puta. Ponovljena primena istog okvira ne sme da promeni stanje.
test('ponovljeni isti okvir je idempotentan (stanje ostaje isto)', () => {
  let poruka = primiIzmenu(undefined, {
    type: 'rest.snapshot',
    message: { id: 'm1', body: 'cao', deleted: false, revision: 0 },
  });

  const izmena = { type: 'message.edited', message_id: 'm1', body: 'izmena', revision: 1 };
  poruka = primiIzmenu(poruka, izmena);
  poruka = primiIzmenu(poruka, izmena); // ista revizija: <= poznata → ignoriše
  assert.equal(poruka.body, 'izmena');
  assert.equal(poruka.revision, 1);

  const brisanje = { type: 'message.deleted', message_id: 'm1', revision: 2 };
  poruka = primiIzmenu(poruka, brisanje);
  poruka = primiIzmenu(poruka, brisanje); // ponovljeno brisanje — bez efekta
  assert.equal(poruka.deleted, true);
  assert.equal(poruka.revision, 2);
});

// Scenario 4: duplikat ne dodaje red (T16a). message.posted nosi celu
// poruku sa revision = 0 (§5.9); klijent ignoriše poznat seq (§5.7).
// Ovo radi nad listom poruka kanala, zato koristi primiNaKanal.
test('duplikat message.posted ne dodaje drugi red u kanal', () => {
  const objavljen = {
    type: 'message.posted',
    message: { id: 'm1', seq: 5, body: 'cao', revision: 0 },
  };

  let kanal = primiNaKanal(undefined, objavljen);
  assert.equal(kanal.poruke.length, 1);

  kanal = primiNaKanal(kanal, objavljen); // ista poruka ponovo — bez duplikata
  assert.equal(kanal.poruke.length, 1, 'poznata poruka se ne dodaje ponovo');
  assert.equal(kanal.poruke[0].seq, 5);
});
