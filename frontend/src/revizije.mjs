// T16a · primena revizija poruke na klijentu
//
// Čiste funkcije nad klijentskim stanjem razgovora. Ugovor:
//   docs/odluke.md (odluka 46) i docs/MVP_arhitektura.md §5.9, slučaj 3:
//   - klijent pamti najveću poznatu `revision` i primenjuje samo VEĆU reviziju
//   - brisanje je konačno — izmena obrisane poruke se ne primenjuje
//   - ponovljena isporuka istog okvira ne menja stanje (idempotentnost, §5.7)
//   - duplikat poruke ne dodaje red (klijent ignoriše poznat seq)
//
// Ni jedna funkcija ne menja ulaz: kad je primena potrebna vraća NOVI
// objekat, kad se okvir ignoriše vraća ISTU referencu.

// REST snimak poruke (istorija iz §7.3) i okvir message.posted nose celu
// poruku. WS izmene/brisanja nose samo message_id, revision i promenjena
// polja — spaja ih ista funkcija.
export function primiIzmenu(poruka, okvir) {
  if (okvir.type === 'rest.snapshot' || okvir.type === 'message.posted') {
    const pristigla = okvir.message;
    if (poruka === undefined) {
      // Nova poruka za nas: usvajanje snimka/posted poruke.
      return {
        id: pristigla.id,
        seq: pristigla.seq,
        body: pristigla.body,
        deleted: pristigla.deleted ?? false,
        revision: pristigla.revision ?? 0,
        prilozi: pristigla.attachments ?? [],
      };
    }
    // Poznata poruka: snimak/posted primeniti samo uz veću reviziju.
    const revizija = pristigla.revision ?? 0;
    if (revizija <= poruka.revision) return poruka;
    const obrisana = pristigla.deleted ?? false;
    // Obrisan snimak: §7.3 — sadržaj i prilozi se uklanjaju bezuslovno,
    // klijent ne sme da veruje sadržaju obrisanog snimka.
    return {
      ...poruka,
      body: obrisana ? '' : pristigla.body,
      deleted: obrisana,
      revision: revizija,
      prilozi: obrisana ? [] : (pristigla.attachments ?? []),
    };
  }

  if (okvir.type === 'message.edited') {
    if (poruka === undefined || poruka.id !== okvir.message_id) return poruka;
    if (poruka.deleted) return poruka; // brisanje je konačno
    if (okvir.revision <= poruka.revision) return poruka;
    return { ...poruka, body: okvir.body, revision: okvir.revision };
  }

  if (okvir.type === 'message.deleted') {
    if (poruka === undefined || poruka.id !== okvir.message_id) return poruka;
    if (okvir.revision <= poruka.revision) return poruka;
    return { ...poruka, deleted: true, revision: okvir.revision };
  }

  return poruka; // nepoznata vrsta okvira — ignoriši
}

// Stanje kanala: { poruke: [...] }. Novi okviri za poznatu poruku se
// delegiraju primiIzmenu; nova poruka se dodaje samo jednom (bez duplikata
// po id-ju ni seq-u — klijent ignoriše poznat seq, §5.7).
export function primiNaKanal(kanal, okvir) {
  if (kanal === undefined) kanal = { poruke: [] };

  const id = okvir.message ? okvir.message.id : okvir.message_id;
  const indeks = kanal.poruke.findIndex((p) => p.id === id);

  if (indeks === -1) {
    // Nepoznata poruka: samo snimak ili posted mogu da je uvedu.
    if (okvir.type !== 'rest.snapshot' && okvir.type !== 'message.posted') {
      return kanal;
    }
    const duplikat = kanal.poruke.some(
      (p) => p.seq === (okvir.message.seq ?? okvir.seq)
    );
    if (duplikat) return kanal; // poznat seq — bez novog reda
    const poruka = primiIzmenu(undefined, okvir);
    return { ...kanal, poruke: [...kanal.poruke, poruka] };
  }

  const novaPoruka = primiIzmenu(kanal.poruke[indeks], okvir);
  if (novaPoruka === kanal.poruke[indeks]) return kanal; // bez promene
  const poruke = kanal.poruke.map((p, i) => (i === indeks ? novaPoruka : p));
  return { ...kanal, poruke };
}
