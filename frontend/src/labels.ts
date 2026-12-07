import type { Jezik } from './settings'

// Mini rečnik sr/en — dogovor F1/F2 za T02 (bez i18n biblioteke: tiket traži
// „minimalan stek”, a dva jezika ne opravdavaju react-i18next).
// Struktura ključ→{sr,en} se 1-na-1 preslikava u resurse i18n biblioteke
// ako tim posle MVP-a odluči da proširi jezičku podršku.
export type Natpisi = {
  naslov: string
  tamnaTema: string
  svetlaTema: string
  promeniJezik: string
}

// Record<Jezik, Natpisi> garantuje na nivou kompajliranja da SVAKI jezik ima
// SVE ključeve — nedostajući prevod je greška pri kompilaciji, ne u runtime-u.
export const NATPISI: Record<Jezik, Natpisi> = {
  sr: {
    naslov: 'Platforma DSRM sekcije',
    tamnaTema: 'Tamna tema',
    svetlaTema: 'Svetla tema',
    promeniJezik: 'English',
  },
  en: {
    naslov: 'DSRM Section Platform',
    tamnaTema: 'Dark theme',
    svetlaTema: 'Light theme',
    promeniJezik: 'Srpski',
  },
}

export function uzmiNatpise(jezik: Jezik): Natpisi {
  return NATPISI[jezik]
}
