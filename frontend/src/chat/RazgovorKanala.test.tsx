import { describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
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
