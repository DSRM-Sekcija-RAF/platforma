// Testovi pomoćnih skripti CI-ja (T03, issue #17). Pokretanje iz korena repoa:
//   node --test .github/scripts/provere.test.mjs
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { ocekivaniIzOtkrivenih, ocekivaniIzVitestSpiska, procitajSkupove, proveriSkupove } from './proveri-junit.mjs'
import { spawnSync } from 'node:child_process'
import { mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import {
  posloviIzUputstva,
  posloviIzWorkflowa,
  proveriImenaPoslova,
  proveriIzvrsavanje,
  posloviSaMatricom,
  proveriPoslove,
  proveriSastav,
  proveriZastite,
} from './zavrsna-provera.mjs'

const OCEKIVANI = ['backend', 'frontend', 'sql-t06a', 'gitleaks']
const sviUspesni = () => Object.fromEntries(OCEKIVANI.map((posao) => [posao, { result: 'success', outputs: {} }]))

test('C2 završna provera prolazi kad su svi očekivani poslovi uspešni', () => {
  assert.deepEqual(proveriPoslove(sviUspesni(), OCEKIVANI), [])
})

for (const ishod of ['failure', 'skipped', 'cancelled']) {
  test(`C2 završna provera pada kad je posao ${ishod}`, () => {
    const needs = sviUspesni()
    needs.gitleaks.result = ishod
    assert.deepEqual(proveriPoslove(needs, OCEKIVANI), [`gitleaks: ${ishod}`])
  })
}

test('C2 završna provera pada kad očekivani posao izostane', () => {
  const needs = sviUspesni()
  delete needs['sql-t06a']
  assert.deepEqual(proveriPoslove(needs, OCEKIVANI), ['sql-t06a: posao nije izvršen (nema ga u needs)'])
})

test('C2 završna provera pada kad posao nije na spisku očekivanih', () => {
  const needs = { ...sviUspesni(), novi: { result: 'success', outputs: {} } }
  assert.deepEqual(proveriPoslove(needs, OCEKIVANI), [
    'novi: posao nije na spisku očekivanih (dopuni OCEKIVANI u workflow-u i docs/automatske-provere.md)',
  ])
})

const gradle = (ime, tests, skipped = 0, failures = 0, errors = 0) =>
  `<?xml version="1.0" encoding="UTF-8"?>\n<testsuite name="${ime}" tests="${tests}" skipped="${skipped}" failures="${failures}" errors="${errors}" timestamp="2026-12-08T00:00:00" hostname="h" time="0.1">\n</testsuite>`
const vitest = `<testsuites name="vitest tests" tests="13" failures="0" errors="0" time="0.1">
<testsuite name="src/App.test.tsx" timestamp="t" hostname="h" tests="10" failures="0" errors="0" skipped="0" time="0.1">
</testsuite>
<testsuite name="src/settings.test.ts" timestamp="t" hostname="h" tests="3" failures="0" errors="0" skipped="0" time="0.1">
</testsuite>
</testsuites>`

test('C2 JUnit: čita skupove iz Gradle i Vitest izveštaja', () => {
  assert.deepEqual(procitajSkupove([gradle('rs.raf.dsrm.A', 2, 1), vitest]), [
    { ime: 'rs.raf.dsrm.A', tests: 2, skipped: 1, failures: 0, errors: 0 },
    { ime: 'src/App.test.tsx', tests: 10, skipped: 0, failures: 0, errors: 0 },
    { ime: 'src/settings.test.ts', tests: 3, skipped: 0, failures: 0, errors: 0 },
  ])
})

test('C2 JUnit: prolazi kad su testovi izvršeni i obavezni skupovi prisutni', () => {
  const skupovi = procitajSkupove([gradle('rs.raf.dsrm.A', 2), gradle('rs.raf.dsrm.B', 1)])
  assert.deepEqual(proveriSkupove(skupovi, ['rs.raf.dsrm.B']), [])
})

test('C2 JUnit: pada kad nema nijednog izvršenog testa', () => {
  assert.deepEqual(proveriSkupove([], []), ['nijedan test nije izvršen'])
  assert.deepEqual(proveriSkupove(procitajSkupove([gradle('rs.raf.dsrm.A', 0)]), []), ['nijedan test nije izvršen'])
})

test('C2 JUnit: pada na preskočen, pao ili prekinut test', () => {
  const skupovi = procitajSkupove([gradle('rs.raf.dsrm.A', 3, 1), gradle('rs.raf.dsrm.B', 2, 0, 1, 1)])
  assert.deepEqual(proveriSkupove(skupovi, []), [
    'rs.raf.dsrm.A: preskočeno 1',
    'rs.raf.dsrm.B: palo 1, greška 1',
  ])
})

test('C2 JUnit: pada kad obavezan skup testova izostane', () => {
  const skupovi = procitajSkupove([gradle('rs.raf.dsrm.A', 1)])
  assert.deepEqual(proveriSkupove(skupovi, ['rs.raf.dsrm.arhitektura.GraniceModulaTest']), [
    'rs.raf.dsrm.arhitektura.GraniceModulaTest: obavezan skup testova nije izvršen',
  ])
})

// Očekivani skupovi dolaze od samog alata: Gradle (`./gradlew test --test-dry-run`, izveštaji bez izvršavanja)
// i Vitest (`vitest list --filesOnly --json`). Tako su imena tačna i za @Nested, nasleđene i drugačije imenovane klase.
test('C2 JUnit: očekivani skupovi iz Gradle izveštaja bez izvršavanja (--test-dry-run)', () => {
  const otkriveni = [
    gradle('review.Outer$One', 1, 1),
    gradle('review.Outer$Two', 1, 1),
    gradle('review.Concrete', 2, 2),
    gradle('review.OtherName', 1, 1),
    gradle('review.BezTestova', 0),
  ]
  assert.deepEqual(ocekivaniIzOtkrivenih(otkriveni), ['review.Outer$One', 'review.Outer$Two', 'review.Concrete', 'review.OtherName'])
})

test('C2 JUnit: očekivani skupovi iz spiska koji daje vitest list (putanja u odnosu na koren frontenda)', () => {
  const windows = JSON.stringify([
    { file: 'C:/repo/frontend/src/App.test.tsx' },
    { file: 'C:\\repo\\frontend\\tests\\extra.test.ts' },
  ])
  assert.deepEqual(ocekivaniIzVitestSpiska(windows, 'C:\\repo\\frontend'), ['src/App.test.tsx', 'tests/extra.test.ts'])
  const linux = JSON.stringify([{ file: '/home/runner/work/platforma/frontend/src/settings.test.ts' }])
  assert.deepEqual(ocekivaniIzVitestSpiska(linux, '/home/runner/work/platforma/frontend'), ['src/settings.test.ts'])
})

test('C2 JUnit: pada kad otkriven skup izostane iz izveštaja, i kad je to druga @Nested klasa istog fajla', () => {
  const skupovi = procitajSkupove([gradle('review.Outer$One', 1), gradle('review.Concrete', 2)])
  const ocekivani = ocekivaniIzOtkrivenih([gradle('review.Outer$One', 1, 1), gradle('review.Outer$Two', 1, 1), gradle('review.Concrete', 2, 2)])
  assert.deepEqual(proveriSkupove(skupovi, ocekivani), ['review.Outer$Two: obavezan skup testova nije izvršen'])
})

test('C2 JUnit: pada kad Vitest test van src/ izostane iz izveštaja', () => {
  const ocekivani = ocekivaniIzVitestSpiska(
    JSON.stringify([{ file: '/f/src/App.test.tsx' }, { file: '/f/src/settings.test.ts' }, { file: '/f/tests/extra.test.ts' }]),
    '/f',
  )
  assert.deepEqual(proveriSkupove(procitajSkupove([vitest]), ocekivani), ['tests/extra.test.ts: obavezan skup testova nije izvršen'])
})

// Sastav workflow-a: svaki posao je u needs i OCEKIVANI završne provere i u tabeli uputstva, i obrnuto.
// Završna provera vidi samo poslove iz needs; ovaj test (pokreće ga i sama završna provera) hvata posao
// koji je dodat u workflow, a nije povezan ili opisan.
const workflow = (poslovi, needs, ocekivani) => [
  'name: CI',
  'on:',
  '  pull_request:',
  '    branches: [dev, main]',
  'jobs:',
  ...poslovi.flatMap((posao) => [`  ${posao}:`, `    name: ${posao}`, '    runs-on: ubuntu-latest']),
  '  zavrsna-provera:',
  '    if: always()',
  `    needs: [${needs.join(', ')}]`,
  '    steps:',
  '      - name: Svi očekivani poslovi',
  '        env:',
  '          NEEDS: ${{ toJSON(needs) }}',
  `          OCEKIVANI: ${ocekivani.join(' ')}`,
  '        run: node .github/scripts/zavrsna-provera.mjs',
].join('\n')
const uputstvo = (poslovi) => [
  '# Automatske provere',
  '## Poslovi',
  '| Posao | Šta pokreće | Lokalna komanda |',
  '|---|---|---|',
  ...poslovi.map((posao) => `| \`${posao}\` | nešto | \`komanda\` |`),
  '## Kako se čita rezultat',
  '| `nije-posao` | tabela u drugom odeljku | — |',
].join('\n')

test('C2 sastav: čita poslove, needs i OCEKIVANI iz workflow-a i poslove iz uputstva', () => {
  assert.deepEqual(posloviIzWorkflowa(workflow(['backend', 'sql-t17a'], ['backend', 'sql-t17a'], ['backend', 'sql-t17a'])), {
    poslovi: ['backend', 'sql-t17a', 'zavrsna-provera'],
    needs: ['backend', 'sql-t17a'],
    ocekivani: ['backend', 'sql-t17a'],
  })
  assert.deepEqual(posloviIzUputstva(uputstvo(['backend', 'zavrsna-provera'])), ['backend', 'zavrsna-provera'])
})

test('C2 sastav: prolazi kad se workflow, needs, OCEKIVANI i uputstvo slažu', () => {
  const poslovi = ['backend', 'sql-t17a']
  assert.deepEqual(proveriSastav(posloviIzWorkflowa(workflow(poslovi, poslovi, poslovi)), posloviIzUputstva(uputstvo([...poslovi, 'zavrsna-provera']))), [])
})

test('C2 sastav: pada kad je posao u workflow-u, a nije povezan sa završnom proverom ni opisan', () => {
  const iz = posloviIzWorkflowa(workflow(['backend', 'sql-t17a'], ['backend'], ['backend']))
  assert.deepEqual(proveriSastav(iz, posloviIzUputstva(uputstvo(['backend', 'zavrsna-provera']))), [
    'sql-t17a: posao nije u needs posla zavrsna-provera',
    'sql-t17a: posao nije u OCEKIVANI posla zavrsna-provera',
    'sql-t17a: posao nije u tabeli „Poslovi” u docs/automatske-provere.md',
  ])
})

test('C2 sastav: pada kad je posao naveden u needs, OCEKIVANI ili uputstvu, a nema ga u workflow-u', () => {
  const iz = posloviIzWorkflowa(workflow(['backend'], ['backend', 'stari'], ['backend', 'stari']))
  assert.deepEqual(proveriSastav(iz, posloviIzUputstva(uputstvo(['backend', 'stari', 'zavrsna-provera']))), [
    'stari: naveden u needs, a nema ga u workflow-u',
    'stari: naveden u OCEKIVANI, a nema ga u workflow-u',
    'stari: naveden u docs/automatske-provere.md, a nema ga u workflow-u',
  ])
})

test('C2 sastav: .github/workflows/ci.yml i docs/automatske-provere.md u ovom repou se slažu', () => {
  const ci = readFileSync(new URL('../workflows/ci.yml', import.meta.url), 'utf8')
  const dokument = readFileSync(new URL('../../docs/automatske-provere.md', import.meta.url), 'utf8')
  assert.deepEqual(proveriSastav(posloviIzWorkflowa(ci), posloviIzUputstva(dokument)), [])
})

// Čitanje workflow-a mora da izdrži važeći YAML koji nije u obliku iz šablona iznad.
const saKomentarom = workflow(['backend'], ['backend'], ['backend']).replace('jobs:\n', 'jobs:\n  dodatni: # dodatni test\n    runs-on: ubuntu-latest\n')

test('C2 sastav: posao sa komentarom posle imena se vidi i ruši proveru ako nije povezan', () => {
  assert.deepEqual(posloviIzWorkflowa(saKomentarom).poslovi, ['dodatni', 'backend', 'zavrsna-provera'])
  assert.deepEqual(proveriSastav(posloviIzWorkflowa(saKomentarom), posloviIzUputstva(uputstvo(['backend', 'zavrsna-provera']))), [
    'dodatni: posao nije u needs posla zavrsna-provera',
    'dodatni: posao nije u OCEKIVANI posla zavrsna-provera',
    'dodatni: posao nije u tabeli „Poslovi” u docs/automatske-provere.md',
  ])
})

test('C2 sastav: needs napisan kao lista u više redova', () => {
  const tekst = workflow(['backend', 'sql-t17a'], [], ['backend', 'sql-t17a']).replace(
    '    needs: []\n',
    '    needs:\n      - backend   # prvi\n      - "sql-t17a"\n',
  )
  assert.deepEqual(posloviIzWorkflowa(tekst).needs, ['backend', 'sql-t17a'])
})

test('C2 sastav: OCEKIVANI naveden više puta u završnom poslu je greška', () => {
  const tekst = workflow(['backend'], ['backend'], ['backend']).replace(
    "        run: node .github/scripts/zavrsna-provera.mjs",
    "        run: node .github/scripts/zavrsna-provera.mjs\n      - name: Drugi korak\n        env:\n          OCEKIVANI: drugi\n        run: echo",
  )
  assert.throws(() => posloviIzWorkflowa(tekst), /OCEKIVANI je naveden 2 puta u poslu zavrsna-provera/)
})

test('C2 sastav: završna provera mora biti u tabeli uputstva', () => {
  const iz = posloviIzWorkflowa(workflow(['backend'], ['backend'], ['backend']))
  assert.deepEqual(proveriSastav(iz, posloviIzUputstva(uputstvo(['backend']))), [
    'zavrsna-provera: posao nije u tabeli „Poslovi” u docs/automatske-provere.md',
  ])
})

test('C2 izvršavanje: posao koji postoji u izvršavanju, a nije u needs, ruši završnu proveru', () => {
  const needs = { backend: { result: 'success', outputs: {} } }
  assert.deepEqual(proveriIzvrsavanje(['backend', 'dodatni', 'zavrsna-provera'], needs), [
    'dodatni: posao postoji u ovom izvršavanju, a nije u needs posla zavrsna-provera',
  ])
  assert.deepEqual(proveriIzvrsavanje(['backend', 'zavrsna-provera'], needs), [])
})

// API vraća prikazano ime posla, a needs koristi ključ. Prikazano ime je ključ kad je `name:` isto kao ključ;
// posao sa matricom dobija sufiks sa vrednostima, npr. `backend (21)`.
test('C2 izvršavanje: ime posla sa matricom svodi se na ključ', () => {
  const needs = { backend: { result: 'success', outputs: {} } }
  assert.deepEqual(proveriIzvrsavanje(['backend (21)', 'backend (25)', 'zavrsna-provera'], needs, ['backend']), [])
})

test('C2 izvršavanje: dva posla sa istim imenom ruše završnu proveru', () => {
  const needs = { backend: { result: 'success', outputs: {} } }
  assert.deepEqual(proveriIzvrsavanje(['backend', 'backend', 'zavrsna-provera'], needs), [
    'backend: 2 posla ovog izvršavanja imaju isto ime; ime posla mora biti njegov ključ',
  ])
})

test('C2 izvršavanje: ime posla koje nije ključ ruši završnu proveru', () => {
  const needs = { backend: { result: 'success', outputs: {} } }
  assert.deepEqual(proveriIzvrsavanje(['backend', 'Backend testovi', 'zavrsna-provera'], needs), [
    'Backend testovi: ime posla nije ključ posla; name: mora biti isto kao ključ',
  ])
})

test('C2 sastav: name: posla mora biti isto kao njegov ključ', () => {
  assert.deepEqual(proveriImenaPoslova(workflow(['backend', 'sql-t17a'], ['backend', 'sql-t17a'], ['backend', 'sql-t17a'])), [])
  const tekst = workflow(['backend'], ['backend'], ['backend']).replace('    name: backend\n', "    name: 'Backend testovi'\n")
  assert.deepEqual(proveriImenaPoslova(tekst), [
    'backend: name: posla je „Backend testovi”, a mora biti isto kao ključ (završna provera poredi imena poslova izvršavanja sa needs)',
  ])
})

test('C2 sastav: u .github/workflows/ci.yml ovog repoa name: svakog posla je njegov ključ', () => {
  const ci = readFileSync(new URL('../workflows/ci.yml', import.meta.url), 'utf8')
  assert.deepEqual(proveriImenaPoslova(ci), [])
})

// Posao u jednom redu (YAML flow oblik) je važeći YAML; parser ga čita kao i blok, pa se proverava i njegov name:.
test('C2 sastav: posao napisan u jednom redu se vidi i ruši proveru', () => {
  const tekst = workflow(['backend'], ['backend'], ['backend']).replace(
    'jobs:\n',
    'jobs:\n  dodatni: {name: "backend (dodatni)", runs-on: ubuntu-latest, steps: [{run: exit 1}]}\n',
  )
  assert.deepEqual(posloviIzWorkflowa(tekst).poslovi, ['dodatni', 'backend', 'zavrsna-provera'])
  assert.deepEqual(proveriImenaPoslova(tekst), [
    'dodatni: name: posla je „backend (dodatni)”, a mora biti isto kao ključ (završna provera poredi imena poslova izvršavanja sa needs)',
  ])
})

test('C2 sastav: ključ "name" u navodnicima se čita', () => {
  const tekst = workflow(['backend'], ['backend'], ['backend']).replace('    name: backend\n', '    "name": backend (novi)\n')
  assert.deepEqual(proveriImenaPoslova(tekst), [
    'backend: name: posla je „backend (novi)”, a mora biti isto kao ključ (završna provera poredi imena poslova izvršavanja sa needs)',
  ])
})

test('C2 sastav: poslovi sa matricom čitaju se iz workflow-a', () => {
  const blok = workflow(['backend', 'frontend'], ['backend', 'frontend'], ['backend', 'frontend'])
    .replace('    name: backend\n', '    name: backend\n    strategy:\n      matrix:\n        java: [21, 25]\n')
  assert.deepEqual(posloviSaMatricom(blok), ['backend'])
  const uJednomRedu = blok.replace('    name: frontend\n', '    name: frontend\n    strategy: {matrix: {node: [24, 26]}}\n')
  assert.deepEqual(posloviSaMatricom(uJednomRedu), ['backend', 'frontend'])
  assert.deepEqual(posloviSaMatricom(readFileSync(new URL('../workflows/ci.yml', import.meta.url), 'utf8')), [])
})

test('C2 izvršavanje: sufiks (…) važi samo za posao sa matricom', () => {
  const needs = { backend: { result: 'success', outputs: {} } }
  assert.deepEqual(proveriIzvrsavanje(['backend', 'backend (dodatni)', 'zavrsna-provera'], needs, []), [
    'backend (dodatni): ime posla nije ključ posla; name: mora biti isto kao ključ',
  ])
  assert.deepEqual(proveriIzvrsavanje(['backend (21)', 'zavrsna-provera'], needs, ['backend']), [])
})

// Prazan spisak koji je alat pronašao ne sme da ugasi proveru kompletnosti (stvarni izveštaj tada nije prazan).
test('C2 JUnit: pada kad alat nije pronašao nijedan skup, a izveštaj testova postoji', () => {
  const folder = mkdtempSync(join(tmpdir(), 'proveri-junit-'))
  try {
    mkdirSync(join(folder, 'izvestaji'))
    mkdirSync(join(folder, 'otkriveni'))
    writeFileSync(join(folder, 'izvestaji', 'TEST-a.xml'), gradle('rs.raf.dsrm.arhitektura.GraniceModulaTest', 3))
    writeFileSync(join(folder, 'izvestaji', 'junit.xml'), vitest)
    writeFileSync(join(folder, 'vitest-spisak.json'), '[]')
    const skript = fileURLToPath(new URL('./proveri-junit.mjs', import.meta.url))
    const pokreni = (...argumenti) => spawnSync(process.execPath, [skript, join(folder, 'izvestaji'), ...argumenti], { encoding: 'utf8' })

    const gradleSpisak = pokreni('--otkriveni', join(folder, 'otkriveni'), 'rs.raf.dsrm.arhitektura.GraniceModulaTest')
    assert.equal(gradleSpisak.status, 1)
    assert.match(gradleSpisak.stderr, /otkriveni: alat nije pronašao nijedan skup testova/)

    const vitestSpisak = pokreni('--vitest-spisak', join(folder, 'vitest-spisak.json'))
    assert.equal(vitestSpisak.status, 1)
    assert.match(vitestSpisak.stderr, /vitest-spisak\.json: alat nije pronašao nijedan skup testova/)
  } finally {
    rmSync(folder, { recursive: true, force: true })
  }
})

// Matrica je samo `strategy.matrix` posla; isti ključ kao ulaz koraka (`with:`) nije matrica.
test('C2 sastav: matrix se računa samo ispod strategy posla, ne kao ulaz koraka', () => {
  const tekst = workflow(['backend', 'frontend'], ['backend', 'frontend'], ['backend', 'frontend'])
    .replace('    name: backend\n', '    name: backend\n    steps:\n      - uses: actions/checkout@v7\n        with:\n          matrix: example\n')
    .replace('    name: frontend\n', '    name: frontend\n    strategy:\n      fail-fast: false\n      matrix:\n        node: [24, 26]\n')
  assert.deepEqual(posloviSaMatricom(tekst), ['frontend'])
})

// GitHub dozvoljava YAML sidro nad celim poslom: `first: &base` sa blokom ispod i `second: *base`.
const saSidrom = (imeUSidru) =>
  [
    'name: CI',
    'on:',
    '  pull_request:',
    'jobs:',
    '  first: &base',
    ...(imeUSidru ? ['    name: first'] : []),
    '    runs-on: ubuntu-latest',
    '    strategy:',
    '      matrix:',
    '        n: [1, 2]',
    '  second: *base',
    '  zavrsna-provera:',
    '    needs: [first, second]',
    '    steps:',
    '      - env:',
    '          OCEKIVANI: first second',
    '        run: node .github/scripts/zavrsna-provera.mjs',
  ].join('\n')

test('C2 sastav: strategy preko sidra ima matricu, a tekst „matrix:” u izrazu nije matrica', () => {
  const tekst = workflow(['backend', 'frontend', 'gitleaks'], ['backend', 'frontend', 'gitleaks'], ['backend', 'frontend', 'gitleaks'])
    .replace('    name: backend\n', '    name: backend\n    strategy: &build_strategy\n      matrix:\n        java: [21, 25]\n')
    .replace('    name: frontend\n', '    name: frontend\n    strategy: *build_strategy\n')
    .replace('    name: gitleaks\n', '    name: gitleaks\n    strategy: {fail-fast: "${{ contains(github.ref, \'the matrix: example\') }}"}\n')
  assert.deepEqual(posloviSaMatricom(tekst), ['backend', 'frontend'])
})

test('C2 sastav: ime sidra sa tačkom ili navodnicima je blok oblik, a alias preuzima blok sidra', () => {
  for (const [sidro, alias] of [['&base.v1', '*base.v1'], ['&"base"', '*"base"']]) {
    const sa = (imeUSidru) => saSidrom(imeUSidru).replace('first: &base', `first: ${sidro}`).replace('second: *base', `second: ${alias}`)
    assert.deepEqual(posloviIzWorkflowa(sa(false)).poslovi, ['first', 'second', 'zavrsna-provera'], sidro)
    assert.deepEqual(proveriImenaPoslova(sa(false)), [], sidro)
    assert.deepEqual(posloviSaMatricom(sa(false)), ['first', 'second'], sidro)
    assert.deepEqual(proveriImenaPoslova(sa(true)), [
      'second: name: posla je „first”, a mora biti isto kao ključ (završna provera poredi imena poslova izvršavanja sa needs)',
    ], sidro)
  }
})

test('C2 sastav: posao sa sidrom (&) je blok oblik, a posao sa aliasom (*) preuzima blok sidra', () => {
  assert.deepEqual(posloviIzWorkflowa(saSidrom(false)).poslovi, ['first', 'second', 'zavrsna-provera'])
  assert.deepEqual(proveriImenaPoslova(saSidrom(false)), [])
  assert.deepEqual(posloviSaMatricom(saSidrom(false)), ['first', 'second'])
  assert.deepEqual(proveriImenaPoslova(saSidrom(true)), [
    'second: name: posla je „first”, a mora biti isto kao ključ (završna provera poredi imena poslova izvršavanja sa needs)',
  ])
  assert.throws(
    () => proveriImenaPoslova(saSidrom(false).replace('  second: *base', '  second: *nema')),
    /workflow nije ispravan YAML: .*nema/,
  )
})

// Završna skripta dobija OCEKIVANI samo iz env svog koraka ili iz env posla; spisak u drugom koraku ne vidi.
test('C2 sastav: OCEKIVANI važi samo u koraku koji pokreće zavrsna-provera.mjs ili u env posla', () => {
  const osnova = workflow(['backend'], ['backend'], ['backend'])
  const red = '          OCEKIVANI: backend\n'
  assert.deepEqual(posloviIzWorkflowa(osnova).ocekivani, ['backend'])

  const uPoslu = osnova.replace(red, '').replace('    steps:\n', '    env:\n      OCEKIVANI: backend\n    steps:\n')
  assert.deepEqual(posloviIzWorkflowa(uPoslu).ocekivani, ['backend'])

  const uDrugomKoraku = osnova
    .replace(red, '')
    .replace('    steps:\n', `    steps:\n      - name: Šta je provereno\n        env:\n${red}        run: echo\n`)
  assert.throws(
    () => posloviIzWorkflowa(uDrugomKoraku),
    /OCEKIVANI je u koraku „Šta je provereno”, koji ne pokreće \.github\/scripts\/zavrsna-provera\.mjs/,
  )

  const bezSkripte = osnova.replace('        run: node .github/scripts/zavrsna-provera.mjs', '        run: echo')
  assert.throws(() => posloviIzWorkflowa(bezSkripte), /korak koji pokreće \.github\/scripts\/zavrsna-provera\.mjs naveden je 0 puta/)
})

// GitHub ključ posla čita kao tekst; YAML 1.2 bi nenavodnički True ili Null pretvorio u drugu vrednost.
test('C2 sastav: ime posla ostaje kako je napisano (True, Null) u workflow-u, needs, OCEKIVANI i uputstvu', () => {
  const poslovi = ['backend', 'True', 'Null']
  const tekst = workflow(poslovi, poslovi, poslovi)
  assert.deepEqual(posloviIzWorkflowa(tekst), { poslovi: [...poslovi, 'zavrsna-provera'], needs: poslovi, ocekivani: poslovi })
  assert.deepEqual(proveriSastav(posloviIzWorkflowa(tekst), posloviIzUputstva(uputstvo([...poslovi, 'zavrsna-provera']))), [])
  assert.deepEqual(proveriImenaPoslova(tekst), [])
})

// Poziv završne skripte se prepoznaje samo u propisanom obliku: poslednji red run: koraka je tačno
// `node .github/scripts/zavrsna-provera.mjs`, a korak nema shell:, if: ni continue-on-error.
// Pominjanje putanje (komentar, echo, drugi korak) nije poziv: skripta se tada ne bi izvršila.
test('C2 sastav: završna skripta se prepoznaje samo po propisanom pozivu, ne po pominjanju putanje', () => {
  const osnova = workflow(['backend'], ['backend'], ['backend'])
  const poziv = '        run: node .github/scripts/zavrsna-provera.mjs'
  const sa = (zamena) => {
    assert.ok(osnova.includes(poziv))
    return osnova.replace(poziv, zamena)
  }
  const nijedan = /korak koji pokreće \.github\/scripts\/zavrsna-provera\.mjs naveden je 0 puta .*„node \.github\/scripts\/zavrsna-provera\.mjs”/
  for (const zamena of [
    '        run: |\n          # node .github/scripts/zavrsna-provera.mjs',
    '        run: echo .github/scripts/zavrsna-provera.mjs',
    '        run: node .github/scripts/../scripts/zavrsna-provera.mjs',
    '        run: node .github/scripts/zavrsna-provera.mjs || true',
    '        run: |\n          node .github/scripts/zavrsna-provera.mjs\n          echo gotovo',
  ]) {
    assert.throws(() => posloviIzWorkflowa(sa(zamena)), nijedan, zamena)
  }

  const viseRedova = sa('        run: |\n          export POSLOVI_IZVRSAVANJA=backend\n          node .github/scripts/zavrsna-provera.mjs\n')
  assert.deepEqual(posloviIzWorkflowa(viseRedova).ocekivani, ['backend'])
  const pominjanjeUDrugomKoraku = osnova.replace(
    '    steps:\n',
    '    steps:\n      - name: Šta je provereno\n        run: |\n          # posle ovog koraka: node .github/scripts/zavrsna-provera.mjs\n          echo .github/scripts/zavrsna-provera.mjs\n',
  )
  assert.deepEqual(posloviIzWorkflowa(pominjanjeUDrugomKoraku).ocekivani, ['backend'])

  for (const kljuc of ['if: always()', 'shell: sh', 'continue-on-error: true']) {
    assert.throws(
      () => posloviIzWorkflowa(sa(`        ${kljuc}\n${poziv}`)),
      /korak koji pokreće \.github\/scripts\/zavrsna-provera\.mjs ne sme imati shell:, if: ni continue-on-error/,
      kljuc,
    )
  }
})

// Završni korak u CI-ju je tačno propisani poziv (test iznad), pa se ovde pokreće ista komanda kao u CI-ju.
// Bez spiska poslova izvršavanja (korak sa `gh api` uklonjen) provera stvarnih poslova bi se tiho preskočila.
test('C2 završna skripta: neuspešan posao iz needs i izostao spisak poslova izvršavanja obaraju završni korak', () => {
  const folder = mkdtempSync(join(tmpdir(), 'zavrsna-'))
  try {
    const putanja = join(folder, 'ci.yml')
    writeFileSync(putanja, workflow(['backend'], ['backend'], ['backend']))
    const skript = fileURLToPath(new URL('./zavrsna-provera.mjs', import.meta.url))
    const pokreni = (needs, dodatno = {}) => {
      const env = { ...process.env, NEEDS: JSON.stringify(needs), OCEKIVANI: 'backend', WORKFLOW: putanja, POSLOVI_IZVRSAVANJA: 'backend\nzavrsna-provera', ...dodatno }
      for (const [kljuc, vrednost] of Object.entries(env)) if (vrednost === undefined) delete env[kljuc]
      return spawnSync(process.execPath, [skript], { encoding: 'utf8', env })
    }
    const uspesan = { backend: { result: 'success', outputs: {} } }
    assert.equal(pokreni(uspesan).status, 0)

    const pao = pokreni({ backend: { result: 'failure', outputs: {} } })
    assert.equal(pao.status, 1)
    assert.match(pao.stderr, /GREŠKA backend: failure/)

    const bezSpiska = pokreni(uspesan, { POSLOVI_IZVRSAVANJA: undefined })
    assert.equal(bezSpiska.status, 1, bezSpiska.stdout)
    assert.match(bezSpiska.stderr, /POSLOVI_IZVRSAVANJA/)
  } finally {
    rmSync(folder, { recursive: true, force: true })
  }
})

// GitHub posao preskočen zbog if: računa kao uspeh, a continue-on-error pretvara pad u uspeh. Zato završna provera
// mora imati if: always(), ostali poslovi ne smeju imati if: ni continue-on-error, a koraci (i u završnoj proveri)
// smeju imati samo if: failure() (npr. otpremanje izveštaja posle pada) i nikad continue-on-error.
test('C2 sastav: završna provera ima if: always(), a poslovi i koraci nemaju continue-on-error ni drugi if:', () => {
  const osnova = workflow(['backend'], ['backend'], ['backend']).replace(
    '    runs-on: ubuntu-latest\n',
    '    runs-on: ubuntu-latest\n    steps:\n      - name: Testovi\n        run: ./gradlew test\n      - name: Izveštaj\n        if: failure()\n        run: echo izvestaj\n',
  )
  const sa = (stari, novi) => {
    assert.ok(osnova.includes(stari), stari)
    return osnova.replace(stari, novi)
  }
  assert.deepEqual(proveriZastite(osnova), [])
  assert.deepEqual(proveriZastite(sa('    if: always()\n', '    if: ${{ always() }}\n')), [])
  assert.deepEqual(proveriZastite(sa('        if: failure()\n', '        if: ${{ failure() }}\n')), [])

  const bezAlways = /^zavrsna-provera: if: posla mora biti always\(\)/
  assert.match(proveriZastite(sa('    if: always()\n', '')).join('\n'), bezAlways)
  assert.match(proveriZastite(sa('    if: always()\n', '    if: success()\n')).join('\n'), bezAlways)
  assert.match(proveriZastite(sa('    if: always()\n', '    if: always() && false\n')).join('\n'), bezAlways)

  assert.deepEqual(proveriZastite(sa('    name: backend\n', "    name: backend\n    if: github.event_name == 'push'\n")), [
    'backend: posao ne sme imati if: (preskočen posao GitHub računa kao uspeh)',
  ])
  assert.deepEqual(proveriZastite(sa('    name: backend\n', '    name: backend\n    continue-on-error: true\n')), [
    'backend: posao ne sme imati continue-on-error',
  ])
  assert.deepEqual(proveriZastite(sa('        run: ./gradlew test\n', '        run: ./gradlew test\n        continue-on-error: true\n')), [
    'backend, korak „Testovi”: korak ne sme imati continue-on-error',
  ])
  assert.deepEqual(proveriZastite(sa('        run: ./gradlew test\n', '        if: false\n        run: ./gradlew test\n')), [
    'backend, korak „Testovi”: if: koraka sme biti samo failure() (sada: „false”)',
  ])
  assert.deepEqual(proveriZastite(sa('      - name: Svi očekivani poslovi\n', '      - run: echo pre\n        if: success()\n      - name: Svi očekivani poslovi\n')), [
    'zavrsna-provera, korak „1. korak”: if: koraka sme biti samo failure() (sada: „success()”)',
  ])
})

test('C2 sastav: u .github/workflows/ci.yml ovog repoa nema if: ni continue-on-error koji bi sakrio pad', () => {
  const ci = readFileSync(new URL('../workflows/ci.yml', import.meta.url), 'utf8')
  assert.deepEqual(proveriZastite(ci), [])
})

// Prazno name: znači isto što i posao bez name: (prikazuje se pod ključem). Ako GitHub ipak prikaže drugo ime,
// pada provera stvarnih poslova izvršavanja (proveriIzvrsavanje).
test('C2 sastav: prazno name: posla se čita kao ključ', () => {
  const osnova = workflow(['backend'], ['backend'], ['backend'])
  for (const prazno of ['    name:\n', '    name: ""\n']) {
    assert.deepEqual(proveriImenaPoslova(osnova.replace('    name: backend\n', prazno)), [], prazno)
  }
})

// Vrednost atributa je XML-kodirana (Vitest fajl `src/a&b.test.ts` piše se kao `src/a&amp;b.test.ts`), a tekst u
// CDATA (npr. ispis testa u system-out) ili u XML komentaru nije element, pa se ne računa kao skup.
test('C2 JUnit: ime skupa sa XML entitetom se dekodira, a <testsuite> u CDATA i komentaru se ne računa', () => {
  const kodirano = '<testsuites><testsuite name="src/a&amp;b &lt;c&gt; &quot;d&quot; &#39;e&#x27;.test.ts" tests="1" skipped="0" failures="0" errors="0"><testcase name="x"/></testsuite></testsuites>'
  assert.deepEqual(procitajSkupove([kodirano]).map((skup) => skup.ime), [`src/a&b <c> "d" 'e'.test.ts`])
  assert.deepEqual(proveriSkupove(procitajSkupove([kodirano]), ['src/a&b <c> "d" \'e\'.test.ts']), [])

  const sakriveno = [
    '<testsuite name="rs.raf.NekiTest" tests="1" skipped="0" failures="0" errors="0">',
    '<testcase name="x"/>',
    '<system-out><![CDATA[<testsuite name="rs.raf.ObavezanTest" tests="1" skipped="0" failures="0" errors="0">]]></system-out>',
    '<!-- <testsuite name="rs.raf.DrugiTest" tests="1" skipped="0" failures="0" errors="0"> -->',
    '</testsuite>',
  ].join('\n')
  assert.deepEqual(procitajSkupove([sakriveno]).map((skup) => skup.ime), ['rs.raf.NekiTest'])
  assert.deepEqual(proveriSkupove(procitajSkupove([sakriveno]), ['rs.raf.ObavezanTest']), ['rs.raf.ObavezanTest: obavezan skup testova nije izvršen'])
})
