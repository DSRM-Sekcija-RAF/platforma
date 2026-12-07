import { useLayoutEffect, useState } from 'react'
import {
  sacuvajJezik,
  sacuvajTemu,
  ucitajPostavke,
  type Jezik,
  type Tema,
} from './settings'
import { uzmiNatpise } from './labels'
import styles from './App.module.css'

export default function App() {
  // Lenja inicijalizacija: postavke se čitaju iz localStorage JEDNOM, pri mount-u
  // (jedan state objekat — nalaz D4; default-i su dokazani u S0).
  const [postavke, postaviPostavke] = useState(ucitajPostavke)
  const { tema, jezik } = postavke

  // Svi vidljivi tekstovi dolaze iz rečnika — jezik nije dekoracija,
  // nego stanje koje menja ceo ekran (dokazano u S3).
  const t = uzmiNatpise(jezik)

  // Odluka 60: tema se vizuelno primenjuje preko `data-theme` na korenom
  // elementu dokumenta (<html>) — on je izvan React stabla, pa se atribut
  // sinhronizuje ovde. Tako tema obuhvata ceo dokument, uključujući scrollbar
  // i native kontrole (vidi color-scheme u App.module.css).
  // useLayoutEffect, a ne useEffect: atribut mora biti upisan PRE prvog
  // iscrtavanja, da sačuvana tamna tema ne bi na kratko bljesnula svetlom.
  useLayoutEffect(() => {
    document.documentElement.setAttribute('data-theme', tema)
  }, [tema])

  function promeniTemu() {
    const sledeca: Tema = tema === 'light' ? 'dark' : 'light'
    sacuvajTemu(sledeca) // perzistencija u pregledaču (§3.1) — PRVO upis, pa prikaz
    postaviPostavke((p) => ({ ...p, tema: sledeca }))
  }

  function promeniJezik() {
    const sledeci: Jezik = jezik === 'sr' ? 'en' : 'sr'
    sacuvajJezik(sledeci)
    postaviPostavke((p) => ({ ...p, jezik: sledeci }))
  }

  return (
    <main className={styles.ekran}>
      <h1>{t.naslov}</h1>
      <button type="button" onClick={promeniTemu}>
        {tema === 'light' ? t.tamnaTema : t.svetlaTema}
      </button>
      <button type="button" onClick={promeniJezik}>
        {t.promeniJezik}
      </button>
    </main>
  )
}
