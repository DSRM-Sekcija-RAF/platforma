// T16c, stavka 1 — prikaz razgovora kanala (issue #99).
// Minimalna komponenta: prazan kanal ima jasan prikaz, neprazan renderuje
// stavke liste po rastućem seq. Ne menja ulazne podatke i sama ne poziva
// ucitajStarije.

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
}

interface Props {
  kanal: Kanal
  ucitajStarije?: () => void
}

export default function RazgovorKanala({ kanal }: Props) {
  // Sortiranje nad kopijom — ulazni niz se nikad ne dira.
  const sortirane = [...kanal.poruke].sort((a, b) => a.seq - b.seq)

  if (sortirane.length === 0) {
    return <p>Još nema poruka.</p>
  }

  return (
    <ul>
      {sortirane.map((p) => (
        <li key={p.id}>{p.deleted ? 'Poruka je obrisana.' : p.body}</li>
      ))}
    </ul>
  )
}
