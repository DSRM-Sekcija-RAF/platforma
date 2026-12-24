// T16c, stavka 1 — prikaz razgovora kanala (issue #99).
// Minimalna komponenta: prazan kanal ima jasan prikaz, neprazan renderuje
// stavke liste po rastućem seq. Ne menja ulazne podatke i sama ne poziva
// ucitajStarije.
// T16c, stavka 3 — dugme „Učitaj starije”: jedan poziv po pokretanju,
// bez dupliranja dok učitavanje traje (pending stanje), onemogućeno kada
// nema više istorije (imaJosIstorije === false). Poruke i dalje dolaze
// isključivo iz props-a; retry/transport nije posao ove komponente.

import { useState } from 'react'

export interface PorukaKanala {
  id: string
  seq: number
  body: string
  deleted?: boolean
  revision?: number
  prilozi?: unknown[]
}

export interface Kanal {
  poruke: readonly PorukaKanala[]
  imaJosIstorije?: boolean
}

interface Props {
  kanal: Kanal
  ucitajStarije?: () => void | Promise<void>
  // T16c, stavka 4 — opciono stanje veze; status se prikazuje samo kad
  // je prop prosleđen, da raniji testovi ostanu netaknuti.
  veza?: 'povezano' | 'prekinuto' | 'nadoknada'
}

// Tekst statusa po stanju veze — promena statusa ne dira poruke.
const STATUS_VEZE = {
  povezano: 'Veza je uspostavljena.',
  prekinuto: 'Veza je prekinuta.',
  nadoknada: 'Nadoknada je u toku.',
} as const

export default function RazgovorKanala({ kanal, ucitajStarije, veza }: Props) {
  // Kratkoročno stanje dok prosleđena funkcija traje; poruke se ne čuvaju.
  const [ucitavanjeU, setUcitavanjeU] = useState(false)

  // Sortiranje nad kopijom — ulazni niz se nikad ne dira.
  const sortirane = [...kanal.poruke].sort((a, b) => a.seq - b.seq)

  const onemoguceno =
    ucitavanjeU || kanal.imaJosIstorije === false || !ucitajStarije

  const naKlik = () => {
    if (!ucitajStarije || ucitavanjeU || kanal.imaJosIstorije === false) return
    setUcitavanjeU(true)
    const rezultat = ucitajStarije()
    if (rezultat && typeof rezultat.then === 'function') {
      // Obaveštavanje o kraju dolazi tek kad se obećanje reši/odbaci.
      rezultat.then(
        () => setUcitavanjeU(false),
        () => setUcitavanjeU(false),
      )
    } else {
      setUcitavanjeU(false)
    }
  }

  const dugme = (
    <button type="button" disabled={onemoguceno} onClick={naKlik}>
      {ucitavanjeU ? 'Učitavanje…' : 'Učitaj starije'}
    </button>
  )

  const status = veza ? <p role="status">{STATUS_VEZE[veza]}</p> : null

  if (sortirane.length === 0) {
    return <>{status}<p>Još nema poruka.</p></>
  }

  return (
    <div>
      {dugme}
      {status}
      <ul>
        {sortirane.map((p) => (
          <li key={p.id}>{p.deleted ? 'Poruka je obrisana.' : p.body}</li>
        ))}
      </ul>
    </div>
  )
}
