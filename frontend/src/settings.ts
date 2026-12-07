// Podešavanja teme i jezika — čuvaju se u pregledaču (localStorage), ne u bazi.
// Izvor: MVP_arhitektura.md §3.1; T02 (issue #16) „preživljava ponovno učitavanje”.

export type Tema = 'light' | 'dark'
export type Jezik = 'sr' | 'en'

const KLJUC_TEMA = 'tema'
const KLJUC_JEZIK = 'jezik'

export const PODRAZUMEVANA_TEMA: Tema = 'light'
export const PODRAZUMEVANI_JEZIK: Jezik = 'sr'

export function ucitajPostavke(): { tema: Tema; jezik: Jezik } {
  const tema = localStorage.getItem(KLJUC_TEMA)
  const jezik = localStorage.getItem(KLJUC_JEZIK)

  return {
    tema: tema === 'dark' ? 'dark' : PODRAZUMEVANA_TEMA,
    jezik: jezik === 'en' ? 'en' : PODRAZUMEVANI_JEZIK,
  }
}

export function sacuvajTemu(tema: Tema): void {
  localStorage.setItem(KLJUC_TEMA, tema)
}

export function sacuvajJezik(jezik: Jezik): void {
  localStorage.setItem(KLJUC_JEZIK, jezik)
}
