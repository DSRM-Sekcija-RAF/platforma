// Klijentski sloj autentifikacije — T11a (issue #29).
// Izvori: MVP_arhitektura.md §7.1 (ugovor /auth/login i /auth/refresh), §9.5
// (ponašanje frontenda po kodovima greške), odluka 61 (token_invalid bez obnove).
//
// Testni transport ostaje u testovima; klijent prima transport kroz DI,
// pa se ista logika kasnije vezuje na stvarni HTTP bez izmena.

/** Zahtev koji klijent predaje transportu (u testovima kontrolisan, u produkciji HTTP). */
export type Zahtev = {
  metoda: string
  putanja: string
  telo?: unknown
  /** Access token iz stanja sesije, null dok se ne prijavi. */
  token?: string | null
}

/** Odgovor transporta; greške dolaze kao kod iz §8.2 (token_expired, token_revoked, ...). */
export type Odgovor = {
  status: number
  greska?: string
  telo?: unknown
}

export type Transport = (zahtev: Zahtev) => Promise<Odgovor>

/** Stanje sesije u memoriji (access token; refresh token je kolačić na serveru). */
export type StanjeSesije = {
  accessToken: string | null
}

export type OpcijeKlijenta = {
  transport: Transport
  stanje: StanjeSesije
  /** Pozvano kad sesija prestane da važi (token_revoked) — UI vraća ekran za prijavu. */
  naOdjava: () => void
}

export type IshodPrijave =
  | { ok: true }
  | { ok: false; poruka: string }

export type IshodZahteva =
  | { ok: true; telo: unknown }
  | { ok: false; kod: string; poruka: string }

export type Klijent = {
  prijavi: (email: string, lozinka: string) => Promise<IshodPrijave>
  zahtevaj: (metoda: string, putanja: string, telo?: unknown) => Promise<IshodZahteva>
}

/** Generička poruka prijave — jedna jedina za sve neuspele kredencijale (§7.1). */
const POGRESNI_KREDENCIJALI = 'Pogrešan email ili lozinka.'

/** Poruka blokade — account_disabled pri prijavi (§9.5). */
const NALOG_ONEMOGUCEN = 'Nalog je blokiran. Obratite se administratoru.'

/** 403 forbidden na zaštićenoj ruti — doslovan string iz issue #29 (§9.5). */
const NEMA_PRISTUP = 'Nemate pristup'

export function napraviKlijent(opcije: OpcijeKlijenta): Klijent {
  // Identitet sesije se menja pri prijavi i odjavi. Obnova menja samo token.
  // Svaki zahtev pamti objekat svoje sesije pre prvog čekanja.
  type Sesija = { obnova?: Promise<void> }
  let aktivna: Sesija = {}
  let poslednjaPrijava = 0
  const promenjena = { ok: false, kod: 'sesija_promenjena', poruka: '' } as const

  function obnovi(sesija: Sesija): Promise<void> {
    if (sesija.obnova) return sesija.obnova
    sesija.obnova = (async () => {
      const odgovor = await opcije.transport({ metoda: 'POST', putanja: '/auth/refresh' })
      if (sesija !== aktivna) return
      const telo = odgovor.telo as { access_token?: string } | undefined
      if (odgovor.status !== 200 || !telo?.access_token) {
        // Odjavi pre oslobađanja deljene obnove. Zakasneli 401 ove sesije
        // inače može da pokrene još jedan refresh između ta dva koraka.
        odjavi()
        return
      }
      opcije.stanje.accessToken = telo.access_token
    })().finally(() => { sesija.obnova = undefined })
    return sesija.obnova
  }

  const posalji = (metoda: string, putanja: string, telo?: unknown) =>
    opcije.transport({ metoda, putanja, telo, token: opcije.stanje.accessToken })

  // S2: sesija je mrtva (refresh odbijen) — brišemo stanje i javljamo UI
  // da vrati ekran za prijavu.
  function odjavi() {
    aktivna = {}
    opcije.stanje.accessToken = null
    opcije.naOdjava()
  }

  return {
    // S0: prijava šalje /auth/login i čuva access token iz tela odgovora.
    prijavi: async (email, lozinka) => {
      const pokusaj = ++poslednjaPrijava
      const odgovor = await opcije.transport({
        metoda: 'POST',
        putanja: '/auth/login',
        // Ugovor §7.1: telo je { email, password } — engleski ključevi u API-ju.
        telo: { email, password: lozinka },
      })
      if (pokusaj !== poslednjaPrijava) return { ok: false, poruka: '' }
      const telo = odgovor.telo as { access_token?: string } | undefined
      if (odgovor.status === 200 && telo?.access_token) {
        aktivna = {}
        opcije.stanje.accessToken = telo.access_token
        return { ok: true }
      }
      // S4: invalid_credentials → generička greška; server ne razlikuje
      // pogrešan email od pogrešne lozinke (§7.1 „ista poruka i vreme"),
      // pa ni klijent ne sme da ih razlikuje.
      if (odgovor.greska === 'invalid_credentials') {
        return { ok: false, poruka: POGRESNI_KREDENCIJALI }
      }
      // S5: account_disabled pri prijavi — za razliku od generičke greške
      // kredencijala, blokada se javlja korisniku jasno (§9.5).
      if (odgovor.greska === 'account_disabled') {
        return { ok: false, poruka: NALOG_ONEMOGUCEN }
      }
      return { ok: false, poruka: '' }
    },
    // S1: istekao token → jedna obnova → zahtev ponovljen sa novim tokenom.
    zahtevaj: async (metoda, putanja, telo) => {
      // S9: token koji nosi ovaj zahtev — ako se između slanja i 401 odgovora
      // sesija već obnovila (neko drugi je završio obnovu), ne pokrećemo novu:
      // ponovimo zahtev sa trenutnim tokenom iz stanja.
      const sesija = aktivna
      const poslanToken = opcije.stanje.accessToken
      let odgovor = await posalji(metoda, putanja, telo)
      if (sesija !== aktivna) return promenjena

      if (odgovor.status === 401 && odgovor.greska === 'token_expired') {
        const trenutni = opcije.stanje.accessToken
        const vecObnovljena = trenutni !== null && trenutni !== poslanToken
        if (!vecObnovljena) await obnovi(sesija)
        if (sesija !== aktivna) return promenjena
        odgovor = await posalji(metoda, putanja, telo)
        if (sesija !== aktivna) return promenjena
      }
      // Opoziv na prvom ili ponovljenom zahtevu važi samo za njegovu sesiju.
      if (odgovor.status === 401 && odgovor.greska === 'token_revoked') odjavi()
      // S7: 403 forbidden — server je odbio pristup ruti, NE sesiju:
      // bez obnove, bez odjave, stanje netaknuto; poruka je doslovan string
      // iz issue-a, pa je držimo u konstanti.
      if (odgovor.status === 403 && odgovor.greska === 'forbidden') {
        return { ok: false, kod: 'forbidden', poruka: NEMA_PRISTUP }
      }
      return odgovor.status >= 200 && odgovor.status < 300
        ? { ok: true, telo: odgovor.telo }
        : { ok: false, kod: odgovor.greska ?? '', poruka: '' }
    },
  }
}
