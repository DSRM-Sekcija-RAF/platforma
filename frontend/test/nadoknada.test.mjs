// T16b · nadoknada propuštenih poruka na klijentu
//
// Ugovor (docs/MVP_arhitektura.md):
//   §7.3 „Nadoknada propuštenog“ — klijent pamti poslednji primljen seq po
//     kanalu; posle ponovnog povezivanja, okvira resync ili rupe u seq
//     preuzima nove poruke (after_seq) i ponovo učitava poslednju stranu
//     (limit=50 bez after_seq), koja nosi i izmene i brisanja:
//       GET /channels/{c}/messages?after_seq=:s&limit=100
//       GET /channels/{c}/messages?before_seq=:s&limit=50
//       GET /channels/{c}/messages?limit=50
//   §8.3 — WS okviri: server šalje event (name iz §5.7), subscribed nosi
//     last_seq, resync znači „nadoknadi po seq za sve pretplate“.
//   §9.5 — na rupu u seq ide nadoknada after_seq; na 500/503 čitanja se
//     ponavljaju sa rastućim razmakom.
//   §5.7 — ponovljena isporuka je idempotentna; klijent ignoriše poznat seq.
//
// Nadoknadne funkcije MORAJU za svaku primenu poruke da pozivaju
// primiNaKanal iz T16a (frontend/src/revizije.mjs) — testovi proveravaju
// ishod kroz pravila T16a (samo veća revizija, konačno brisanje, bez
// duplikata), a ne dupliranu logiku.
//
// Modul ../src/nadoknada.mjs još NE postoji — ovi testovi su RED i padaju
// na uvozu dok implementacija ne nastane (TDD).

import { test } from 'vitest';
import assert from 'node:assert/strict';

import {
  primiOkvir,
  naPonovnoPovezivanje,
  ucitajStarijuIstoriju,
} from '../src/nadoknada.mjs';

// ── Pomoćne funkcije ───────────────────────────────────────────────────────

// Kontrolisani transport (pravilo 3): zapisuje svaki zahtev redom i vraća
// isključivo programirane odgovore. Skripta je redosledna — neplaniran,
// dodatni zahtev pada kao „Neočekivan zahtev“, čime TAČAN broj poziva
// proverava sam transport.
function napraviTransport(skripta = []) {
  const preostalo = [...skripta];
  const zapis = [];
  return {
    zapis,
    async get(url, parametri = {}) {
      zapis.push({ url, parametri });
      const sledeci = preostalo.shift();
      if (sledeci === undefined) {
        throw new Error(`Neočekivan zahtev: ${url} ${JSON.stringify(parametri)}`);
      }
      if (sledeci.greska) {
        const e = new Error(`HTTP ${sledeci.greska.status}`);
        e.status = sledeci.greska.status;
        throw e;
      }
      return { poruke: sledeci.poruke ?? [] };
    },
  };
}

// Fabrika REST zapisa poruke (istorija iz §7.3 nosi celu poruku).
function restPoruka(id, seq, dodatno = {}) {
  return {
    id,
    seq,
    body: dodatno.body ?? `telo-${seq}`,
    deleted: dodatno.deleted ?? false,
    revision: dodatno.revision ?? 0,
    attachments: dodatno.attachments ?? [],
  };
}

// Stanje po ugovoru testova: { kanali: { [channelId]: { lastSeq, poruke,
// imaJosIstorije } } } — poruke su u lokalnom obliku T16a (primiNaKanal).
function napraviKanal(odSeq, doSeq, dodatno = {}) {
  const poruke = [];
  for (let s = odSeq; s <= doSeq; s++) {
    poruke.push({
      id: `m${s}`,
      seq: s,
      body: `tekst-${s}`,
      deleted: false,
      revision: 0,
      prilozi: [],
    });
  }
  return {
    lastSeq: doSeq,
    poruke,
    imaJosIstorije: dodatno.imaJosIstorije ?? true,
  };
}

function napraviStanje(unosi) {
  const kanali = {};
  for (const [id, kanal] of unosi) kanali[id] = kanal;
  return { kanali };
}

// WS okviri po §8.3: server šalje { type: 'event', name, data }.
function wsPosted(channelId, seq, dodatno = {}) {
  return {
    type: 'event',
    name: 'message.posted',
    data: {
      channel_id: channelId,
      seq,
      message: restPoruka(`m${seq}`, seq, dodatno),
    },
  };
}

function seqeviSortirano(kanal) {
  return kanal.poruke.map((p) => p.seq).sort((a, b) => a - b);
}

// ── S1 · Rupa u seq posle WS-a ─────────────────────────────────────────────
// §7.3 / §9.5: kanal ima seq 1..5; WS posted nosi seq=9 → rupa → zahtev
// after_seq=5&limit=100; strana donosi i duplikat 9 → konačno 1..9, bez
// duplih redova (§5.7), lastSeq=9. Tačno jedan zahtev.
test('S1 · rupa u seq nakon WS događaja pokreće after_seq nadoknadu', async () => {
  const stanje = napraviStanje([['C', napraviKanal(1, 5)]]);
  const transport = napraviTransport([
    { poruke: [restPoruka('m6', 6), restPoruka('m7', 7), restPoruka('m8', 8), restPoruka('m9', 9)] },
    { poruke: [] }, // poslednja strana (limit=50 bez after_seq), bez sadržaja
  ]);

  await primiOkvir(stanje, wsPosted('C', 9), transport);

  assert.deepEqual(transport.zapis, [
    { url: '/channels/C/messages', parametri: { after_seq: 5, limit: 100 } },
    { url: '/channels/C/messages', parametri: { limit: 50 } },
  ], 'tačan skup zahteva: after_seq=5&limit=100, pa poslednja strana');
  const kanal = stanje.kanali.C;
  assert.equal(kanal.poruke.length, 9, 'bez duplih redova (duplikat seq=9)');
  assert.deepEqual(seqeviSortirano(kanal), [1, 2, 3, 4, 5, 6, 7, 8, 9]);
  assert.equal(kanal.lastSeq, 9);
});

// ── S2 · Rupa, poruke stigle pre REST odgovora ─────────────────────────────
// Isto kao S1, ali strana vraća samo 6,7,8; poruka 9 je već primljena kroz
// WS okvir → spajanje preko primiNaKanal (duplikat seq ne dodaje red) daje
// konačno 1..9 bez duplikata.
test('S2 · nadoknada spaja stranu sa WS porukom koja je već stigla', async () => {
  const stanje = napraviStanje([['C', napraviKanal(1, 5)]]);
  const transport = napraviTransport([
    { poruke: [restPoruka('m6', 6), restPoruka('m7', 7), restPoruka('m8', 8)] },
    { poruke: [] }, // poslednja strana (limit=50 bez after_seq), bez sadržaja
  ]);

  await primiOkvir(stanje, wsPosted('C', 9), transport);

  assert.deepEqual(transport.zapis, [
    { url: '/channels/C/messages', parametri: { after_seq: 5, limit: 100 } },
    { url: '/channels/C/messages', parametri: { limit: 50 } },
  ]);
  const kanal = stanje.kanali.C;
  assert.deepEqual(seqeviSortirano(kanal), [1, 2, 3, 4, 5, 6, 7, 8, 9]);
  assert.equal(kanal.poruke.length, 9, 'poruka 9 se ne duplira');
  assert.equal(kanal.lastSeq, 9);
});

// ── S3 · resync okvir ──────────────────────────────────────────────────────
// §8.3 (resync) / §9.5: za SVAKU pretplatu ide after_seq=<lastSeq>&limit=100
// i „poslednja strana“ limit=50 bez after_seq (nosi izmene/brisanja). Kanal B
// vraća prazno → ostaje netaknut. Tačan zapis: 4 zahteva, redom A pa B.
test('S3 · resync okvir pokreće nadoknadu za sve pretplaćene kanale', async () => {
  const stanje = napraviStanje([
    ['A', napraviKanal(1, 12)],
    ['B', napraviKanal(1, 40)],
  ]);
  const transport = napraviTransport([
    { poruke: [restPoruka('mA13', 13)] }, // A: after_seq=12 → jedna nova
    { poruke: [] },                        // A: poslednja strana
    { poruke: [] },                        // B: after_seq=40 → prazno
    { poruke: [] },                        // B: poslednja strana → prazno
  ]);

  await primiOkvir(stanje, { type: 'resync' }, transport);

  assert.deepEqual(transport.zapis, [
    { url: '/channels/A/messages', parametri: { after_seq: 12, limit: 100 } },
    { url: '/channels/A/messages', parametri: { limit: 50 } },
    { url: '/channels/B/messages', parametri: { after_seq: 40, limit: 100 } },
    { url: '/channels/B/messages', parametri: { limit: 50 } },
  ], 'tačan broj, parametri i redosled zahteva');
  assert.equal(stanje.kanali.A.poruke.length, 13);
  assert.equal(stanje.kanali.A.lastSeq, 13);
  assert.equal(stanje.kanali.B.poruke.length, 40, 'B se ne menja na prazan odgovor');
  assert.equal(stanje.kanali.B.lastSeq, 40);
});

// ── S4 · Ponovno povezivanje ───────────────────────────────────────────────
// §7.3 / §9.5 / §9.6: prekid veze → ista očekivanja kao S3; uz to je tokom
// prekida poruka seq=7 izmenjena (rev 2→3) → poslednja strana nosi novu
// reviziju i nadoknada je primenjuje kroz pravilo „samo veća revizija“.
test('S4 · ponovno povezivanje osvežava izmene iz propuštenog perioda', async () => {
  const stanje = napraviStanje([
    ['A', napraviKanal(1, 12)],
    ['B', napraviKanal(1, 40)],
  ]);
  // Poruka 7 u kanalu A ima reviziju 2 (izmenjena ranije).
  stanje.kanali.A.poruke[6] = {
    ...stanje.kanali.A.poruke[6],
    body: 'stari tekst',
    revision: 2,
  };
  const transport = napraviTransport([
    { poruke: [] },                                                      // A: after_seq=12
    { poruke: [restPoruka('m7', 7, { body: 'novi tekst', revision: 3 })] }, // A: poslednja strana
    { poruke: [] },                                                      // B: after_seq=40
    { poruke: [] },                                                      // B: poslednja strana
  ]);

  await naPonovnoPovezivanje(stanje, transport);

  assert.deepEqual(transport.zapis, [
    { url: '/channels/A/messages', parametri: { after_seq: 12, limit: 100 } },
    { url: '/channels/A/messages', parametri: { limit: 50 } },
    { url: '/channels/B/messages', parametri: { after_seq: 40, limit: 100 } },
    { url: '/channels/B/messages', parametri: { limit: 50 } },
  ]);
  const poruka7 = stanje.kanali.A.poruke.find((p) => p.seq === 7);
  assert.equal(poruka7.revision, 3, 'primenjena veća revizija (§5.9)');
  assert.equal(poruka7.body, 'novi tekst');
  assert.equal(stanje.kanali.A.poruke.length, 12, 'izmena ne dodaje red');
  assert.equal(stanje.kanali.B.lastSeq, 40, 'B bez ijednog poziva ostaje isti');
});

// ── S5 · Poslednja strana nosi brisanje ────────────────────────────────────
// §7.3: poslednja strana donosi seq=4 kao deleted:true, revision:5; lokalno
// je ista poruka živa (rev 2, sa tekstom i prilozima) → nadoknada primenjuje
// T16a pravilo: brisanje je konačno, body='' i prilozi=[] bezuslovno.
test('S5 · poslednja strana sa deleted: true gasi sadržaj lokalne poruke', async () => {
  const stanje = napraviStanje([['C', napraviKanal(1, 5)]]);
  stanje.kanali.C.poruke[3] = {
    ...stanje.kanali.C.poruke[3],
    body: 'važan tekst',
    prilozi: [{ id: 'a1' }],
    revision: 2,
  };
  const transport = napraviTransport([
    { poruke: [] },                                                        // after_seq=5
    { poruke: [restPoruka('m4', 4, { deleted: true, revision: 5, body: 'važan tekst' })] },
  ]);

  await naPonovnoPovezivanje(stanje, transport);

  assert.deepEqual(transport.zapis, [
    { url: '/channels/C/messages', parametri: { after_seq: 5, limit: 100 } },
    { url: '/channels/C/messages', parametri: { limit: 50 } },
  ]);
  const poruka4 = stanje.kanali.C.poruke.find((p) => p.seq === 4);
  assert.equal(poruka4.deleted, true);
  assert.equal(poruka4.revision, 5);
  assert.equal(poruka4.body, '', 'sadržaj obrisane poruke se uklanja bezuslovno');
  assert.deepEqual(poruka4.prilozi, [], 'prilozi obrisane poruke se uklanjaju bezuslovno');
  assert.equal(stanje.kanali.C.poruke.length, 5, 'brisanje zadržava seq (§7.3)');
});

// ── S6 · Promenjen redosled u odgovoru ─────────────────────────────────────
// Server ne garantuje redosled unutar strane; strana [8,6,7] se spaja celom,
// a konačni prikaz se posmatra sortiran po seq.
test('S6 · promenjen redosled poruka u strani ne menja konačno stanje', async () => {
  const stanje = napraviStanje([['C', napraviKanal(1, 5)]]);
  const transport = napraviTransport([
    { poruke: [restPoruka('m8', 8), restPoruka('m6', 6), restPoruka('m7', 7)] },
    { poruke: [] }, // poslednja strana (limit=50 bez after_seq), bez sadržaja
  ]);

  await primiOkvir(stanje, wsPosted('C', 8), transport);

  assert.deepEqual(transport.zapis, [
    { url: '/channels/C/messages', parametri: { after_seq: 5, limit: 100 } },
    { url: '/channels/C/messages', parametri: { limit: 50 } },
  ]);
  const kanal = stanje.kanali.C;
  assert.equal(kanal.poruke.length, 8, 'sve tri poruke su usvojene');
  assert.deepEqual(seqeviSortirano(kanal), [1, 2, 3, 4, 5, 6, 7, 8]);
  assert.equal(kanal.lastSeq, 8);
});

// ── S7 · Stari REST snimak stiže POSLE novijeg WS okvira ───────────────────
// §5.9 slučaj 3 / T16a: WS je već primenio rev=5 na poruku X; strana donosi
// istu poruku sa rev=4 → snimak se odbacuje, X zadržava rev=5 i noviji tekst.
test('S7 · stari REST snimak ne prepisuje noviju WS reviziju', async () => {
  const stanje = napraviStanje([['C', napraviKanal(1, 5)]]);
  stanje.kanali.C.poruke[3] = { ...stanje.kanali.C.poruke[3], revision: 2 };

  // Najpre WS izmena rev=5 (delegiranje na T16a pravilo revizije).
  await primiOkvir(stanje, {
    type: 'event',
    name: 'message.edited',
    data: { channel_id: 'C', message_id: 'm4', seq: 4, body: 'rev 5 tekst', revision: 5 },
  }, napraviTransport([]));
  assert.equal(stanje.kanali.C.poruke[3].revision, 5);

  // Zatim resync: poslednja strana donosi ZASTARELI snimak rev=4.
  const transport = napraviTransport([
    { poruke: [] }, // after_seq=5
    { poruke: [restPoruka('m4', 4, { body: 'stari rev 4', revision: 4 })] },
  ]);
  await primiOkvir(stanje, { type: 'resync' }, transport);

  assert.deepEqual(transport.zapis, [
    { url: '/channels/C/messages', parametri: { after_seq: 5, limit: 100 } },
    { url: '/channels/C/messages', parametri: { limit: 50 } },
  ]);
  const poruka = stanje.kanali.C.poruke.find((p) => p.seq === 4);
  assert.equal(poruka.revision, 5, 'stariji snimak se odbacuje (samo VEĆA revizija)');
  assert.equal(poruka.body, 'rev 5 tekst');
});

// ── S8 · Duplikat iste poruke preko oba transporta ─────────────────────────
// §5.7: WS okvir i REST stranica nose identičnu poruku → primena kroz
// primiNaKanal je idempotentna: u stanju ostaje tačno jedna poruka.
test('S8 · ista poruka preko WS-a i REST-a ostaje jedna u stanju', async () => {
  const stanje = napraviStanje([['C', napraviKanal(1, 5)]]);

  await primiOkvir(stanje, wsPosted('C', 6, { body: 'isto telo' }), napraviTransport([]));
  assert.equal(stanje.kanali.C.poruke.length, 6);

  // resync: poslednja strana ponovo nosi ISTU poruku (id m6, seq 6).
  const transport = napraviTransport([
    { poruke: [] }, // after_seq=6
    { poruke: [restPoruka('m6', 6, { body: 'isto telo' })] },
  ]);
  await primiOkvir(stanje, { type: 'resync' }, transport);

  assert.deepEqual(transport.zapis, [
    { url: '/channels/C/messages', parametri: { after_seq: 6, limit: 100 } },
    { url: '/channels/C/messages', parametri: { limit: 50 } },
  ]);
  assert.equal(stanje.kanali.C.poruke.length, 6, 'duplikat ne dodaje red');
  assert.equal(
    stanje.kanali.C.poruke.filter((p) => p.id === 'm6').length,
    1,
    'idempotentno: tačno jedna poruka m6',
  );
  assert.equal(stanje.kanali.C.lastSeq, 6);
});

// ── S9 · Više kanala, rupa samo u jednom ───────────────────────────────────
// §7.3 / §9.5: nadoknada je po kanalu — kanal A bez rupe NE sme da dobije
// ijedan zahtev (eksplicitna provera zapisa transporta).
test('S9 · rupa u jednom kanalu ne dira ostale pretplate', async () => {
  const stanje = napraviStanje([
    ['A', napraviKanal(1, 5)],
    ['B', napraviKanal(1, 20)],
  ]);
  const transport = napraviTransport([
    { poruke: [21, 22, 23, 24, 25].map((s) => restPoruka(`mB${s}`, s)) },
    { poruke: [] }, // poslednja strana (limit=50 bez after_seq), bez sadržaja
  ]);

  await primiOkvir(stanje, {
    type: 'event',
    name: 'message.posted',
    data: { channel_id: 'B', seq: 25, message: restPoruka('mB25', 25) },
  }, transport);

  assert.equal(transport.zapis.length, 2, 'after_seq nadoknada pa poslednja strana');
  assert.equal(transport.zapis[0].url, '/channels/B/messages');
  assert.deepEqual(transport.zapis[0].parametri, { after_seq: 20, limit: 100 });
  assert.equal(transport.zapis[1].url, '/channels/B/messages');
  assert.deepEqual(transport.zapis[1].parametri, { limit: 50 });
  assert.ok(
    transport.zapis.every((z) => !z.url.includes('/channels/A/')),
    'kanal A bez ijednog poziva',
  );
  assert.equal(stanje.kanali.A.poruke.length, 5, 'A netaknut');
  assert.equal(stanje.kanali.A.lastSeq, 5);
  assert.equal(stanje.kanali.B.poruke.length, 25);
  assert.equal(stanje.kanali.B.lastSeq, 25);
});

// ── S10 · Rupa veća od jedne stranice ──────────────────────────────────────
// §7.3: logika vrti after_seq dok stranica ne dođe kraća od limita (grana A).
// Grana B (§8.3): ako je ciljni last_seq poznat iz okvira subscribed, vrti
// dok lastSeq ne dostigne cilj — čak i preko stranice kraće od limita.
test('S10 · nadoknada kroz više stranica: bez cilja staje na kratkoj strani', async () => {
  const stanje = napraviStanje([['C', napraviKanal(1, 5)]]);
  const transport = napraviTransport([
    { poruke: Array.from({ length: 100 }, (_, i) => restPoruka(`m${i + 6}`, i + 6)) },     // 6..105
    { poruke: Array.from({ length: 100 }, (_, i) => restPoruka(`m${i + 106}`, i + 106)) }, // 106..205
    { poruke: Array.from({ length: 50 }, (_, i) => restPoruka(`m${i + 206}`, i + 206)) },  // 206..255 (kratka)
    { poruke: [] }, // poslednja strana (limit=50 bez after_seq), bez sadržaja
  ]);

  await primiOkvir(stanje, wsPosted('C', 255), transport);

  // Progresija after_seq proverava SAMO zahteve koji imaju after_seq — četvrti
  // zahtev je poslednja strana (limit=50 BEZ after_seq) i ne ulazi u progresiju.
  assert.deepEqual(
    transport.zapis
      .filter((z) => z.parametri.after_seq !== undefined)
      .map((z) => z.parametri.after_seq),
    [5, 105, 205],
    'after_seq raste po poslednjem primljenom seq dok strana ne bude kraća od limita',
  );
  assert.equal(transport.zapis.length, 4, 'tri after_seq strane + poslednja strana');
  assert.equal(stanje.kanali.C.poruke.length, 255);
  assert.equal(stanje.kanali.C.lastSeq, 255);
});

test('S10 · nadoknada sa ciljnim last_seq iz subscribed vrti do cilja', async () => {
  const stanje = napraviStanje([['N', { lastSeq: 0, poruke: [], imaJosIstorije: true }]]);
  // Prva strana je NAMERNO kraća od limita (80 < 100), ali cilj 250 nije
  // dostignut — nadoknada MORA da nastavi.
  const transport = napraviTransport([
    { poruke: Array.from({ length: 80 }, (_, i) => restPoruka(`m${i + 1}`, i + 1)) },
    { poruke: Array.from({ length: 100 }, (_, i) => restPoruka(`m${i + 81}`, i + 81)) },
    { poruke: Array.from({ length: 70 }, (_, i) => restPoruka(`m${i + 181}`, i + 181)) },
  ]);

  await primiOkvir(stanje, { type: 'subscribed', channel_id: 'N', last_seq: 250 }, transport);

  assert.deepEqual(
    transport.zapis.map((z) => ({ url: z.url, parametri: z.parametri })),
    [
      { url: '/channels/N/messages', parametri: { after_seq: 0, limit: 100 } },
      { url: '/channels/N/messages', parametri: { after_seq: 80, limit: 100 } },
      { url: '/channels/N/messages', parametri: { after_seq: 180, limit: 100 } },
    ],
    'vrti dok lastSeq ne dostigne ciljni last_seq (§8.3)',
  );
  assert.equal(stanje.kanali.N.lastSeq, 250, 'nadoknada se završava tek na cilju');
  assert.equal(stanje.kanali.N.poruke.length, 250);
});

// ── S11 · Kanal bez ijedne poruke lokalno ──────────────────────────────────
// Nova pretplata (lastSeq=0) → zahtev ide sa after_seq=0 (§7.3).
test('S11 · nova pretplata bez lokalnih poruka šalje after_seq=0', async () => {
  const stanje = napraviStanje([['N', { lastSeq: 0, poruke: [], imaJosIstorije: true }]]);
  const transport = napraviTransport([{ poruke: [] }]);

  await primiOkvir(stanje, { type: 'subscribed', channel_id: 'N', last_seq: 0 }, transport);

  assert.deepEqual(transport.zapis, [
    { url: '/channels/N/messages', parametri: { after_seq: 0, limit: 100 } },
  ], 'zahtev sa after_seq=0 za kanal bez ijedne poruke');
  assert.equal(stanje.kanali.N.lastSeq, 0);
  assert.equal(stanje.kanali.N.poruke.length, 0);
});

// ── S12 · Greška 503 tokom nadoknade ───────────────────────────────────────
// §9.5: na 500/503 čitanja se ponavljaju sa rastućim razmakom (ovde lažna
// pauza, bez pravih tajmera). Isti zahtev se ponavlja do uspeha; dok je
// ponovni u toku klijent NE izdaje drugi identičan nadoknadni zahtev.
test('S12 · greška 503 ponavlja isti zahtev sa rastućim razmakom', async () => {
  const stanje = napraviStanje([['C', napraviKanal(1, 5)]]);
  const koraci = [
    { greska: { status: 503 } },
    { greska: { status: 503 } },
    { poruke: [6, 7, 8, 9].map((s) => restPoruka(`m${s}`, s)) },
    { poruke: [] }, // poslednja strana (limit=50 bez after_seq), bez sadržaja
  ];
  const zapis = [];
  let prviZahtevKrenuo;
  const signal = new Promise((r) => (prviZahtevKrenuo = r));
  const transport = {
    zapis,
    async get(url, parametri = {}) {
      zapis.push({ url, parametri });
      if (zapis.length === 1) prviZahtevKrenuo();
      const korak = koraci.shift();
      if (!korak) throw new Error(`Neočekivan zahtev: ${url}`);
      if (korak.greska) {
        const e = new Error('HTTP 503');
        e.status = 503;
        throw e;
      }
      return { poruke: korak.poruke };
    },
  };
  const cekanja = [];
  const pauza = async (ms) => {
    cekanja.push(ms);
  };

  const p1 = primiOkvir(stanje, wsPosted('C', 9), transport, { pauza });
  await signal; // nadoknada je u toku (prvi zahtev već izdat)
  // Istovremeni drugi okidač za ISTU rupu: ne sme da doda novi zahtev.
  const p2 = primiOkvir(stanje, wsPosted('C', 9), transport, { pauza });
  assert.equal(transport.zapis.length, 1, 'dok je ponovni u toku nema drugog zahteva');
  await Promise.all([p1, p2]);

  // Konkurentni okidač p2 (pružen tokom ponavljanja) NIJE smeo da izda ni
  // dodatni after_seq ni dodatnu poslednju stranu — zapis ispod to potvrđuje:
  // tačno 3 ponavljanja istog after_seq zahteva i tačno jedna poslednja strana.
  assert.deepEqual(
    transport.zapis.map((z) => ({ url: z.url, parametri: z.parametri })),
    [
      { url: '/channels/C/messages', parametri: { after_seq: 5, limit: 100 } },
      { url: '/channels/C/messages', parametri: { after_seq: 5, limit: 100 } },
      { url: '/channels/C/messages', parametri: { after_seq: 5, limit: 100 } },
      { url: '/channels/C/messages', parametri: { limit: 50 } },
    ],
    'isti zahtev se ponavlja do uspeha, pa jedna poslednja strana, bez drugih poziva',
  );
  assert.equal(cekanja.length, 2, 'dva neuspeha → dve pauze');
  assert.ok(cekanja[0] > 0, 'razmak je pozitivan');
  assert.ok(cekanja[1] > cekanja[0], 'razmak raste (§9.5)');
  const kanal = stanje.kanali.C;
  assert.deepEqual(seqeviSortirano(kanal), [1, 2, 3, 4, 5, 6, 7, 8, 9]);
  assert.equal(kanal.poruke.length, 9, 'stanje korektno, bez duplikata');
  assert.equal(kanal.lastSeq, 9);
});

// ── S13 · Učitavanje starije istorije before_seq ───────────────────────────
// §7.3: samostalna funkcija za stariju istoriju: before_seq=<najstariji
// učitani seq>&limit=50; nove poruke se spajaju bez duplikata poznatog seq;
// odgovor kraći od limita znači „više nema istorije“.
test('S13 · učitavanje starije istorije spaja stranu i gasi dalju istoriju', async () => {
  const stanje = napraviStanje([['C', napraviKanal(10, 30)]]);
  const transport = napraviTransport([
    { poruke: [restPoruka('m8', 8), restPoruka('m9', 9), restPoruka('m10', 10)] }, // 10 je duplikat
  ]);

  await ucitajStarijuIstoriju(stanje, 'C', transport);

  assert.deepEqual(transport.zapis, [
    { url: '/channels/C/messages', parametri: { before_seq: 10, limit: 50 } },
  ], 'before_seq je najstariji lokalno učitani seq, limit=50');
  const kanal = stanje.kanali.C;
  assert.equal(kanal.poruke.length, 23, 'spojeno 8..30 bez duplikata seq=10');
  assert.deepEqual(seqeviSortirano(kanal), Array.from({ length: 23 }, (_, i) => i + 8));
  assert.equal(kanal.imaJosIstorije, false, 'odgovor kraći od limita: više nema istorije');
  assert.equal(kanal.lastSeq, 30, 'povlačenje istorije ne dira lastSeq');
});

// ── S14 · Brisanje stiglo dok leti REST istorija ──────────────────────────
// §7.3 / trka WS↔REST: dok ucitajStarijuIstoriju čeka odgovor, WS okvir može
// da primeni brisanje. Primena pristigle istorije MORA da poštuje aktuelno
// stanje kanala (T16a pravila revizija — brisanje je konačno) i ne sme da
// poništi upravo primljeno brisanje.
test('S14 · brisanje primljeno dok leti istorija se ne poništava', async () => {
  const stanje = napraviStanje([['C', napraviKanal(5, 12)]]);
  // Poruka seq=10 je živa i važna (ručna gradnja lokalnog T16a oblika,
  // jer restPoruka fabrika koristi ključ `attachments`, a ne `prilozi`).
  stanje.kanali.C.poruke[5] = {
    ...stanje.kanali.C.poruke[5],
    body: 'važan tekst',
    prilozi: [{ id: 'a1' }],
    revision: 2,
  };

  // Kontrolisani transport: jedan planiran odgovor koji se NE vraća odmah —
  // test ga ručno rešava. Svaki dodatni, neplaniran zahtev pada kao
  // „Neočekivan zahtev“ (isti šablon kao napraviTransport).
  let resiFunkcija = (fn) => (resi = fn); // eslint-disable-line no-unused-vars
  let resi;
  resiFunkcija = (fn) => (resi = fn);
  const zapis = [];
  let prviZahtevKrenuo;
  const signal = new Promise((r) => (prviZahtevKrenuo = r));
  const transport = {
    zapis,
    async get(url, parametri = {}) {
      zapis.push({ url, parametri });
      if (zapis.length === 1) prviZahtevKrenuo();
      if (zapis.length > 1) {
        throw new Error(`Neočekivan zahtev: ${url} ${JSON.stringify(parametri)}`);
      }
      return await new Promise((res) => resiFunkcija(res));
    },
  };

  // (1) Pokreni učitavanje istorije BEZ await — odgovor visi na resi().
  const p = ucitajStarijuIstoriju(stanje, 'C', transport);
  await signal; // prvi zahtev je izdat
  // (2) Zapis mora biti tačno jedan before_seq zahtev.
  assert.deepEqual(zapis, [
    { url: '/channels/C/messages', parametri: { before_seq: 5, limit: 50 } },
  ], 'sam stariji snimak je tražen, odgovor još u letu');

  // (3) Dok istorija leti, WS primi brisanje poruke seq=10 (rev 5 > 2).
  await primiOkvir(stanje, {
    type: 'event',
    name: 'message.deleted',
    data: { channel_id: 'C', message_id: 'm10', revision: 5 },
  }, napraviTransport([]));
  // (4) Brisanje je već primenjeno i bez REST odgovora.
  let poruka10 = stanje.kanali.C.poruke.find((pp) => pp.seq === 10);
  assert.equal(poruka10.deleted, true);
  assert.equal(poruka10.body, '', 'sadržaj obrisan bezuslovno');
  assert.deepEqual(poruka10.prilozi, [], 'prilozi obrisani bezuslovno');

  // (5) Tek SADA se REST odgovor rešava: strana sa porukama seq 3 i 4.
  resi({ poruke: [restPoruka('m3', 3), restPoruka('m4', 4)] });
  await p;

  // Brisanje NIJE poništeno pristiglom istorijom (T16a: konačno, revizija).
  poruka10 = stanje.kanali.C.poruke.find((pp) => pp.seq === 10);
  assert.equal(poruka10.deleted, true, 'brisanje ostaje posle dolaska istorije');
  assert.equal(poruka10.body, '', 'sadržaj ne vaskrsava iz istorije');
  assert.deepEqual(poruka10.prilozi, [], 'prilozi ne vaskrsavaju iz istorije');

  // Istorijske poruke seq 3 i 4 su spojene: 8 lokalnih (5..12) + 2 nove,
  // brisanje zadržava red, bez duplikata.
  assert.equal(stanje.kanali.C.poruke.length, 10, '8 lokalnih + 2 istorijske, bez duplikata');
  assert.deepEqual(seqeviSortirano(stanje.kanali.C), [3, 4, 5, 6, 7, 8, 9, 10, 11, 12]);
  assert.equal(stanje.kanali.C.lastSeq, 12, 'lastSeq ostaje netaknut');
  assert.equal(zapis.length, 1, 'nikakav dodatni zahtev tokom trke');
});

function opseg(od, doSeq) {
  return Array.from({ length: doSeq - od + 1 }, (_, i) => restPoruka('m' + (od + i), od + i));
}

test('S15 · druga rupa tokom prvog GET-a ne sme da ostane iza poslednjih 50 poruka', async () => {
  const stanje = napraviStanje([['C', napraviKanal(1, 1)]]);
  const pozivi = [];
  let pusti;
  const prvi = new Promise(resolve => { pusti = resolve; });
  const transport = {
    get(_url, q) {
      pozivi.push(q);
      if (q.after_seq === 1) return prvi;
      if (q.after_seq === 3) return { poruke: opseg(4, 63) };
      assert.deepEqual(q, { limit: 50 });
      return { poruke: opseg(14, 63) };
    },
  };
  const a = primiOkvir(stanje, wsPosted('C', 3), transport);
  const b = primiOkvir(stanje, wsPosted('C', 63), transport);
  assert.deepEqual(pozivi, [{ after_seq: 1, limit: 100 }]);
  pusti({ poruke: opseg(2, 3) });
  await Promise.all([a, b]);
  assert.deepEqual(seqeviSortirano(stanje.kanali.C), opseg(1, 63).map(p => p.seq));
  assert.deepEqual(pozivi, [
    { after_seq: 1, limit: 100 }, { after_seq: 3, limit: 100 }, { limit: 50 },
  ]);
});

test('S16 · nove rupe tokom poslednje strane traže i svež završni snimak', async () => {
  const stanje = napraviStanje([['C', napraviKanal(1, 1)]]);
  let krenula, pusti;
  const signal = new Promise(resolve => { krenula = resolve; });
  const snimak = new Promise(resolve => { pusti = resolve; });
  const pozivi = [];
  const transport = {
    get(_url, q) {
      pozivi.push(q);
      if (q.after_seq === 1) return { poruke: opseg(2, 3) };
      if (q.after_seq === 3) return { poruke: opseg(4, 70) };
      if (pozivi.length === 2) {
        krenula();
        return snimak;
      }
      return { poruke: [restPoruka('m69', 69, { deleted: true, revision: 2 })] };
    },
  };
  const a = primiOkvir(stanje, wsPosted('C', 3), transport);
  await signal;
  const b = primiOkvir(stanje, wsPosted('C', 63), transport);
  const c = primiOkvir(stanje, wsPosted('C', 70), transport);
  pusti({ poruke: opseg(1, 3) });
  await Promise.all([a, b, c]);
  assert.deepEqual(seqeviSortirano(stanje.kanali.C), opseg(1, 70).map(p => p.seq));
  assert.equal(stanje.kanali.C.poruke.find(p => p.seq === 69).deleted, true);
  assert.deepEqual(pozivi, [
    { after_seq: 1, limit: 100 }, { limit: 50 },
    { after_seq: 3, limit: 100 }, { limit: 50 },
  ]);
});

test('S17 · prazan odgovor starog resync-a ne gubi novi cilj iz WS-a', async () => {
  const stanje = napraviStanje([['C', napraviKanal(1, 1)]]);
  let pusti;
  const stari = new Promise(resolve => { pusti = resolve; });
  const pozivi = [];
  const transport = {
    get(_url, q) {
      pozivi.push(q);
      if (pozivi.length === 1) return stari;
      if (pozivi.length === 2) return { poruke: opseg(2, 63) };
      return { poruke: [] };
    },
  };
  const a = primiOkvir(stanje, { type: 'resync' }, transport);
  const b = primiOkvir(stanje, wsPosted('C', 63), transport);
  pusti({ poruke: [] });
  await Promise.all([a, b]);
  assert.deepEqual(seqeviSortirano(stanje.kanali.C), opseg(1, 63).map(p => p.seq));
  assert.deepEqual(pozivi, [
    { after_seq: 1, limit: 100 }, { after_seq: 1, limit: 100 }, { limit: 50 },
  ]);
});

for (const faza of ['nove', 'poslednja']) {
  for (const okidac of ['resync', 'povezivanje']) {
    test(`S18 · ${okidac} tokom faze ${faza} traži promene i bez poznatog cilja`, async () => {
      const stanje = napraviStanje([['C', napraviKanal(1, 1)]]);
      let krenuo, pusti;
      const signal = new Promise(resolve => { krenuo = resolve; });
      const cekanje = new Promise(resolve => { pusti = resolve; });
      const upiti = [];
      const transport = {
        async get(_url, q) {
          upiti.push(q);
          const red = upiti.length;
          if (red === (faza === 'nove' ? 1 : 2)) {
            krenuo();
            await cekanje;
          }
          if (q.after_seq === 1) return { poruke: opseg(2, 3) };
          if (q.after_seq === 3) return { poruke: opseg(4, 63) };
          return { poruke: opseg(14, 63) };
        },
      };
      const a = primiOkvir(stanje, wsPosted('C', 3), transport);
      await signal;
      const b = okidac === 'resync'
        ? primiOkvir(stanje, { type: 'resync' }, transport)
        : naPonovnoPovezivanje(stanje, transport);
      pusti();
      await Promise.all([a, b]);
      assert.deepEqual(seqeviSortirano(stanje.kanali.C), opseg(1, 63).map(p => p.seq));
      assert.equal(stanje.kanali.C.lastSeq, 63);
      assert.deepEqual(upiti.filter(q => q.after_seq !== undefined).map(q => q.after_seq), [1, 3]);
      assert.deepEqual(upiti.at(-1), { limit: 50 });
    });
  }
}

test('S19 · odjava sa sledećeg kanala ne sprečava nadoknadu ostalih', async () => {
  const stanje = napraviStanje(['A', 'B', 'C'].map(id => [id, napraviKanal(1, 1)]));
  const transport = napraviTransport(Array.from({ length: 4 }, () => ({ poruke: [] })));
  const obrada = naPonovnoPovezivanje(stanje, transport);
  delete stanje.kanali.B;
  await obrada;
  assert.deepEqual(transport.zapis.map(q => q.url), ['A', 'A', 'C', 'C'].map(id => '/channels/' + id + '/messages'));
  assert.equal(stanje.kanali.B, undefined);
});

test('S20 · posle pune strane drugi resync ne udvostručuje upit', async () => {
  const stanje = napraviStanje([['C', napraviKanal(1, 0)]]);
  const transport = napraviTransport([
    { poruke: opseg(1, 100) },
    { poruke: [] },
    { poruke: [] },
  ]);
  await Promise.all([
    primiOkvir(stanje, { type: 'resync' }, transport),
    naPonovnoPovezivanje(stanje, transport),
  ]);
  assert.deepEqual(transport.zapis.map(z => z.parametri), [
    { after_seq: 0, limit: 100 }, { after_seq: 100, limit: 100 }, { limit: 50 },
  ]);
  assert.equal(stanje.kanali.C.lastSeq, 100);
});
