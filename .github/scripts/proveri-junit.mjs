// Proverava JUnit XML izveštaje posle testova: testovi su se zaista izvršili, nijedan nije preskočen
// ni pao, i izvršeni su obavezni skupovi testova (issue #17: završna provera pada ako skup testova
// izostane, bude preskočen ili padne).
//
// Obavezni skupovi su svi skupovi koje alat otkrije bez izvršavanja testova i skupovi navedeni po imenu:
//   --otkriveni <folder>       izveštaji iz `./gradlew test --test-dry-run` (Gradle sam nalazi klase, uključujući
//                              @Nested, nasleđene testove i klase koje se ne zovu kao fajl);
//   --vitest-spisak <fajl>     izlaz `vitest list --filesOnly --json=<fajl>`, uz trenutni folder kao koren frontenda.
//
// Upotreba: node .github/scripts/proveri-junit.mjs <folder sa .xml izveštajima>
//             [--otkriveni <folder>] [--vitest-spisak <fajl>] [obavezan skup ...]
// Primer:   node .github/scripts/proveri-junit.mjs backend/build/test-results/test --otkriveni backend/build/otkriveni-testovi
import { readdirSync, readFileSync } from 'node:fs'
import { join } from 'node:path'
import { pathToFileURL } from 'node:url'

/** Imena skupova sa bar jednim testom iz izveštaja koje Gradle piše bez izvršavanja (`--test-dry-run`). */
export function ocekivaniIzOtkrivenih(xmlTekstovi) {
  return procitajSkupove(xmlTekstovi).filter((skup) => skup.tests > 0).map((skup) => skup.ime)
}

/** Vitest imenuje skup putanjom test fajla u odnosu na koren projekta, sa `/`. */
export function ocekivaniIzVitestSpiska(jsonTekst, koren) {
  const sredi = (putanja) => String(putanja).replaceAll('\\', '/').replace(/\/+$/, '')
  const prefiks = `${sredi(koren)}/`
  return JSON.parse(jsonTekst).map(({ file }) => {
    const putanja = sredi(file)
    return putanja.startsWith(prefiks) ? putanja.slice(prefiks.length) : putanja
  })
}

const ENTITETI = { amp: '&', lt: '<', gt: '>', quot: '"', apos: "'" }

/** Vrednost atributa je XML-kodirana (npr. `&amp;`). */
const dekodiraj = (tekst) =>
  tekst.replace(/&(#x[0-9a-fA-F]+|#[0-9]+|amp|lt|gt|quot|apos);/g, (_, entitet) =>
    entitet.startsWith('#x')
      ? String.fromCodePoint(parseInt(entitet.slice(2), 16))
      : entitet.startsWith('#')
        ? String.fromCodePoint(Number(entitet.slice(1)))
        : ENTITETI[entitet],
  )

/**
 * Čita `<testsuite>` elemente (Gradle: jedan fajl po klasi; Vitest: više skupova u jednom fajlu). Tekst u CDATA
 * (npr. ispis testa u `system-out`) i u XML komentaru nije element, pa se pre čitanja izbacuje.
 */
export function procitajSkupove(xmlTekstovi) {
  const skupovi = []
  for (const xml of xmlTekstovi) {
    const elementi = xml.replace(/<!\[CDATA\[[\s\S]*?\]\]>/g, '').replace(/<!--[\s\S]*?-->/g, '')
    for (const [, atributi] of elementi.matchAll(/<testsuite\b([^>]*)>/g)) {
      const kodirana = (ime) => atributi.match(new RegExp(`(?:^|\\s)${ime}="([^"]*)"`))?.[1]
      const vrednost = (ime) => {
        const tekst = kodirana(ime)
        return tekst === undefined ? undefined : dekodiraj(tekst)
      }
      const broj = (ime) => Number(vrednost(ime) ?? 0)
      skupovi.push({
        ime: vrednost('name'),
        tests: broj('tests'),
        skipped: broj('skipped'),
        failures: broj('failures'),
        errors: broj('errors'),
      })
    }
  }
  return skupovi
}

/** Vraća spisak grešaka; prazan spisak znači da je provera prošla. */
export function proveriSkupove(skupovi, obavezni) {
  const greske = []
  if (skupovi.reduce((zbir, skup) => zbir + skup.tests, 0) === 0) greske.push('nijedan test nije izvršen')
  for (const skup of skupovi) {
    const problemi = []
    if (skup.skipped > 0) problemi.push(`preskočeno ${skup.skipped}`)
    if (skup.failures > 0) problemi.push(`palo ${skup.failures}`)
    if (skup.errors > 0) problemi.push(`greška ${skup.errors}`)
    if (problemi.length > 0) greske.push(`${skup.ime}: ${problemi.join(', ')}`)
  }
  for (const ime of obavezni) {
    if (!skupovi.some((skup) => skup.ime === ime && skup.tests > 0)) {
      greske.push(`${ime}: obavezan skup testova nije izvršen`)
    }
  }
  return greske
}

function xmlFajlovi(folder) {
  return readdirSync(folder, { recursive: true })
    .map(String)
    .filter((putanja) => putanja.endsWith('.xml'))
    .map((putanja) => join(folder, putanja))
}

/** Deli argumente na folder izveštaja, izvore spiska otkrivenih testova i skupove navedene po imenu. */
function procitajArgumente(argumenti) {
  const [folder, ...ostali] = argumenti
  const izvori = { otkriveni: [], 'vitest-spisak': [] }
  const obavezni = []
  for (let i = 0; i < ostali.length; i++) {
    const opcija = ostali[i].match(/^--(otkriveni|vitest-spisak)$/)?.[1]
    if (opcija) {
      izvori[opcija].push(ostali[++i])
    } else {
      obavezni.push(ostali[i])
    }
  }
  return { folder, izvori, obavezni }
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) {
  const { folder, izvori, obavezni } = procitajArgumente(process.argv.slice(2))
  if (!folder || [...izvori.otkriveni, ...izvori['vitest-spisak']].some((izvor) => !izvor)) {
    console.error(
      'Upotreba: node proveri-junit.mjs <folder sa .xml izveštajima> [--otkriveni <folder>] [--vitest-spisak <fajl>] [obavezan skup ...]',
    )
    process.exit(2)
  }
  // Prazan spisak koji je alat pronašao ugasio bi proveru kompletnosti, pa je i on greška.
  const greskeOtkrivanja = []
  const dodajOtkrivene = (izvor, imena) => {
    if (imena.length === 0) greskeOtkrivanja.push(`${izvor}: alat nije pronašao nijedan skup testova`)
    obavezni.push(...imena)
  }
  try {
    for (const izvor of izvori.otkriveni) {
      dodajOtkrivene(izvor, ocekivaniIzOtkrivenih(xmlFajlovi(izvor).map((fajl) => readFileSync(fajl, 'utf8'))))
    }
    for (const spisak of izvori['vitest-spisak']) {
      dodajOtkrivene(spisak, ocekivaniIzVitestSpiska(readFileSync(spisak, 'utf8'), process.cwd()))
    }
  } catch (greska) {
    console.error(`Nema spiska otkrivenih testova: ${greska.message}`)
    process.exit(1)
  }
  let fajlovi = []
  try {
    fajlovi = xmlFajlovi(folder)
  } catch (greska) {
    console.error(`Nema izveštaja u ${folder}: ${greska.message}`)
    process.exit(1)
  }
  const skupovi = procitajSkupove(fajlovi.map((fajl) => readFileSync(fajl, 'utf8')))
  const ukupno = (polje) => skupovi.reduce((zbir, skup) => zbir + skup[polje], 0)
  console.log(
    `${folder}: ${skupovi.length} skupova, ${ukupno('tests')} testova, preskočeno ${ukupno('skipped')}, ` +
      `palo ${ukupno('failures')}, grešaka ${ukupno('errors')}`,
  )
  for (const skup of skupovi) console.log(`  ${skup.ime}: ${skup.tests}`)
  const ocekivani = [...new Set(obavezni)]
  console.log(`Očekivano skupova (otkrio alat i navedeni po imenu): ${ocekivani.length}`)
  const greske = [...greskeOtkrivanja, ...proveriSkupove(skupovi, ocekivani)]
  if (greske.length > 0) {
    for (const greska of greske) console.error(`GREŠKA ${greska}`)
    process.exit(1)
  }
  console.log('Svi skupovi testova su izvršeni i prošli.')
}
