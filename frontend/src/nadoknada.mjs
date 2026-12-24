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

// Samo odgovor na after_seq pomera kursor čitanja. Najveći viđeni WS seq
// može biti daleko ispred njega. Sledeći poziv za isti kanal sme da podigne
// cilj dok GET traje, čak i ako je odgovor već napravljen na serveru.
async function nadoknadiNove(stanje, kanalId, transport, posao, pauza) {
  const url = `/channels/${kanalId}/messages`;
  for (;;) {
    // Ovaj GET pokriva sve dotadašnje zahteve za osvežavanje. Novi resync
    // tokom čekanja traži sledeći GET čak i kad smo dostigli poznati cilj.
    posao.osvezi = false;
    const preZahteva = posao.cilj;
    const odgovor = await getSaPonavljanjem(
      transport, url, { after_seq: posao.pozicija, limit: LIMIT_NOVIH }, pauza,
    );
    const strana = odgovor.poruke ?? [];
    const primljeno = maxSeq(strana);
    const kanal = stanje.kanali[kanalId];
    if (!kanal) return;
    if (strana.length) {
      upisiKanal(stanje, kanalId, {
        ...primeniStranu(kanal, strana),
        lastSeq: Math.max(kanal.lastSeq ?? 0, primljeno),
      });
    }

    const napredak = primljeno > posao.pozicija;
    if (napredak) posao.pozicija = primljeno;
    if (posao.cilj !== undefined && posao.pozicija >= posao.cilj && !posao.doKraja) return;
    if (strana.length < LIMIT_NOVIH && (posao.cilj ?? 0) <= posao.pozicija) return;
    // Prazan odgovor može da prethodi novoj rupi. Bez novog cilja i
    // bez napretka se zaustavljamo da ne ponavljamo isti zahtev zauvek.
    if (!napredak && posao.cilj === preZahteva) return;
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
  if (!stanje.kanali[kanalId]) return;
  const noviKanal = primeniStranu(stanje.kanali[kanalId], odgovor.poruke ?? []);
  upisiKanal(stanje, kanalId, noviKanal);
}

// Jedna petlja po kanalu. Ako stigne nova rupa tokom poslednje strane,
// stari snimak nije dovoljan i treba još jedan prolaz. Okvir subscribed
// sam traži samo nove poruke, do last_seq (§8.3).
function nadoknadiKanal(stanje, kanalId, transport, { odSeq, cilj, pauza, samoNove = false } = {}) {
  if (!stanje.kanali[kanalId]) return;
  const mapa = mapaUToku(stanje);
  const aktivan = mapa.get(kanalId);
  if (aktivan) {
    if (cilj !== undefined && cilj > (aktivan.cilj ?? -1)) {
      aktivan.cilj = cilj;
      aktivan.nove = true;
    }
    if (cilj === undefined) {
      aktivan.osvezi = true;
      aktivan.nove = true;
    }
    if (!samoNove) {
      aktivan.doKraja = true;
      aktivan.poslednja = true;
    }
    return aktivan.obecanje;
  }

  const posao = {
    pozicija: odSeq ?? stanje.kanali[kanalId].lastSeq ?? 0,
    cilj, nove: true, osvezi: false, doKraja: !samoNove, poslednja: !samoNove,
  };
  mapa.set(kanalId, posao);
  posao.obecanje = (async () => {
    try {
      while (stanje.kanali[kanalId] && (posao.nove || posao.poslednja)) {
        if (posao.nove) {
          posao.nove = false;
          await nadoknadiNove(stanje, kanalId, transport, posao, pauza);
          if (posao.cilj !== undefined && posao.pozicija >= posao.cilj) posao.nove = false;
          if (posao.osvezi) posao.nove = true;
        } else {
          posao.poslednja = false;
          await ucitajPoslednjuStranu(stanje, kanalId, transport, { pauza });
        }
      }
    } finally {
      mapa.delete(kanalId);
    }
  })();
  return posao.obecanje;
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
    await nadoknadiKanal(stanje, kanalId, transport, {
      ...deps, cilj: okvir.last_seq, samoNove: true,
    });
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
        // Sama WS poruka je već sačuvana. Nedostaje najviše do seq - 1.
        await nadoknadiKanal(stanje, kanalId, transport, {
          ...deps, odSeq: staroLastSeq, cilj: seq - 1,
        });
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
