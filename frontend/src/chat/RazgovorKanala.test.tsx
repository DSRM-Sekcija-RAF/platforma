import { describe, expect, it, vi } from 'vitest'
import { act, fireEvent, render, screen } from '@testing-library/react'
import RazgovorKanala from './RazgovorKanala'
// @ts-expect-error — T16a modul je čist .mjs bez tipova; vitest ga učitava direktno
import { primiNaKanal } from '../revizije.mjs'

// Pomoćna: pravi okvir message.posted za zadati seq i tekst.
function posted(seq: number, body: string) {
  return {
    type: 'message.posted',
    message: { id: `m${seq}`, seq, body },
  }
}

// S1 — prazan kanal: jasna poruka „Još nema poruka.”, lista bez redova i
// komponenta sama ne poziva učitavanje starije istorije (issue #99, stavka 1).
describe('S1 — prazan kanal', () => {
  it('prikazuje „Još nema poruka.” i nema redova poruka', () => {
    const ucitajStarije = vi.fn()

    render(<RazgovorKanala kanal={{ poruke: [] }} ucitajStarije={ucitajStarije} />)

    expect(screen.queryByText('Još nema poruka.')).not.toBeNull()
    expect(screen.queryAllByRole('listitem')).toHaveLength(0)
    expect(ucitajStarije).not.toHaveBeenCalled()
  })
})

// S2 — redosled i duplikati: stanje napravljeno ISKLJUČIVO kroz T16a
// primiNaKanal, isporukom seq 1, pa 3, pa 2, pa ponovo 3. Prikaz mora dati
// tačno tri reda po rastućem seq-u (1, 2, 3) — duplikat ne dodaje red.
describe('S2 — redosled i duplikati', () => {
  it('prikazuje tri reda po rastućem seq posle isporuke 1, 3, 2, 3', () => {
    let kanal = { poruke: [] }
    kanal = primiNaKanal(kanal, posted(1, 'tekst poruke 1'))
    kanal = primiNaKanal(kanal, posted(3, 'tekst poruke 3'))
    kanal = primiNaKanal(kanal, posted(2, 'tekst poruke 2'))
    kanal = primiNaKanal(kanal, posted(3, 'tekst poruke 3'))

    render(<RazgovorKanala kanal={kanal} ucitajStarije={vi.fn()} />)

    const redovi = screen.getAllByRole('listitem')
    expect(redovi).toHaveLength(3)
    expect(redovi[0].textContent).toContain('tekst poruke 1')
    expect(redovi[1].textContent).toContain('tekst poruke 2')
    expect(redovi[2].textContent).toContain('tekst poruke 3')
  })
})

// S11 — bez mutacije ulaza: ulazni kanal, niz poruka i svaka poruka su duboko
// zamrznuti. Render ne sme da promeni redosled niza ni da upiše polja u ulaz.
describe('S11 — bez mutacije ulaza', () => {
  it('render ne menja originalni niz ni objekte poruka', () => {
    const p3 = { id: 'm3', seq: 3, body: 'tekst poruke 3', deleted: false, revision: 0, prilozi: [] }
    const p1 = { id: 'm1', seq: 1, body: 'tekst poruke 1', deleted: false, revision: 0, prilozi: [] }
    const p2 = { id: 'm2', seq: 2, body: 'tekst poruke 2', deleted: false, revision: 0, prilozi: [] }
    // Namerno NEsortiran ulaz: prikaz sortira nad kopijom, nikad nad ulazom.
    const poruke = Object.freeze([p3, p1, p2])
    const kanal = Object.freeze({ poruke })
    Object.freeze(p1)
    Object.freeze(p2)
    Object.freeze(p3)

    render(<RazgovorKanala kanal={kanal} ucitajStarije={vi.fn()} />)

    // Ako bi komponenta sortirala ulazni niz, ovo bi bacilo TypeError
    // (strict mode) ili promenilo redosled — obe varijante padaju test.
    expect(poruke.map((p) => p.seq)).toEqual([3, 1, 2])
    expect(p1).toEqual({
      id: 'm1', seq: 1, body: 'tekst poruke 1',
      deleted: false, revision: 0, prilozi: [],
    })

    const redovi = screen.getAllByRole('listitem')
    expect(redovi).toHaveLength(3)
    expect(redovi[0].textContent).toContain('tekst poruke 1')
  })
})

// S3/S4 — obrisana poruka ostaje vidljiv red „Poruka je obrisana.”; stari
// tekst i stari prilozi se nikad ne vraćaju (issue #99, stavka 2).
// Stanje se gradi ISKLJUČIVO kroz T16a primiNaKanal:
//   1. rest.snapshot uvodi m2 (rev 0) sa starim tekstom i prilogom;
//   2. snimak brisanja rev 2 koji i dalje NOSI stari tekst/prilog — po §7.3
//      klijent ne sme da veruje sadržaju obrisanog snimka;
//   3. zakasnela message.edited rev 1 sa starim tekstom — ignoriše se;
//   4. stariji rest.snapshot rev 0 sa starim tekstom/prilogom — ignoriše se.
const STARI_TEKST = 'stara poruka koja ne sme da se vrati'
const STARI_PRILOG = 'materijal-koji-ne-sme-da-se-vidi.pdf'

function snimakM2(revision: number, deleted: boolean) {
  return {
    type: 'rest.snapshot',
    message: {
      id: 'm2',
      seq: 2,
      revision,
      deleted,
      body: STARI_TEKST,
      attachments: [{ name: STARI_PRILOG }],
    },
  }
}

describe('S3/S4 — obrisana poruka bez teksta i priloga', () => {
  it('ostaje jedan red „Poruka je obrisana.”, bez starog teksta i priloga', () => {
    // primiNaKanal dolazi iz čistog .mjs modula (bez tipova) — kanal je any.
    let kanal = primiNaKanal({ poruke: [] }, snimakM2(0, false)) // uvođenje
    kanal = primiNaKanal(kanal, snimakM2(2, true))           // brisanje rev 2
    kanal = primiNaKanal(kanal, {                             // zakasnela izmena
      type: 'message.edited', message_id: 'm2', revision: 1, body: STARI_TEKST,
    })
    kanal = primiNaKanal(kanal, snimakM2(0, false))          // stariji snimak

    render(<RazgovorKanala kanal={kanal} ucitajStarije={vi.fn()} />)

    const redovi = screen.getAllByRole('listitem')
    expect(redovi).toHaveLength(1)
    expect(screen.queryByText('Poruka je obrisana.')).not.toBeNull()
    expect(screen.queryByText(STARI_TEKST)).toBeNull()
    expect(screen.queryByText(STARI_PRILOG)).toBeNull()
  })
})

// S5–S8 — „Učitaj starije”: jedan poziv po kliku, bez dupliranja dok
// učitavanje traje, starije poruke iznad postojećih, bez dugmeta kad nema
// više istorije (issue #99, stavka 3).
// ucitajStarije je kontrolisana funkcija iz testa — NE zove stvarni REST.

// Pomoćna: kanal sa porukama seq 10 i 11 izgrađen kroz T16a primiNaKanal.
function kanal1011(dodatnaPolja: Record<string, unknown> = {}) {
  let kanal = { poruke: [], ...dodatnaPolja }
  kanal = primiNaKanal(kanal, posted(10, 'tekst poruke 10'))
  kanal = primiNaKanal(kanal, posted(11, 'tekst poruke 11'))
  return { ...kanal, ...dodatnaPolja }
}

// S5 — klik na „Učitaj starije” poziva prosleđenu funkciju tačno jednom.
describe('S5 — klik pokreće jedno učitavanje', () => {
  it('klik na „Učitaj starije” poziva ucitajStarije tačno jednom', () => {
    const ucitajStarije = vi.fn().mockResolvedValue(undefined)

    render(
      <RazgovorKanala kanal={kanal1011({ imaJosIstorije: true })} ucitajStarije={ucitajStarije} />,
    )

    fireEvent.click(screen.getByRole('button', { name: 'Učitaj starije' }))

    expect(ucitajStarije).toHaveBeenCalledTimes(1)
  })
})

// S6 — dok je obećanje učitavanja nerešeno, drugi klik ne duplira poziv;
// dugme je onemogućeno i prikazuje stanje učitavanja. Posle rešavanja
// obećanja dugme se vraća na „Učitaj starije”.
describe('S6 — bez duplog učitavanja dok traje poziv', () => {
  it('dugme je onemogućeno tokom učitavanja i drugi klik ne dodaje poziv', async () => {
    let resi: (v: undefined) => void = () => {}
    const obecanje = new Promise<undefined>((r) => { resi = r })
    const ucitajStarije = vi.fn().mockReturnValue(obecanje)

    render(
      <RazgovorKanala kanal={kanal1011({ imaJosIstorije: true })} ucitajStarije={ucitajStarije} />,
    )

    fireEvent.click(screen.getByRole('button', { name: 'Učitaj starije' }))
    expect(ucitajStarije).toHaveBeenCalledTimes(1)

    // Dok obećanje nije rešeno: stanje učitavanja, dugme onemogućeno.
    const uTokom = await screen.findByRole('button', { name: 'Učitavanje…' })
    expect(uTokom).toHaveProperty('disabled', true)

    fireEvent.click(uTokom)
    expect(ucitajStarije).toHaveBeenCalledTimes(1)

    // Posle rešavanja obećanja dugme se vraća u normalu.
    await act(async () => { resi(undefined) })
    const ponovo = await screen.findByRole('button', { name: 'Učitaj starije' })
    expect(ponovo).toHaveProperty('disabled', false)
    expect(ucitajStarije).toHaveBeenCalledTimes(1)
  })
})

// S7 — posle ažuriranog stanja starije poruke se pojavljuju iznad
// postojećih, bez duplikata (redosled 8, 9, 10, 11).
describe('S7 — starije poruke iznad postojećih', () => {
  it('posle učitavanja vidljiv redosled je 8, 9, 10, 11 bez duplikata', async () => {
    const ucitajStarije = vi.fn().mockResolvedValue(undefined)
    const pocetni = kanal1011({ imaJosIstorije: true })

    const { rerender } = render(
      <RazgovorKanala kanal={pocetni} ucitajStarije={ucitajStarije} />,
    )

    fireEvent.click(screen.getByRole('button', { name: 'Učitaj starije' }))
    await act(async () => {})

    // Novo stanje kanala: starije seq 8 i 9 uz postojeće 10 i 11.
    let azuriran = { poruke: [], imaJosIstorije: true }
    azuriran = primiNaKanal(azuriran, posted(8, 'tekst poruke 8'))
    azuriran = primiNaKanal(azuriran, posted(9, 'tekst poruke 9'))
    azuriran = primiNaKanal(azuriran, posted(10, 'tekst poruke 10'))
    azuriran = primiNaKanal(azuriran, posted(11, 'tekst poruke 11'))

    rerender(<RazgovorKanala kanal={azuriran} ucitajStarije={ucitajStarije} />)

    const redovi = screen.getAllByRole('listitem')
    expect(redovi).toHaveLength(4)
    expect(redovi[0].textContent).toContain('tekst poruke 8')
    expect(redovi[1].textContent).toContain('tekst poruke 9')
    expect(redovi[2].textContent).toContain('tekst poruke 10')
    expect(redovi[3].textContent).toContain('tekst poruke 11')
  })
})

// S8 — kada imaJosIstorije === false, novo učitavanje nije dostupno:
// dugme postoji ali je onemogućeno, a pokušaj klika ne poziva funkciju.
describe('S8 — bez dostupnog učitavanja kad nema istorije', () => {
  it('dugme je onemogućeno i klik ne poziva ucitajStarije', () => {
    const ucitajStarije = vi.fn().mockResolvedValue(undefined)

    render(
      <RazgovorKanala kanal={kanal1011({ imaJosIstorije: false })} ucitajStarije={ucitajStarije} />,
    )

    const dugme = screen.getByRole('button', { name: 'Učitaj starije' })
    expect(dugme).toHaveProperty('disabled', true)

    fireEvent.click(dugme)
    expect(ucitajStarije).not.toHaveBeenCalled()
  })
})

// S9/S10 — stanje veze: pri prekidu poruke ostaju vidljive; prikaz razlikuje
// povezano/prekinuto/nadoknadu; po povratku bez duplikata (issue #99, stavka 4).
// Komponenta dobija opcioni prop `veza`: 'povezano' | 'prekinuto' | 'nadoknada'.
// Status je semantički dostupan preko uloge `status`.

// Pomoćna: kanal sa porukama seq 1, 2, 3 izgrađen kroz T16a primiNaKanal.
function kanal123() {
  let kanal = { poruke: [] }
  kanal = primiNaKanal(kanal, posted(1, 'tekst poruke 1'))
  kanal = primiNaKanal(kanal, posted(2, 'tekst poruke 2'))
  kanal = primiNaKanal(kanal, posted(3, 'tekst poruke 3'))
  return kanal
}

// Pomoćna: render sa veza prop-om. Prop `veza` još ne postoji u tipu komponente
// (RED faza), pa se prosleđuje van provere tipova — semantički ugovor je isti.
function renderSaVezom(kanal: unknown, veza: string) {
  const props: any = { kanal, ucitajStarije: vi.fn(), veza }
  return render(<RazgovorKanala {...props} />)
}

// S9 — pri prekidu veze postojeće poruke ostaju vidljive; status pokazuje
// „Veza je prekinuta.”; lista se ne resetuje.
describe('S9 — prekid veze ne uklanja poruke', () => {
  it('posle prekida sve tri poruke ostaju vidljive uz status „Veza je prekinuta.”', () => {
    const kanal = kanal123()

    const { rerender } = renderSaVezom(kanal, 'povezano')
    expect(screen.getByRole('status')).toHaveProperty('textContent', 'Veza je uspostavljena.')

    const props: any = { kanal, ucitajStarije: vi.fn(), veza: 'prekinuto' }
    rerender(<RazgovorKanala {...props} />)

    // Status pokazuje prekid.
    expect(screen.getByRole('status')).toHaveProperty('textContent', 'Veza je prekinuta.')

    // Sve tri poruke ostaju — lista se ne resetuje.
    const redovi = screen.getAllByRole('listitem')
    expect(redovi).toHaveLength(3)
    expect(redovi[0].textContent).toContain('tekst poruke 1')
    expect(redovi[1].textContent).toContain('tekst poruke 2')
    expect(redovi[2].textContent).toContain('tekst poruke 3')
    expect(screen.queryByText('Još nema poruka.')).toBeNull()
  })
})

// S10 — prikaz razlikuje sva tri stanja veze; po povratku veze prikazuje
// ažurirano stanje (nova seq 4) bez duplikata (ponovljena seq 3 ne dodaje red);
// poruke ne nestaju ni u jednom trenutku smene statusa.
describe('S10 — smena stanja veze i povratak bez duplikata', () => {
  it('statusi se smenjuju, a po povratku redovi su 1, 2, 3, 4 bez petog reda', () => {
    const kanal = kanal123()

    const { rerender } = renderSaVezom(kanal, 'povezano')
    expect(screen.getByRole('status')).toHaveProperty('textContent', 'Veza je uspostavljena.')
    expect(screen.getAllByRole('listitem')).toHaveLength(3)

    const rerenderSa = (k: unknown, veza: string) => {
      const props: any = { kanal: k, ucitajStarije: vi.fn(), veza }
      rerender(<RazgovorKanala {...props} />)
    }

    rerenderSa(kanal, 'prekinuto')
    expect(screen.getByRole('status')).toHaveProperty('textContent', 'Veza je prekinuta.')
    expect(screen.getAllByRole('listitem')).toHaveLength(3)

    rerenderSa(kanal, 'nadoknada')
    expect(screen.getByRole('status')).toHaveProperty('textContent', 'Nadoknada je u toku.')
    expect(screen.getAllByRole('listitem')).toHaveLength(3)

    // Povratak veze uz ažurirano stanje: nova seq 4 i ponovljena stara seq 3.
    let azuriran = primiNaKanal(kanal, posted(4, 'tekst poruke 4'))
    azuriran = primiNaKanal(azuriran, posted(3, 'tekst poruke 3')) // duplikat starog

    rerenderSa(azuriran, 'povezano')
    expect(screen.getByRole('status')).toHaveProperty('textContent', 'Veza je uspostavljena.')

    const redovi = screen.getAllByRole('listitem')
    expect(redovi).toHaveLength(4) // ponovljena seq 3 ne sme napraviti peti red
    expect(redovi[0].textContent).toContain('tekst poruke 1')
    expect(redovi[1].textContent).toContain('tekst poruke 2')
    expect(redovi[2].textContent).toContain('tekst poruke 3')
    expect(redovi[3].textContent).toContain('tekst poruke 4')
  })
})

it('S12 — i prazan kanal pokazuje prekid, nadoknadu i povratak veze', () => {
  const kanal = { poruke: [] }
  const { rerender } = render(<RazgovorKanala kanal={kanal} />)
  expect(screen.queryByRole('status')).toBeNull()

  for (const [veza, tekst] of [
    ['prekinuto', 'Veza je prekinuta.'],
    ['nadoknada', 'Nadoknada je u toku.'],
    ['povezano', 'Veza je uspostavljena.'],
  ] as const) {
    rerender(<RazgovorKanala kanal={kanal} veza={veza} />)
    expect(screen.getByRole('status').textContent).toBe(tekst)
    expect(screen.getByText('Još nema poruka.')).toBeTruthy()
    expect(screen.queryByRole('button')).toBeNull()
  }
})
