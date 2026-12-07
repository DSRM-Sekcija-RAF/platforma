// Node 26 eksperimentalno definiše globalni `localStorage` (vraća undefined bez
// zastavice --localstorage-file), što zaseni jsdom-ovu implementaciju u Vitest-u.
// Ovaj setup vraća pravi jsdom Storage pre izvršavanja testova, tako da
// localStorage radi kao u pregledaču (perzistentan unutar istog test-fajla).
import { JSDOM } from 'jsdom'
import { afterEach, beforeEach } from 'vitest'
import { cleanup } from '@testing-library/react'

// RTL ne registruje automatski cleanup kad Vitest radi bez `globals: true`,
// pa DOM iz prethodnog testa procuri u sledeći. Čistimo eksplicitno posle svakog.
afterEach(() => {
  cleanup()
})

// Hermetičnost (nalaz A1 nezavisnog pregleda): svaki test kreće od praznog
// localStorage, nezavisno od redosleda izvršavanja testova i fajlova.
// Jedna kopija na nivou setup-a za ceo projekat — ranije su postojale tri
// po describe-ovima, pa je S1 prolazio samo zato što je bio prvi u fajlu.
beforeEach(() => {
  localStorage.clear()
  // App postavlja data-theme na <html>, van React korena. RTL cleanup demontira
  // komponentu, ali ne i dokument, pa se atribut resetuje ovde — da tema iz
  // prethodnog testa ne procuri u sledeći (ista hermetičnost kao za localStorage).
  document.documentElement.removeAttribute('data-theme')
})

if (typeof globalThis.localStorage?.getItem !== 'function') {
  // origin jednak default url-u Vitest jsdom okruženja (D2): Storage pripada
  // istom originu kao dokument test-okruženja.
  const dom = new JSDOM('', { url: 'http://localhost:3000/' })

  Object.defineProperty(globalThis, 'localStorage', {
    value: dom.window.localStorage,
    writable: true,
    configurable: true,
  })
}
