import { describe, it, expect } from 'vitest'
import type { Odgovor, StanjeSesije, Transport, Zahtev } from './sesija'
import { napraviKlijent } from './sesija'

// Testni transport (T11a: „Testni transport ostaje u testovima")
// kontrolisani HTTP odgovori; beleži SVAKI poziv, pa testovi dokazuju i
// ŠTA NIJE pozvano (npr. refresh pri invalid_credentials, S4;
// refresh pri token_invalid, S6).

function transportSa(handler: (z: Zahtev) => Promise<Odgovor> | Odgovor) {
  const pozivi: Zahtev[] = []
  const transport: Transport = (z) => {
    pozivi.push({ ...z })
    return Promise.resolve(handler(z))
  }
  return { transport, pozivi }
}

// Drži obnovu otvorenom dok test ne pusti — za S1, gde oba zahteva moraju
// stići DOK obnova traje (istovremeno, pre isteka čekanja).
function otvorenaObnova() {
  let pusti!: (o: Odgovor) => void
  const obnova = new Promise<Odgovor>((res) => { pusti = res })
  return { pusti, obnova }
}

const ulogovano = (): StanjeSesije => ({ accessToken: 'STARI' })

const brojPozivaNa = (pozivi: Zahtev[], putanja: string) =>
  pozivi.filter((z) => z.putanja === putanja).length

describe('T11a · obnova sesije u klijentu', () => {
  // S0 — osnova za ostale scenarije.
  it('S0: uspešna prijava čuva access token iz tela odgovora', async () => {
    const { transport } = transportSa(() => ({ status: 200, telo: { access_token: 'NOVI' } }))
    const stanje: StanjeSesije = { accessToken: null }
    const k = napraviKlijent({ transport, stanje, naOdjava: () => {} })

    const ishod = await k.prijavi('a@b.rs', 'lozinka-123')

    expect(ishod).toEqual({ ok: true })
    expect(stanje.accessToken).toBe('NOVI')
  })

  // S1 — issue: „Test sa kontrolisanim HTTP odgovorima pokreće dva zahteva
  // sa isteklim tokenom. Oba nastavljaju posle jedne obnove."
  it('S1: dva istovremena zahteva → jedna obnova → oba ponovljena i uspešna', async () => {
    const { pusti, obnova } = otvorenaObnova()
    const { transport, pozivi } = transportSa((z) => {
      if (z.putanja === '/auth/refresh') return obnova
      if (z.token === 'NOVI') return { status: 200, telo: { ok: true } }
      return { status: 401, greska: 'token_expired' }
    })
    const stanje = ulogovano()
    const k = napraviKlijent({ transport, stanje, naOdjava: () => {} })

    const p1 = k.zahtevaj('GET', '/guilds')
    const p2 = k.zahtevaj('GET', '/channels')

    // Oba zahteva moraju stići pre obnove; obnova još traje.
    await Promise.resolve()
    expect(brojPozivaNa(pozivi, '/guilds')).toBe(1)
    expect(brojPozivaNa(pozivi, '/channels')).toBe(1)

    pusti({ status: 200, telo: { access_token: 'NOVI' } })

    const [r1, r2] = await Promise.all([p1, p2])
    expect(r1).toEqual({ ok: true, telo: { ok: true } })
    expect(r2).toEqual({ ok: true, telo: { ok: true } })

    // Jedna obnova za oba (serijska obnova), oba zahteva ponovljena po jednom.
    expect(brojPozivaNa(pozivi, '/auth/refresh')).toBe(1)
    expect(brojPozivaNa(pozivi, '/guilds')).toBe(2)
    expect(brojPozivaNa(pozivi, '/channels')).toBe(2)
    expect(stanje.accessToken).toBe('NOVI')
  })

  // S2 — issue: „Posle token_revoked klijent čisti stanje i vraća ekran za prijavu."
  // Putanja kroz obnovu: refresh odbijen → sesija mrtva.
  it('S2: obnova odbijena sa token_revoked → stanje se briše, poziva se ekran prijave', async () => {
    const { transport } = transportSa((z) => {
      if (z.putanja === '/auth/refresh') return { status: 401, greska: 'token_revoked' }
      return { status: 401, greska: 'token_expired' }
    })
    const stanje = ulogovano()
    let odjava = 0
    const k = napraviKlijent({ transport, stanje, naOdjava: () => { odjava++ } })

    const r = await k.zahtevaj('GET', '/guilds')

    expect(r.ok).toBe(false)
    expect(stanje.accessToken).toBeNull()
    expect(odjava).toBe(1)
  })

  // S3 — isti kriterijum kroz zaštićen zahtev (sesija opozvana „u letu").
  it('S3: token_revoked na zaštićenom zahtevu → čišćenje i prijava, bez pokušaja obnove', async () => {
    const { transport, pozivi } = transportSa(() => ({ status: 401, greska: 'token_revoked' }))
    const stanje = ulogovano()
    let odjava = 0
    const k = napraviKlijent({ transport, stanje, naOdjava: () => { odjava++ } })

    const r = await k.zahtevaj('GET', '/guilds')

    expect(r.ok).toBe(false)
    expect(stanje.accessToken).toBeNull()
    expect(odjava).toBe(1)
    expect(brojPozivaNa(pozivi, '/auth/refresh')).toBe(0)
  })

  // S4 — issue: „Pri invalid_credentials prikazati generičku grešku i ne slati refresh."
  it('S4: invalid_credentials → generička greška, refresh se ne šalje', async () => {
    // Ista poruka za pogrešnu lozinku i nepoznat email — server ih ne razlikuje
    // (§7.1: „ista poruka i vreme"), pa ni klijent ne sme.
    const { transport, pozivi } = transportSa(() => ({ status: 401, greska: 'invalid_credentials' }))
    const stanje: StanjeSesije = { accessToken: null }
    const k = napraviKlijent({ transport, stanje, naOdjava: () => {} })

    const r1 = await k.prijavi('pogresan@email.rs', 'lozinka-123')
    const r2 = await k.prijavi('a@b.rs', 'pogresna-lozinka')

    expect(r1.ok).toBe(false)
    expect(r2.ok).toBe(false)
    if (!r1.ok && !r2.ok) {
      expect(r1.poruka).toBe(r2.poruka)
      expect(r1.poruka.length).toBeGreaterThan(0)
    }
    expect(stanje.accessToken).toBeNull()
    expect(brojPozivaNa(pozivi, '/auth/refresh')).toBe(0)
  })

  // S5 — issue: „Pri prijavi sa account_disabled prikazati blokadu."
  it('S5: account_disabled pri prijavi → poruka o blokadi', async () => {
    const { transport } = transportSa(() => ({ status: 403, greska: 'account_disabled' }))
    const stanje: StanjeSesije = { accessToken: null }
    const k = napraviKlijent({ transport, stanje, naOdjava: () => {} })

    const r = await k.prijavi('blokiran@b.rs', 'lozinka-123')

    expect(r.ok).toBe(false)
    if (!r.ok) expect(r.poruka).toMatch(/blok/i)
    expect(stanje.accessToken).toBeNull()
  })

  // S6 — odluka 61: „Za REST odgovor 401 token_invalid nema automatske
  // obnove niti ponavljanja zahteva."
  it('S6: token_invalid na zaštićenom zahtevu → bez obnove, bez ponavljanja; sesija netaknuta', async () => {
    const { transport, pozivi } = transportSa(() => ({ status: 401, greska: 'token_invalid' }))
    const stanje = ulogovano()
    const k = napraviKlijent({ transport, stanje, naOdjava: () => {} })

    const r = await k.zahtevaj('GET', '/guilds')

    expect(r.ok).toBe(false)
    expect(brojPozivaNa(pozivi, '/auth/refresh')).toBe(0)
    expect(brojPozivaNa(pozivi, '/guilds')).toBe(1) // bez ponavljanja
    // Spec ne traži čišćenje za token_invalid — samo bez obnove/ponavljanja.
    expect(stanje.accessToken).toBe('STARI')
  })

  // S7 — issue: „Na zaštićenoj ruti 403 forbidden zadržava važeću sesiju
  // i prikazuje 'Nemate pristup'."
  it('S7: 403 forbidden na zaštićenoj ruti → sesija ostaje, poruka „Nemate pristup"', async () => {
    const { transport, pozivi } = transportSa(() => ({ status: 403, greska: 'forbidden' }))
    const stanje = ulogovano()
    let odjava = 0
    const k = napraviKlijent({ transport, stanje, naOdjava: () => { odjava++ } })

    const r = await k.zahtevaj('GET', '/guilds/tudja')

    expect(r.ok).toBe(false)
    if (!r.ok) expect(r.poruka).toBe('Nemate pristup')
    expect(stanje.accessToken).toBe('STARI')
    expect(odjava).toBe(0)
    expect(brojPozivaNa(pozivi, '/auth/refresh')).toBe(0)
  })

  // S8 — nalaz dodatne provere: ugovor §7.1 trazi polje "password" u telu
  // prijave, a postojeci testovi ga ne proveravaju (testni transport daje
  // uspeh nezavisno od tela). Dokazuje se tacno telo zahteva.
  it('S8: prijava salje telo { email, password } po ugovoru §7.1', async () => {
    const { transport, pozivi } = transportSa(() => ({ status: 200, telo: { access_token: 'NOVI' } }))
    const stanje: StanjeSesije = { accessToken: null }
    const k = napraviKlijent({ transport, stanje, naOdjava: () => {} })

    const ishod = await k.prijavi('a@b.rs', 'lozinka-123')

    expect(ishod).toEqual({ ok: true })
    expect(pozivi).toHaveLength(1)
    expect(pozivi[0].metoda).toBe('POST')
    expect(pozivi[0].putanja).toBe('/auth/login')
    expect(pozivi[0].telo).toEqual({ email: 'a@b.rs', password: 'lozinka-123' })
  })

  // S9 — nalaz dodatne provere: drugi zahtev dobije 401 token_expired
  // TEK NAKON sto je obnova prvog zavrsena. Klijent vec ima novi token,
  // pa ne sme jos jednu obnovu — oba zahteva koriste rezultat iste.
  // (S1 pokriva slucaj kad oba 401 stignu DOK obnova traje.)
  it('S9: 401 stigne posle zavrsene obnove → bez druge obnove, zahtev se ponovi novim tokenom', async () => {
    // Drzimo 401 odgovor drugog zahteva zatvorenim dok prvi ne zavrsi obnovu.
    let pusti401!: (o: Odgovor) => void
    const kasni401 = new Promise<Odgovor>((res) => { pusti401 = res })
    const { transport, pozivi } = transportSa((z) => {
      if (z.putanja === '/auth/refresh') return { status: 200, telo: { access_token: 'NOVI' } }
      if (z.token === 'STARI' && z.putanja === '/channels') return kasni401
      if (z.token === 'STARI') return { status: 401, greska: 'token_expired' }
      return { status: 200, telo: { ok: true } }
    })
    const stanje = ulogovano()
    const k = napraviKlijent({ transport, stanje, naOdjava: () => {} })

    // Drugi zahtev odlazi sa STARI tokenom (poslat pre obnove prvog).
    const p2 = k.zahtevaj('GET', '/channels')
    await Promise.resolve()
    expect(brojPozivaNa(pozivi, '/channels')).toBe(1)

    // Prvi zahtev: 401 → obnova → ponovljen i uspeh; obnova je zavrsena.
    const r1 = await k.zahtevaj('GET', '/guilds')
    expect(r1).toEqual({ ok: true, telo: { ok: true } })
    expect(stanje.accessToken).toBe('NOVI')

    // Tek sada stize 401 drugog zahteva — klijent vec ima novi token.
    pusti401({ status: 401, greska: 'token_expired' })
    const r2 = await p2

    expect(r2).toEqual({ ok: true, telo: { ok: true } })
    expect(brojPozivaNa(pozivi, '/auth/refresh')).toBe(1) // ista obnova, ne druga
    expect(brojPozivaNa(pozivi, '/channels')).toBe(2) // original + ponovljen
  })

  // S10 — nalaz dodatne provere: token_revoked na PONOVLJENOM zahtevu
  // (posle uspesne obnove) — sesija se brise i poziva se povratak na prijavu.
  it('S10: token_revoked na ponovljenom zahtevu posle obnove → brisanje stanja i odjava', async () => {
    const { transport, pozivi } = transportSa((z) => {
      if (z.putanja === '/auth/refresh') return { status: 200, telo: { access_token: 'NOVI' } }
      return z.token === 'STARI'
        ? { status: 401, greska: 'token_expired' }
        : { status: 401, greska: 'token_revoked' }
    })
    const stanje = ulogovano()
    let odjava = 0
    const k = napraviKlijent({ transport, stanje, naOdjava: () => { odjava++ } })

    const r = await k.zahtevaj('GET', '/guilds')

    expect(r.ok).toBe(false)
    expect(stanje.accessToken).toBeNull()
    expect(odjava).toBe(1)
    expect(brojPozivaNa(pozivi, '/auth/refresh')).toBe(1)
    expect(brojPozivaNa(pozivi, '/guilds')).toBe(2) // original + ponovljen
  })
})

describe('T11a · zakasneli odgovori posle promene sesije', () => {
  const istek = { status: 401, greska: 'token_expired' }
  const opoziv = { status: 401, greska: 'token_revoked' }
  const token = (access_token: string) => ({ status: 200, telo: { access_token } })

  it.each([istek, opoziv, { status: 200, telo: 'privatni podaci A' }])(
    'S11: odgovor A %j posle prijave B ne menja sesiju, ne vraća podatke i ne ponavlja upis',
    async (odgovor) => {
      const kasni = otvorenaObnova()
      const { transport, pozivi } = transportSa(z => {
        if (z.putanja === '/auth/login') return token('B')
        if (z.putanja === '/profil') return opoziv
        return z.token === 'STARI' ? kasni.obnova : { status: 201 }
      })
      let odjave = 0
      const stanje = ulogovano()
      const k = napraviKlijent({ stanje, transport, naOdjava: () => { odjave++ } })
      const upis = k.zahtevaj('POST', '/guilds', { name: 'Izbor A' })
      await k.zahtevaj('GET', '/profil')
      expect(stanje.accessToken).toBeNull()
      await k.prijavi('b@test.rs', 'primer')
      kasni.pusti(odgovor)
      const rezultat = await upis

      expect(pozivi.filter(z => z.putanja === '/guilds').map(z => z.token)).toEqual(['STARI'])
      expect(brojPozivaNa(pozivi, '/auth/refresh')).toBe(0)
      expect(stanje.accessToken).toBe('B')
      expect(odjave).toBe(1)
      expect(rezultat).toEqual({ ok: false, kod: 'sesija_promenjena', poruka: '' })
    },
  )

  it.each([token('A2'), opoziv])('S12: stara obnova %j ne utiče na novu obnovu', async odgovor => {
    const a = otvorenaObnova()
    const b = otvorenaObnova()
    let obnove = 0
    const { transport, pozivi } = transportSa(z => {
      if (z.putanja === '/auth/login') return token('B')
      if (z.putanja === '/auth/refresh') return ++obnove === 1 ? a.obnova : b.obnova
      return z.token === 'B2' ? { status: 200 } : istek
    })
    const stanje = ulogovano()
    let odjave = 0
    const k = napraviKlijent({ stanje, transport, naOdjava: () => { odjave++ } })
    const stari = k.zahtevaj('POST', '/stari')
    await Promise.resolve()
    expect(obnove).toBe(1)
    await k.prijavi('b@test.rs', 'primer')
    const novi = k.zahtevaj('GET', '/novi')
    await Promise.resolve()
    expect(obnove).toBe(2)
    a.pusti(odgovor)
    expect((await stari).ok).toBe(false)
    expect(stanje.accessToken).toBe('B')
    const drugi = k.zahtevaj('GET', '/drugi')
    await Promise.resolve()
    expect(obnove).toBe(2)
    b.pusti(token('B2'))
    expect((await Promise.all([novi, drugi])).every(r => r.ok)).toBe(true)
    expect(stanje.accessToken).toBe('B2')
    expect(brojPozivaNa(pozivi, '/stari')).toBe(1)
    expect(odjave).toBe(0)
  })

  it('S13: opoziv na ponovljenom zahtevu A ne odjavljuje B', async () => {
    const kasni = otvorenaObnova()
    const ponovljen = otvorenaObnova()
    const { transport } = transportSa(z => {
      if (z.putanja === '/auth/login') return token('B')
      if (z.putanja === '/auth/refresh') return token('A2')
      if (z.token === 'STARI') return istek
      ponovljen.pusti({ status: 200 })
      return kasni.obnova
    })
    const stanje = ulogovano()
    const k = napraviKlijent({ stanje, transport, naOdjava: () => {} })
    const upis = k.zahtevaj('POST', '/guilds')
    await ponovljen.obnova
    await k.prijavi('b@test.rs', 'primer')
    kasni.pusti(opoziv)
    expect((await upis).ok).toBe(false)
    expect(stanje.accessToken).toBe('B')
  })
})

it('S14: zakasnela prva prijava ne prepisuje uspešnu drugu', async () => {
  const kasni = otvorenaObnova()
  let poziv = 0
  const { transport } = transportSa(() =>
    ++poziv === 1 ? kasni.obnova : { status: 200, telo: { access_token: 'B' } },
  )
  const stanje: StanjeSesije = { accessToken: null }
  const k = napraviKlijent({ stanje, transport, naOdjava: () => {} })
  const prva = k.prijavi('a@test.rs', 'primer')
  expect((await k.prijavi('b@test.rs', 'primer')).ok).toBe(true)
  kasni.pusti({ status: 200, telo: { access_token: 'A' } })
  expect((await prva).ok).toBe(false)
  expect(stanje.accessToken).toBe('B')
})

it('S15: istek između odbijanja obnove i odjave ne pokreće novu obnovu', async () => {
  const prvi = otvorenaObnova()
  const drugi = otvorenaObnova()
  const istek = { status: 401, greska: 'token_expired' }
  const { transport, pozivi } = transportSa(z => {
    if (z.putanja === '/auth/refresh') return prvi.obnova
    return z.putanja === '/kanali' ? drugi.obnova : istek
  })
  let odjave = 0
  const stanje = ulogovano()
  const k = napraviKlijent({ stanje, transport, naOdjava: () => { odjave++ } })
  const a = k.zahtevaj('GET', '/guilds')
  const b = k.zahtevaj('GET', '/kanali')
  await Promise.resolve()
  prvi.pusti({ status: 401, greska: 'token_revoked' })
  await Promise.resolve()
  drugi.pusti(istek)
  await Promise.all([a, b])
  expect(brojPozivaNa(pozivi, '/auth/refresh')).toBe(1)
  expect(odjave).toBe(1)
  expect(stanje.accessToken).toBeNull()
})
