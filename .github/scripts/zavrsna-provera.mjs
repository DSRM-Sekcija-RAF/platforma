// Obavezna završna provera (issue #17): pada ako bilo koji očekivani posao izostane, bude preskočen,
// otkazan ili padne. Spisak očekivanih poslova je u workflow-u (OCEKIVANI) i u docs/automatske-provere.md;
// proveriSastav (test u provere.test.mjs) proverava da workflow, needs, OCEKIVANI i uputstvo navode iste poslove,
// a proveriImenaPoslova da je `name:` svakog posla njegov ključ. Workflow se čita YAML parserom (paket `yaml`;
// pre pokretanja `npm ci` u .github/scripts).
//
// U workflow-u: env NEEDS: ${{ toJSON(needs) }}, OCEKIVANI: "backend frontend …" i POSLOVI_IZVRSAVANJA
// (prikazana imena poslova ovog izvršavanja iz GitHub API-ja, jedno po redu; obavezno), opciono WORKFLOW
// (podrazumevano .github/workflows/ci.yml, iz koga se čitaju poslovi sa matricom).
import { readFileSync } from 'node:fs'
import { pathToFileURL } from 'node:url'
import { parseDocument } from 'yaml'

/** Vraća spisak grešaka; prazan spisak znači da je provera prošla. */
export function proveriPoslove(needs, ocekivani) {
  const greske = []
  for (const posao of ocekivani) {
    const ishod = needs[posao]?.result
    if (ishod === undefined) greske.push(`${posao}: posao nije izvršen (nema ga u needs)`)
    else if (ishod !== 'success') greske.push(`${posao}: ${ishod}`)
  }
  for (const posao of Object.keys(needs)) {
    if (!ocekivani.includes(posao)) {
      greske.push(`${posao}: posao nije na spisku očekivanih (dopuni OCEKIVANI u workflow-u i docs/automatske-provere.md)`)
    }
  }
  return greske
}

const ZAVRSNI = 'zavrsna-provera'
const UPUTSTVO = 'docs/automatske-provere.md'

const jeMapa = (vrednost) => vrednost !== null && typeof vrednost === 'object' && !Array.isArray(vrednost)

/**
 * Poslovi workflow-a (`jobs`) posle pravog YAML parsiranja: sidra i aliasi su razrešeni, a zapis (blok, jedan red,
 * navodnici, komentari) nije bitan. Šema `failsafe` čuva svaki ključ i vrednost kao tekst, kako je napisan (posao
 * `True` ostaje `True`, ne postaje logička vrednost). Neispravan YAML, uključujući alias na nepoznato sidro, je greška.
 */
function posloviWorkflowa(yaml) {
  const dokument = parseDocument(yaml, { schema: 'failsafe' })
  let sadrzaj
  try {
    if (dokument.errors.length > 0) throw dokument.errors[0]
    sadrzaj = dokument.toJS()
  } catch (greska) {
    throw new Error(`workflow nije ispravan YAML: ${greska.message.split('\n')[0]}`)
  }
  return jeMapa(sadrzaj?.jobs) ? sadrzaj.jobs : {}
}

const SKRIPTA = '.github/scripts/zavrsna-provera.mjs'
/** Propisani poziv: poslednji neprazan red `run:` koraka. Pominjanje putanje (komentar, `echo`) nije poziv. */
const POZIV = `node ${SKRIPTA}`
const ZABRANJENO_U_KORAKU = ['shell', 'if', 'continue-on-error']

const poslednjiRed = (run) => run.split(/\r?\n/).map((red) => red.trim()).filter(Boolean).at(-1)
const pokreceSkriptu = (korak) => typeof korak.run === 'string' && poslednjiRed(korak.run) === POZIV

const spisak = (vrednost) => (Array.isArray(vrednost) ? vrednost : [vrednost]).map((stavka) => String(stavka ?? '')).filter(Boolean)
const imaOcekivane = (env) => jeMapa(env) && Object.hasOwn(env, 'OCEKIVANI')

/**
 * Iz workflow-a čita imena poslova (ključevi ispod `jobs`) i, iz posla zavrsna-provera, `needs` i env `OCEKIVANI`.
 * `OCEKIVANI` mora postojati tačno jednom, i to u env koraka koji pokreće završnu skriptu ili u env posla.
 * Završnu skriptu pokreće tačno jedan korak, i to propisanim pozivom (`POZIV` kao poslednji red `run:`), bez
 * `shell:`, `if:` i `continue-on-error`. Završna provera u CI-ju upoređuje `needs` i sa stvarnim poslovima izvršavanja.
 */
export function posloviIzWorkflowa(yaml) {
  const poslovi = posloviWorkflowa(yaml)
  const zavrsni = jeMapa(poslovi[ZAVRSNI]) ? poslovi[ZAVRSNI] : {}
  const koraci = (Array.isArray(zavrsni.steps) ? zavrsni.steps : []).filter(jeMapa)
  const navodi = [zavrsni, ...koraci].filter((mesto) => imaOcekivane(mesto.env))
  if (navodi.length !== 1) {
    throw new Error(`OCEKIVANI je naveden ${navodi.length} puta u poslu ${ZAVRSNI}; mora tačno jednom`)
  }
  const saSkriptom = koraci.filter(pokreceSkriptu)
  if (saSkriptom.length !== 1) {
    throw new Error(
      `korak koji pokreće ${SKRIPTA} naveden je ${saSkriptom.length} puta u poslu ${ZAVRSNI}; mora tačno jednom, ` +
        `a poslednji red njegovog run: mora biti tačno „${POZIV}”`,
    )
  }
  const zabranjeni = ZABRANJENO_U_KORAKU.filter((kljuc) => Object.hasOwn(saSkriptom[0], kljuc))
  if (zabranjeni.length > 0) {
    throw new Error(`korak koji pokreće ${SKRIPTA} ne sme imati shell:, if: ni continue-on-error (ima: ${zabranjeni.join(', ')})`)
  }
  const [mesto] = navodi
  if (mesto !== zavrsni && mesto !== saSkriptom[0]) {
    const korak = mesto.name ?? `${koraci.indexOf(mesto) + 1}. korak`
    throw new Error(`OCEKIVANI je u koraku „${korak}”, koji ne pokreće ${SKRIPTA}; mora biti u env tog koraka ili posla ${ZAVRSNI}`)
  }
  const ocekivani = String(mesto.env.OCEKIVANI ?? '').split(/\s+/).filter(Boolean)
  return { poslovi: Object.keys(poslovi), needs: spisak(zavrsni.needs), ocekivani }
}

/**
 * GitHub API vraća prikazano ime posla, a `needs` koristi ključ; zato `name:` posla mora biti isto kao ključ
 * (posao bez `name:` prikazuje se pod ključem; alias preuzima `name:` posla sa sidrom).
 */
export function proveriImenaPoslova(yaml) {
  const greske = []
  for (const [posao, sadrzaj] of Object.entries(posloviWorkflowa(yaml))) {
    // Prazno `name:` (u šemi failsafe prazan tekst) znači isto što i posao bez `name:`.
    const ime = sadrzaj?.name == null || sadrzaj.name === '' ? posao : String(sadrzaj.name)
    if (ime !== posao) {
      greske.push(`${posao}: name: posla je „${ime}”, a mora biti isto kao ključ (završna provera poredi imena poslova izvršavanja sa needs)`)
    }
  }
  return greske
}

/**
 * Uslovi koji bi završnu proveru učinili zelenom uprkos padu: posao preskočen zbog `if:` GitHub računa kao uspeh,
 * a `continue-on-error` pretvara pad u uspeh. Završna provera mora imati `if: always()`; ostali poslovi nemaju `if:`
 * ni `continue-on-error`; koraci (i u završnoj proveri) nemaju `continue-on-error`, a `if:` im sme biti samo `failure()`.
 */
export function proveriZastite(yaml) {
  const greske = []
  const izraz = (vrednost) => String(vrednost).trim().replace(/^\$\{\{\s*([\s\S]*?)\s*\}\}$/, '$1')
  for (const [posao, sadrzaj] of Object.entries(posloviWorkflowa(yaml))) {
    if (!jeMapa(sadrzaj)) continue
    if (posao === ZAVRSNI) {
      if (!Object.hasOwn(sadrzaj, 'if') || izraz(sadrzaj.if) !== 'always()') {
        greske.push(
          `${ZAVRSNI}: if: posla mora biti always() (sada: „${sadrzaj.if ?? ''}”), da bi se izvršila i kad drugi posao padne ` +
            'ili bude preskočen (preskočen posao GitHub računa kao uspeh)',
        )
      }
    } else if (Object.hasOwn(sadrzaj, 'if')) {
      greske.push(`${posao}: posao ne sme imati if: (preskočen posao GitHub računa kao uspeh)`)
    }
    if (Object.hasOwn(sadrzaj, 'continue-on-error')) greske.push(`${posao}: posao ne sme imati continue-on-error`)
    const koraci = Array.isArray(sadrzaj.steps) ? sadrzaj.steps : []
    koraci.forEach((korak, i) => {
      if (!jeMapa(korak)) return
      const mesto = `${posao}, korak „${korak.name ?? `${i + 1}. korak`}”`
      if (Object.hasOwn(korak, 'continue-on-error')) greske.push(`${mesto}: korak ne sme imati continue-on-error`)
      if (Object.hasOwn(korak, 'if') && izraz(korak.if) !== 'failure()') {
        greske.push(`${mesto}: if: koraka sme biti samo failure() (sada: „${korak.if}”)`)
      }
    })
  }
  return greske
}

/**
 * Poslovi sa `strategy.matrix` (i preko sidra): samo njihova prikazana imena imaju sufiks `(…)`. `matrix` kao ulaz
 * koraka (`with:`) ili tekst u izrazu se ne računa.
 */
export function posloviSaMatricom(yaml) {
  return Object.entries(posloviWorkflowa(yaml))
    .filter(([, sadrzaj]) => jeMapa(sadrzaj?.strategy) && Object.hasOwn(sadrzaj.strategy, 'matrix'))
    .map(([posao]) => posao)
}

/** Imena poslova iz tabele u odeljku „Poslovi” uputstva (prva kolona, u `…`). */
export function posloviIzUputstva(markdown) {
  const odeljak = markdown.split(/^## /m).find((deo) => deo.startsWith('Poslovi')) ?? ''
  return [...odeljak.matchAll(/^\|\s*`([^`]+)`\s*\|/gm)].map(([, posao]) => posao)
}

/** Workflow, needs i OCEKIVANI završne provere i tabela uputstva navode iste poslove. */
export function proveriSastav({ poslovi, needs, ocekivani }, uputstvo) {
  const greske = []
  for (const posao of poslovi.filter((posao) => posao !== ZAVRSNI)) {
    if (!needs.includes(posao)) greske.push(`${posao}: posao nije u needs posla ${ZAVRSNI}`)
    if (!ocekivani.includes(posao)) greske.push(`${posao}: posao nije u OCEKIVANI posla ${ZAVRSNI}`)
    if (!uputstvo.includes(posao)) greske.push(`${posao}: posao nije u tabeli „Poslovi” u ${UPUTSTVO}`)
  }
  if (poslovi.includes(ZAVRSNI) && !uputstvo.includes(ZAVRSNI)) {
    greske.push(`${ZAVRSNI}: posao nije u tabeli „Poslovi” u ${UPUTSTVO}`)
  }
  for (const [izvor, spisak] of [['needs', needs], ['OCEKIVANI', ocekivani], [UPUTSTVO, uputstvo]]) {
    for (const posao of spisak.filter((posao) => !poslovi.includes(posao))) {
      greske.push(`${posao}: naveden u ${izvor}, a nema ga u workflow-u`)
    }
  }
  return greske
}

/**
 * Svaki drugi posao iz stvarnog izvršavanja (GitHub API, prikazana imena) mora biti u `needs` završne provere.
 * Prikazano ime je ključ (proverava proveriImenaPoslova); samo posao sa matricom (`saMatricom`, iz posloviSaMatricom)
 * dobija sufiks, npr. `backend (21)`.
 */
export function proveriIzvrsavanje(posloviIzvrsavanja, needs, saMatricom) {
  const greske = []
  const broj = new Map()
  for (const ime of posloviIzvrsavanja) broj.set(ime, (broj.get(ime) ?? 0) + 1)
  for (const [ime, n] of broj) {
    if (n > 1) greske.push(`${ime}: ${n} ${n < 5 ? 'posla' : 'poslova'} ovog izvršavanja imaju isto ime; ime posla mora biti njegov ključ`)
  }
  for (const ime of broj.keys()) {
    const [, osnova, sufiks] = ime.match(/^([\w-]+)( \(.*\))?$/) ?? []
    const posao = osnova !== undefined && (sufiks === undefined || saMatricom.includes(osnova)) ? osnova : undefined
    if (posao === undefined) {
      greske.push(`${ime}: ime posla nije ključ posla; name: mora biti isto kao ključ`)
    } else if (posao !== ZAVRSNI && !Object.hasOwn(needs, posao)) {
      greske.push(`${ime}: posao postoji u ovom izvršavanju, a nije u needs posla ${ZAVRSNI}`)
    }
  }
  return greske
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) {
  const needs = JSON.parse(process.env.NEEDS ?? '{}')
  const ocekivani = (process.env.OCEKIVANI ?? '').split(/\s+/).filter(Boolean)
  if (ocekivani.length === 0) {
    console.error('GREŠKA OCEKIVANI je prazan: workflow mora navesti očekivane poslove')
    process.exit(1)
  }
  for (const posao of ocekivani) console.log(`${posao}: ${needs[posao]?.result ?? 'nema ga'}`)
  const greske = proveriPoslove(needs, ocekivani)
  // Imena poslova ovog izvršavanja iz GitHub API-ja, jedno po redu; bez njih bi se ova provera tiho preskočila.
  if (process.env.POSLOVI_IZVRSAVANJA === undefined) {
    greske.push('POSLOVI_IZVRSAVANJA nije postavljen: završni korak mora pročitati poslove izvršavanja iz GitHub API-ja')
  } else {
    const izvrsavanje = process.env.POSLOVI_IZVRSAVANJA.split(/\r?\n/).map((s) => s.trim()).filter(Boolean)
    if (izvrsavanje.length === 0) greske.push('spisak poslova izvršavanja je prazan')
    console.log(`Poslovi ovog izvršavanja: ${izvrsavanje.join(', ')}`)
    // Poslovi sa matricom iz workflow-a ovog izvršavanja (radni folder je koren repoa posle checkout-a).
    const putanja = process.env.WORKFLOW ?? '.github/workflows/ci.yml'
    let saMatricom = []
    try {
      saMatricom = posloviSaMatricom(readFileSync(putanja, 'utf8'))
    } catch (greska) {
      greske.push(`workflow ${putanja} nije pročitan: ${greska.message}`)
    }
    greske.push(...proveriIzvrsavanje(izvrsavanje, needs, saMatricom))
  }
  if (greske.length > 0) {
    for (const greska of greske) console.error(`GREŠKA ${greska}`)
    process.exit(1)
  }
  console.log('Svi očekivani poslovi su izvršeni i uspešni.')
}
