import { describe, expect, it } from 'vitest'
import { sacuvajJezik, sacuvajTemu, ucitajPostavke } from './settings'

// S0 — podrazumevane postavke pri prvoj poseti (prazan localStorage).
// Bez definisanih default-a „preživljavanje reload-a” (S2/S3) nema polaznu tačku.
describe('S0 — postavke pri prvoj poseti', () => {
  it('vraća podrazumevano svetlu temu i srpski jezik', () => {
    const { tema, jezik } = ucitajPostavke()

    expect(tema).toBe('light')
    expect(jezik).toBe('sr')
  })

  it('posle upisa vraća upisane vrednosti (mehanizam perzistencije za S2/S3)', () => {
    sacuvajTemu('dark')
    sacuvajJezik('en')

    const { tema, jezik } = ucitajPostavke()

    expect(tema).toBe('dark')
    expect(jezik).toBe('en')
  })

  // Nalaz D6: oštećen/nepoznat upis u localStorage mora dati isti ispravan
  // rezultat kao prva poseta (normalizacija u settings.ts), bez pucanja.
  it('oštećene vrednosti normalizuje na podrazumevane', () => {
    localStorage.setItem('tema', 'neispravno')
    localStorage.setItem('jezik', 'xx')

    const { tema, jezik } = ucitajPostavke()

    expect(tema).toBe('light')
    expect(jezik).toBe('sr')
  })
})
