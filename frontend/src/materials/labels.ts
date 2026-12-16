import type { Jezik } from '../settings'

type Labels = {
  title: string
  path: string
  root: string
  loading: string
  emptyRoot: string
  emptyFolder: string
  attach: string
  denied: string
  temporary: string
}

export const labels: Record<Jezik, Labels> = {
  sr: {
    title: 'Materijali',
    path: 'Putanja foldera',
    root: 'Koren',
    loading: 'Učitavanje…',
    emptyRoot: 'Nema foldera.',
    emptyFolder: 'Folder je prazan.',
    attach: 'Priloži',
    denied: 'Nemate pristup',
    temporary: 'Privremena greška. Pokušajte ponovo.',
  },
  en: {
    title: 'Materials',
    path: 'Folder path',
    root: 'Root',
    loading: 'Loading…',
    emptyRoot: 'No folders.',
    emptyFolder: 'This folder is empty.',
    attach: 'Attach',
    denied: 'Access denied',
    temporary: 'Temporary error. Please try again.',
  },
}
