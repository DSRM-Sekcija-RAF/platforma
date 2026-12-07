import { describe, expect, it } from 'vitest'
import { fireEvent, render, screen } from '@testing-library/react'
import App from './App'
import styles from './App.module.css'

// S1 — „Iz čistog klona test pokreće početni ekran” (issue #16, Ishod i provere).
// Dokaz: početni ekran se renderuje i prikazuje naslov aplikacije.
describe('S1 — početni ekran', () => {
  it('renderuje naslov aplikacije', () => {
    render(<App />)

    const naslov = screen.getByRole('heading', { level: 1 })
    expect(naslov.textContent).toBe('Platforma DSRM sekcije')
  })
})

// S2 — „Promena teme ... preživljava ponovno učitavanje u istom pregledaču”
// (issue #16) + §3.1 „Tema (svetla/tamna) ... se čuva u pregledaču”.
// Reload je u jsdom-u simuliran remount-om: unmount + novi render koji čita
// localStorage od nule — kao što pravi pregledač pri F5 ponovo učitava stranicu.
describe('S2 — tema preživljava ponovno učitavanje', () => {
  // data-theme je na korenom elementu dokumenta <html> (odluka 60 — „root
  // element"), van React stabla: test ga čita sa document.documentElement,
  // a vitest.setup.ts ga resetuje između testova (cleanup ne dira dokument).
  it('prva poseta: koreni element dokumenta ima podrazumevano svetlu temu', () => {
    render(<App />)

    expect(document.documentElement.getAttribute('data-theme')).toBe('light')
  })

  it('klik na prekidač menja temu u tamnu i upisuje je u localStorage', () => {
    render(<App />)

    fireEvent.click(screen.getByRole('button', { name: 'Tamna tema' }))

    expect(document.documentElement.getAttribute('data-theme')).toBe('dark')
    expect(localStorage.getItem('tema')).toBe('dark')
  })

  it('posle simuliranog reload-a tema ostaje tamna', () => {
    const { unmount } = render(<App />)

    fireEvent.click(screen.getByRole('button', { name: 'Tamna tema' }))
    unmount()
    render(<App />) // „reload”: nova instansa ekrana čita sačuvano stanje

    expect(document.documentElement.getAttribute('data-theme')).toBe('dark')
  })

  // R1 (3. krug): veza App.tsx ↔ App.module.css. Sa css:true Vitest stvarno
  // obrađuje CSS modul, pa styles.ekran postoji SAMO ako .ekran postoji u CSS-u.
  it('root element nosi klasu iz CSS modula (veza App.tsx ↔ App.module.css)', () => {
    render(<App />)

    const koren = screen.getByRole('main')
    expect(koren.className).not.toBe('')
    expect(koren.className).toContain(styles.ekran)
  })
})

// S3 — „Promena ... jezika preživljava ponovno učitavanje u istom pregledaču”
// (issue #16) + §3.1 „... i jezik se čuvaju u pregledaču”.
// Jezik mora VIDLJIVO da menja natpise, inače test ne bi merio ništa.
describe('S3 — jezik preživljava ponovno učitavanje', () => {
  it('prva poseta: natpisi su na srpskom, prekidač nudi engleski', () => {
    render(<App />)

    expect(screen.getByRole('heading', { level: 1 }).textContent).toBe('Platforma DSRM sekcije')
    expect(screen.queryByRole('button', { name: 'Tamna tema' })).not.toBeNull()
    expect(screen.queryByRole('button', { name: 'English' })).not.toBeNull()
  })

  it('klik na jezički prekidač menja natpise u engleske i upisuje jezik', () => {
    render(<App />)

    fireEvent.click(screen.getByRole('button', { name: 'English' }))

    expect(screen.getByRole('heading', { level: 1 }).textContent).toBe('DSRM Section Platform')
    expect(screen.queryByRole('button', { name: 'Dark theme' })).not.toBeNull()
    expect(screen.queryByRole('button', { name: 'Srpski' })).not.toBeNull()
    expect(localStorage.getItem('jezik')).toBe('en')
  })

  it('posle simuliranog reload-a jezik ostaje engleski', () => {
    const { unmount } = render(<App />)

    fireEvent.click(screen.getByRole('button', { name: 'English' }))
    unmount()
    render(<App />) // „reload”

    expect(screen.getByRole('heading', { level: 1 }).textContent).toBe('DSRM Section Platform')
  })
})

// S5 — tema i jezik su nezavisni u istoj sesiji (nalaz N1, 2. krug pregleda).
// Tiket #16: „Promena teme i jezika preživljava ponovno učitavanje” — promena
// JEDNE postavke ne sme pokvariti DRUGU ni pre reload-a. Štiti spread `...p`
// u handlerima (nosiv od D4: dva useState spojena u jedan objekat postavki).
// S4 je provera komandom npm run build, nema describe blok; vidi tabelu
// scenarija u radnom zapisu.
describe('S5 — tema i jezik su nezavisni u istoj sesiji', () => {
  it('promena teme NE vraća jezik na srpski', () => {
    render(<App />)

    fireEvent.click(screen.getByRole('button', { name: 'English' }))
    expect(screen.getByRole('heading', { level: 1 }).textContent).toBe('DSRM Section Platform')

    fireEvent.click(screen.getByRole('button', { name: 'Dark theme' }))

    expect(document.documentElement.getAttribute('data-theme')).toBe('dark')
    expect(screen.getByRole('heading', { level: 1 }).textContent).toBe('DSRM Section Platform')
    expect(localStorage.getItem('jezik')).toBe('en')
  })

  it('promena jezika NE vraća temu na svetlu', () => {
    render(<App />)

    fireEvent.click(screen.getByRole('button', { name: 'Tamna tema' }))
    expect(document.documentElement.getAttribute('data-theme')).toBe('dark')

    fireEvent.click(screen.getByRole('button', { name: 'English' }))

    expect(document.documentElement.getAttribute('data-theme')).toBe('dark')
    expect(screen.getByRole('heading', { level: 1 }).textContent).toBe('DSRM Section Platform')
  })
})
