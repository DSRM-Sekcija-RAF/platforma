// T16b · nadoknada propuštenih poruka na klijentu
//
// Ugovor (docs/MVP_arhitektura.md):
//   §7.3 „Nadoknada propuštenog" — klijent pamti poslednji primljen seq po
//     kanalu; posle ponovnog povezivanja, okvira resync ili rupe u seq
//     preuzima nove poruke (after_seq) i ponovo učitava poslednju stranu
//     (limit=50 bez after_seq), koja nosi i izmene i brisanja.
//   §8.3 — WS okviri: subscribed nosi last_seq (cilj nadoknade), resync znači
//     „nadoknadi po seq za sve pretplate".
//   §9.5 — na rupu u seq ide nadoknada after_seq; na 500/503 čitanja se
//     ponavljaju sa rastućim razmakom; dok je ponovni pokušaj u toku ne izdaje
//     se drugi identičan nadoknadni zahtev.
//   §5.7 / §5.9 — ponovljena isporuka je idempotentna; primenjuje se samo
//     VEĆA revizija — delegirano modulu T16a.
//
// SVAKA primena poruke/okvira ide kroz primiIzmenu / primiNaKanal iz T16a
// (frontend/src/revizije.mjs) — ovde se njihova logika ne prepisuje.
//
// Nepromenljivost: poruke i kanali se nikad ne mutiraju — primiNaKanal vraća
// novi kanal ili istu referencu. Objekat `stanje` tretiramo kao registar
// klijenta: kad se kanal promeni, upisuje se nova referenca u stanje.kanali,
// pa pozivalac i dalje čita svoje stanje. Funkcije istovremeno vraćaju
// (češće nepromenjenu) vrednost rezultata radi komponovanja.

import { primiNaKanal } from './revizije.mjs';

const LIMIT_NOVIH = 100; // stranica nove nadoknade, §7.3
const LIMIT_STRANE = 50; // poslednja strana i starija istorija, §7.3

// ── Registar upita u toku (deduplikacija, §9.5) ────────────────────────────
// Prolazno stanje po objektu stanja (WeakMap → ključ → Promise): dok jedna
// nadoknada traje, identičan okidač se pridružuje istom obećanju i NE izdaje
// drugi zahtev. Nije „stalno globalno stanje" — unos nestaje čim nadoknada
// završi, a ključevi žive koliko i samo stanje.
const uTokuPoStanju = new WeakMap();

function mapaUToku(stanje) {
  let mapa = uTokuPoStanju.get(stanje);
  if (!mapa) {
    mapa = new Map();
    uTokuPoStanju.set(stanje, mapa);
  }
  return mapa;
}

// Kao jedna operacija po ključu: ako je već u toku, vrati postojeće obećanje.
function jedanPut(stanje, kljuc, operacija) {
  const mapa = mapaUToku(stanje);
  const aktivna = mapa.get(kljuc);
  if (aktivna) return aktivna;
  const obecanje = (async () => {
    try {
      await operacija();
    } finally {
      mapa.delete(kljuc);
    }
  })();
  mapa.set(kljuc, obecanje);
  return obecanje;
}

// ── Odlaganje (kolaboraciono, bez pravih tajmera) ──────────────────────────
// Test ubacuje lažnu pauzu kroz deps; podrazumevano odlaganje je nulto, pa
// modul nikad ne koristi prave tajmere (pravilo 4).
function podrazumevanaPauza() {
  return Promise.resolve();
}

// Rastući razmak između ponovnih pokušaja (§9.5): 250ms, 500ms, 1000ms…
function razmak(brojNeuspeha) {
  return 250 * 2 ** (brojNeuspeha - 1);
}

// ── Transport sa ponavljanjem na 5xx (§9.5) ────────────────────────────────
// Jedan GET sa ponavljanjem istog zahteva dok odgovor bude 5xx; rastući
// razmak ide kroz injektovanu pauzu. Ostale greške se propagate.
async function getSaPonavljanjem(transport, url, parametri, pauza) {
  let neuspesi = 0;
  for (;;) {
    try {
      return await transport.get(url, parametri);
    } catch (greska) {
      const status = greska && greska.status;
      if (status === undefined || status < 500 || status >= 600) throw greska;
      neuspesi += 1;
      await (pauza ?? podrazumevanaPauza)(razmak(neuspesi));
      // isti zahtev se ponavlja (§9.5)
    }
  }
}

// ── Primenjivanje stranica kroz T16a ───────────────────────────────────────
// REST snimci starih/nedostajućih poruka ulaze kao 'rest.snapshot' okviri;
// primiNaKanal garantuje: bez duplikata po seq (§5.7), samo veća revizija
// (§5.9), brisanje je konačno (§5.9).
function primeniStranu(kanal, poruke) {
  let tekuci = kanal;
  for (const poruka of poruke) {
    tekuci = primiNaKanal(tekuci, { type: 'rest.snapshot', message: poruka });
  }
  return tekuci;
}

// Menja registar samo kad se kanal zaista promenio (čuva referencu inače).
function upisiKanal(stanje, kanalId, noviKanal) {
  if (noviKanal !== stanje.kanali[kanalId]) {
    stanje.kanali[kanalId] = noviKanal;
  }
}

// Najveći seq u kolekciji poruka (strana može biti neuredjena, §7.3).
function maxSeq(poruke) {
  let m = 0;
  for (const p of poruke) if (p.seq > m) m = p.seq;
  return m;
}

// ── Petlja nove nadoknade (§7.3, §9.5) ─────────────────────────────────────
// GET messages?after_seq=<poslednji>&limit=100 dok stranica ne dođe kraća od
// limita, ODNOSNO — kad ciljni last_seq postoji (okvir subscribed, §8.3) —
// dok nadoknada ne dostigne cilj, i preko kratke stranice.
// Petlja vodi SOPSTVENU poziciju od početnog seq-a (odSeq): lastSeq kanala ne
// sme da „pobegne" unapred preko WS poruke većeg seq-a dok nadoknada traje.
// Zaštita: zahtev bez ikakvog pomaka u seq prekida petlju.
async function nadoknadiNove(stanje, kanalId, transport, { cilj, pauza, odSeq } = {}) {
  const url = `/channels/${kanalId}/messages`;
  let pozicija = odSeq !== undefined ? odSeq : (stanje.kanali[kanalId].lastSeq ?? 0);
  for (;;) {
    const odgovor = await getSaPonavljanjem(
      transport,
      url,
      { after_seq: pozicija, limit: LIMIT_NOVIH },
      pauza,
    );
    const strana = odgovor.poruke ?? [];
    const primljeno = maxSeq(strana);
    const pomak = strana.length > 0 && primljeno > pozicija ? primljeno : pozicija;

    if (strana.length > 0) {
      const pre = stanje.kanali[kanalId];
      let noviKanal = primeniStranu(pre, strana);
      if (noviKanal === pre) noviKanal = { ...pre };
      noviKanal = { ...noviKanal, lastSeq: Math.max(pre.lastSeq ?? 0, primljeno) };
      upisiKanal(stanje, kanalId, noviKanal);
    }

    const dostigaoCilj = cilj !== undefined && primljeno >= cilj;
    if (dostigaoCilj) return;
    if (strana.length < LIMIT_NOVIH) {
      if (cilj === undefined) return; // kratka strana → kraj (grana A)
      if (primljeno <= pozicija) return; // bez pomaka ka cilju → kraj (zaštita)
      // grana B (§8.3): kratka strana, ali cilj nije dostignut → nastavi
    }
    pozicija = pomak;
  }
}

// Poslednja strana (§7.3): limit=50 bez after_seq — nosi izmene i brisanja
// nastale dok je veza pala; primena isključivo kroz T16a pravila revizija.
async function ucitajPoslednjuStranu(stanje, kanalId, transport, { pauza } = {}) {
  const odgovor = await getSaPonavljanjem(
    transport,
    `/channels/${kanalId}/messages`,
    { limit: LIMIT_STRANE },
    pauza,
  );
  const noviKanal = primeniStranu(stanje.kanali[kanalId], odgovor.poruke ?? []);
  upisiKanal(stanje, kanalId, noviKanal);
}

// Puna nadoknada jednog kanala: nove poruke + poslednja strana (§7.3, §9.5).
async function nadoknadiKanal(stanje, kanalId, transport, opste = {}) {
  await jedanPut(stanje, `nove:${kanalId}`, () =>
    nadoknadiNove(stanje, kanalId, transport, opste),
  );
  await jedanPut(stanje, `strana:${kanalId}`, () =>
    ucitajPoslednjuStranu(stanje, kanalId, transport, opste),
  );
}

// Ista nadoknada za sve pretplaćene kanale, redosledom pretplata (§9.5).
async function nadoknadiSveKanale(stanje, transport, opste = {}) {
  for (const kanalId of Object.keys(stanje.kanali)) {
    await nadoknadiKanal(stanje, kanalId, transport, opste);
  }
}

// ── Javni interfejs ────────────────────────────────────────────────────────

// Ulazna tačka za WS okvire (§8.3) i REST odgovore nadoknade:
//  - event message.posted: primena kroz T16a; rupa u seq (§9.5) pokreće
//    nadoknadu after_seq za taj kanal;
//  - event message.edited: delegat pravilima revizije iz T16a (§5.9);
//  - subscribed: nadoknada do ciljnog last_seq;
//  - resync: nadoknada za sve pretplate (§8.3).
export async function primiOkvir(stanje, okvir, transport, deps = {}) {
  if (okvir.type === 'resync') {
    await nadoknadiSveKanale(stanje, transport, deps);
    return stanje;
  }

  if (okvir.type === 'subscribed') {
    const kanalId = okvir.channel_id;
    await jedanPut(stanje, `nove:${kanalId}`, () =>
      nadoknadiNove(stanje, kanalId, transport, { ...deps, cilj: okvir.last_seq }),
    );
    return stanje;
  }

  if (okvir.type === 'event') {
    const kanalId = okvir.data && okvir.data.channel_id;

    if (okvir.name === 'message.posted') {
      const seq = okvir.data.seq ?? okvir.data.message.seq;
      const kanal = stanje.kanali[kanalId] ?? { lastSeq: 0, poruke: [], imaJosIstorije: true };
      const staroLastSeq = kanal.lastSeq ?? 0;

      // 1. usvoji pristiglu poruku kroz T16a (idempotentno, §5.7)
      let noviKanal = primiNaKanal(kanal, {
        type: 'message.posted',
        message: okvir.data.message,
      });
      if (noviKanal === kanal) noviKanal = { ...kanal };
      noviKanal = { ...noviKanal, lastSeq: Math.max(staroLastSeq, seq) };
      upisiKanal(stanje, kanalId, noviKanal);

      // 2. rupa u seq (§9.5): propuštene poruke se nadoknađuju after_seq od
      //    poslednjeg seq-a PRE ove poruke (lastSeq je već skočio na seq).
      if (seq > staroLastSeq + 1) {
        await jedanPut(stanje, `nove:${kanalId}`, () =>
          nadoknadiNove(stanje, kanalId, transport, { ...deps, odSeq: staroLastSeq }),
        );
        // §7.3: rupa nosi i poslednju stranu — u njoj stižu izmene i
        // brisanja nastala dok smo preskakali seq. Isti dedupe obrazac kao
        // nadoknadiKanal: jednom tačno jednom, i uz više istovremenih okidača.
        await jedanPut(stanje, `strana:${kanalId}`, () =>
          ucitajPoslednjuStranu(stanje, kanalId, transport, deps),
        );
      }
      return stanje;
    }

    if (okvir.name === 'message.edited') {
      // Izmene se spajaju pravilima revizije iz T16a (§5.9).
      const kanal = stanje.kanali[kanalId];
      if (!kanal) return stanje;
      const noviKanal = primiNaKanal(kanal, {
        type: okvir.name,
        message_id: okvir.data.message_id,
        revision: okvir.data.revision,
        body: okvir.data.body,
      });
      upisiKanal(stanje, kanalId, noviKanal);
      return stanje;
    }

    if (okvir.name === 'message.deleted') {
      // §7.3 (S14): brisanje je konačno, a sadržaj i prilozi se uklanjaju
      // BEZUSLOVNO — klijent ne sme da veruje sadržaju obrisanog snimka.
      // To pravilo T16a primenjuje na snimak/posted putu, pa WS brisanje
      // prevodimo u ekvivalentni deleted-snimak; revizijski filter (samo
      // veća revizija, idempotentnost) ostaje isključivo odluka T16a.
      const kanal = stanje.kanali[kanalId];
      if (!kanal) return stanje;
      const poruka = kanal.poruke.find((p) => p.id === okvir.data.message_id);
      if (!poruka) return stanje;
      const noviKanal = primiNaKanal(kanal, {
        type: 'rest.snapshot',
        message: {
          id: poruka.id,
          seq: poruka.seq,
          deleted: true,
          revision: okvir.data.revision,
          body: '',
          attachments: [],
        },
      });
      upisiKanal(stanje, kanalId, noviKanal);
      return stanje;
    }

    return stanje; // nepoznat događaj — ignoriši
  }

  return stanje; // nepoznata vrsta okvira — ignoriši
}

// Ponovno povezivanje (§9.5/§9.6): ista nadoknada kao resync — za svaku
// pretplatu nove poruke pa poslednja strana.
export async function naPonovnoPovezivanje(stanje, transport, deps = {}) {
  await nadoknadiSveKanale(stanje, transport, deps);
  return stanje;
}

// Starija istorija (§7.3): GET messages?before_seq=<najstariji seq>&limit=50;
// odgovor kraći od limita znači „više nema istorije" (imaJosIstorije: false).
export async function ucitajStarijuIstoriju(stanje, kanalId, transport, deps = {}) {
  const kanal = stanje.kanali[kanalId];
  if (!kanal || kanal.imaJosIstorije === false) return stanje;

  const najstarijiSeq = kanal.poruke.reduce(
    (min, p) => (p.seq < min ? p.seq : min),
    Number.POSITIVE_INFINITY,
  );

  const odgovor = await getSaPonavljanjem(
    transport,
    `/channels/${kanalId}/messages`,
    { before_seq: najstarijiSeq, limit: LIMIT_STRANE },
    deps.pauza,
  );
  const strana = odgovor.poruke ?? [];

  // Dok transport leti, kanal u registru može da se promeni (npr. primilo se
  // brisanje preko WS, S14): stranu primenjujemo na AKTUELNO stanje, ne na
  // kopiju od pre await-a. Ako kanal više ne postoji — registar ostaje kakav jeste.
  const aktuelniKanal = stanje.kanali[kanalId];
  if (!aktuelniKanal) return stanje;

  let noviKanal = primeniStranu(aktuelniKanal, strana);
  if (strana.length < LIMIT_STRANE) {
    if (noviKanal === aktuelniKanal) noviKanal = { ...aktuelniKanal };
    noviKanal = { ...noviKanal, imaJosIstorije: false };
  }
  // najstarijiSeq je svesno računat PRE await-a: on određuje koji deo
  // istorije tražimo (before_seq), a seq-evi u kanalu ne mogu „pobeći"
  // korenovošti od tog zahteva — bezbedno je i tačno.
  upisiKanal(stanje, kanalId, noviKanal);
  return stanje;
}
