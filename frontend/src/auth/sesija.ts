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
  // S1: jedna obnova u toku — svi zahtevi koji stignu dok traje je čekaju
  // (serijska obnova). Promise se čuva dok se ne razreši, pa se druge
  // istovremene zahteva kače na isti, bez novog /auth/refresh poziva.
  let obnovaUToku: Promise<boolean> | null = null

  function obnovi(): Promise<boolean> {
    if (obnovaUToku) return obnovaUToku
    obnovaUToku = (async () => {
      const odgovor = await opcije.transport({ metoda: 'POST', putanja: '/auth/refresh' })
      const telo = odgovor.telo as { access_token?: string } | undefined
      if (odgovor.status === 200 && telo?.access_token) {
        opcije.stanje.accessToken = telo.access_token
        return true
      }
      return false
    })().finally(() => { obnovaUToku = null })
    return obnovaUToku
  }

  const posalji = (metoda: string, putanja: string, telo?: unknown) =>
    opcije.transport({ metoda, putanja, telo, token: opcije.stanje.accessToken })

  // S2: sesija je mrtva (refresh odbijen) — brišemo stanje i javljamo UI
  // da vrati ekran za prijavu.
  function uglaviSesiju() {
    opcije.stanje.accessToken = null
    opcije.naOdjava()
  }

  return {
    // S0: prijava šalje /auth/login i čuva access token iz tela odgovora.
    prijavi: async (email, lozinka) => {
      const odgovor = await opcije.transport({
        metoda: 'POST',
        putanja: '/auth/login',
        // Ugovor §7.1: telo je { email, password } — engleski ključevi u API-ju.
        telo: { email, password: lozinka },
      })
      const telo = odgovor.telo as { access_token?: string } | undefined
      if (odgovor.status === 200 && telo?.access_token) {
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
      const poslanToken = opcije.stanje.accessToken
      let odgovor = await posalji(metoda, putanja, telo)
      if (odgovor.status === 401 && odgovor.greska === 'token_expired') {
        const trenutni = opcije.stanje.accessToken
        const vecObnovljena = trenutni !== null && trenutni !== poslanToken
        if (vecObnovljena || (await obnovi())) {
          odgovor = await posalji(metoda, putanja, telo)
          // S10: opoziv može stići i na PONOVLJENI zahtev (posle uspešne
          // obnove) — bez ovog drugi odgovor pada u generičku grešku i
          // sesija ostaje živa, suprotno §9.5 (opozvana sesija → prijava).
          if (odgovor.status === 401 && odgovor.greska === 'token_revoked') {
            uglaviSesiju()
          }
        } else {
          uglaviSesiju()
        }
      // S3: token_revoked na zaštićenom zahtevu — ne pokušavamo obnovu
      // (server je već rekao da je sesija mrtva), odmah čišćenje i prijava.
      } else if (odgovor.status === 401 && odgovor.greska === 'token_revoked') {
        uglaviSesiju()
      }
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
