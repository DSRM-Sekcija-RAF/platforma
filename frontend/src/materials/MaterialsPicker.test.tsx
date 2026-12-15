import { StrictMode, useState } from 'react'
import { act, fireEvent, render, screen, within } from '@testing-library/react'
import { expect, it, vi } from 'vitest'
import MaterialsPicker from './MaterialsPicker'
import styles from './MaterialsPicker.module.css'
import type { FolderContents, MaterialsSource } from './types'

const lectures = { id: 'F1', name: 'Predavanja' }
const exercises = { id: 'F2', name: 'Vežbe' }
const root = { folders: [lectures, exercises], materials: [] }

function setup() {
  const read = vi.fn<MaterialsSource['read']>().mockResolvedValue(root)
  return {
    guildId: 'A',
    language: 'sr' as const,
    source: { read },
    onSelect: vi.fn<(resourceId: string) => void>(),
  }
}

function deferred() {
  let resolve!: (value: FolderContents) => void
  let reject!: (reason: unknown) => void
  const promise = new Promise<FolderContents>((ok, fail) => {
    resolve = ok
    reject = fail
  })
  return { promise, resolve, reject }
}

it('S1 S19 učitava samo koren izabrane zajednice', async () => {
  const props = setup()
  const request = deferred()
  props.source.read.mockReturnValueOnce(request.promise)
  render(<MaterialsPicker {...props} />)

  expect(screen.getByRole('status').textContent).toBe('Učitavanje…')
  expect(screen.queryByRole('list')).toBeNull()
  expect(screen.queryByRole('button')).toBeNull()
  expect(props.source.read.mock.calls).toEqual([['A', null]])

  await act(async () => request.resolve(root))
  expect(screen.queryByRole('status')).toBeNull()
  expect(screen.getAllByRole('listitem').map(row => row.textContent))
    .toEqual(['Predavanja', 'Vežbe'])
  expect(props.source.read).toHaveBeenCalledTimes(1)
  expect(props.onSelect).not.toHaveBeenCalled()
})

it('S7 prazan koren nema roditelja ni dodatna čitanja', async () => {
  const props = setup()
  props.source.read.mockResolvedValue({ folders: [], materials: [] })
  render(<MaterialsPicker {...props} />)
  expect(await screen.findByText('Nema foldera.')).toBeTruthy()
  expect(screen.queryByRole('button')).toBeNull()
  expect(screen.queryByRole('alert')).toBeNull()
  expect(props.source.read.mock.calls).toEqual([['A', null]])
  expect(props.onSelect).not.toHaveBeenCalled()
})

const session = { id: 'F3', name: 'Sesija 1' }
const empty = { id: 'F4', name: 'Sesija 2' }
const intro = { resource_id: 'R1', name: 'uvod.pdf' }
const tasks = { resource_id: 'R2', name: 'zadaci.pdf', created_by: 'drugi-član' }
const files = { folders: [], materials: [intro, tasks] }
const library: Record<string, FolderContents> = {
  F1: { folders: [session, empty], materials: [{ resource_id: 'R3', name: 'silabus.pdf' }] },
  F2: { folders: [], materials: [tasks] },
  F3: files,
  F4: { folders: [], materials: [] },
}

function libraryProps() {
  const props = setup()
  props.source.read.mockImplementation(async (_, id) => id === null ? root : library[id])
  return props
}

async function openFolder(name: string) {
  fireEvent.click(await screen.findByRole('button', { name }))
}

function path() {
  return within(screen.getByRole('navigation'))
}

it('S2 S3 S12 otvara samo sadržaj izabranog nivoa bez prilaganja', async () => {
  const props = libraryProps()
  render(<MaterialsPicker {...props} />)
  await openFolder('Predavanja')
  expect(await screen.findByText('silabus.pdf')).toBeTruthy()
  const list = within(screen.getByRole('list'))
  expect(list.getByText('Sesija 1')).toBeTruthy()
  expect(list.getByText('Sesija 2')).toBeTruthy()
  expect(list.queryByText('Vežbe')).toBeNull()

  await openFolder('Sesija 1')
  expect(await screen.findByText('zadaci.pdf')).toBeTruthy()
  expect(screen.getByText('uvod.pdf')).toBeTruthy()
  expect(screen.queryByText('silabus.pdf')).toBeNull()
  expect(path().getByText('Koren')).toBeTruthy()
  expect(path().getByText('Predavanja')).toBeTruthy()
  expect(path().getByText('Sesija 1').getAttribute('aria-current')).toBe('page')
  expect(props.source.read.mock.calls).toEqual([['A', null], ['A', 'F1'], ['A', 'F3']])
  expect(props.onSelect).not.toHaveBeenCalled()
})

async function enterSession() {
  await openFolder('Predavanja')
  await openFolder('Sesija 1')
  await screen.findByText('zadaci.pdf')
}

function goTo(name: string) {
  fireEvent.click(path().getByRole('button', { name }))
}

it.each([
  ['S4', 'Predavanja', 'F1', 'silabus.pdf'],
  ['S5', 'Koren', null, 'Vežbe'],
] as const)('%s vraća iz drugog nivoa na %s', async (_, name, id, expected) => {
  const props = libraryProps()
  render(<MaterialsPicker {...props} />)
  await enterSession()
  goTo(name)
  await screen.findByText(expected)
  expect(props.source.read).toHaveBeenLastCalledWith('A', id)
  expect(path().getByText(name).getAttribute('aria-current')).toBe('page')
  expect(path().queryByText('Sesija 1')).toBeNull()
  expect(path().queryAllByRole('button')).toHaveLength(id ? 1 : 0)
  expect(screen.queryByText('zadaci.pdf')).toBeNull()
  expect(props.onSelect).not.toHaveBeenCalled()
})

it('S6 prazan podfolder dopušta povratak bez priloga', async () => {
  const props = libraryProps()
  render(<MaterialsPicker {...props} />)
  await openFolder('Predavanja')
  await openFolder('Sesija 2')
  expect(await screen.findByText('Folder je prazan.')).toBeTruthy()
  expect(screen.queryByRole('alert')).toBeNull()
  expect(screen.queryByRole('status')).toBeNull()
  expect(screen.queryByRole('list')).toBeNull()
  expect(screen.queryByRole('button', { name: 'Priloži' })).toBeNull()
  goTo('Predavanja')
  await screen.findByText('silabus.pdf')
  expect(props.onSelect).not.toHaveBeenCalled()
})

function selectRow(text: string) {
  const row = screen.getAllByRole('listitem').find(item => within(item).queryByText(text))
  if (!row) throw new Error('Nema reda: ' + text)
  fireEvent.click(within(row).getByRole('button', { name: 'Priloži' }))
}

it('S8 S11 predaje roditelju ID vidljivog tuđeg materijala iz drugog reda', async () => {
  const props = libraryProps()
  function Parent() {
    const [selected, setSelected] = useState<string>()
    return (
      <form onSubmit={event => { event.preventDefault(); submit() }}>
        <MaterialsPicker {...props} onSelect={id => {
          props.onSelect(id)
          setSelected(files.materials.find(item => item.resource_id === id)?.name)
        }} />
        <output>Izabrano: {selected}</output>
      </form>
    )
  }
  const submit = vi.fn()
  render(<Parent />)
  await enterSession()
  expect(within(screen.getAllByRole('listitem')[1]).getByText('zadaci.pdf')).toBeTruthy()
  selectRow('zadaci.pdf')
  expect(props.onSelect.mock.calls).toEqual([['R2']])
  expect(screen.getByText('Izabrano: zadaci.pdf')).toBeTruthy()
  expect(props.source.read).toHaveBeenCalledTimes(3)
  expect(submit).not.toHaveBeenCalled()
})

it('S9 razlikuje istoimene materijale po dostupnoj veličini', async () => {
  const props = libraryProps()
  const duplicates = [
    { ...intro, name: 'isto.pdf', size_bytes: 1024 },
    { ...tasks, name: 'isto.pdf', size_bytes: 2048 },
  ]
  props.source.read.mockResolvedValueOnce(root)
    .mockResolvedValueOnce({ folders: [], materials: duplicates })
  render(<MaterialsPicker {...props} />)
  await openFolder('Predavanja')
  expect(await screen.findAllByText('isto.pdf')).toHaveLength(2)
  expect(within(screen.getAllByRole('listitem')[0]).getByText('1024 B')).toBeTruthy()
  expect(within(screen.getAllByRole('listitem')[1]).getByText('2048 B')).toBeTruthy()
  selectRow('2048 B')
  expect(props.onSelect.mock.calls).toEqual([['R2']])
})

it('S10 isti resurs iz dva foldera predaje isti ID', async () => {
  const props = libraryProps()
  render(<MaterialsPicker {...props} />)
  await enterSession()
  selectRow('zadaci.pdf')
  expect(props.onSelect.mock.calls).toEqual([['R2']])
  goTo('Koren')
  await openFolder('Vežbe')
  await screen.findByText('zadaci.pdf')
  expect(props.source.read).toHaveBeenLastCalledWith('A', 'F2')
  expect(screen.queryByText('uvod.pdf')).toBeNull()
  selectRow('zadaci.pdf')
  expect(props.onSelect.mock.calls).toEqual([['R2'], ['R2']])
})

it('S27 osvežavanje istog foldera uklanja samo nestalu stavku', async () => {
  const props = libraryProps()
  const view = render(<MaterialsPicker {...props} />)
  await enterSession()
  props.source.read.mockResolvedValueOnce({ folders: [], materials: [intro] })
  await act(async () => view.rerender(<MaterialsPicker {...props} refreshKey={1} />))
  expect(props.source.read.mock.calls.slice(2)).toEqual([['A', 'F3'], ['A', 'F3']])
  expect(path().getByText('Sesija 1').getAttribute('aria-current')).toBe('page')
  expect(screen.queryByText('zadaci.pdf')).toBeNull()
  expect(screen.getAllByRole('button', { name: 'Priloži' })).toHaveLength(1)
  expect(props.onSelect).not.toHaveBeenCalled()
  selectRow('uvod.pdf')
  expect(props.onSelect.mock.calls).toEqual([['R1']])
})

const missing = { status: 404, code: 'folder_not_found', detail: 'Folder više ne postoji.' }
const afterDeletion = { folders: [empty], materials: library.F1.materials }

it.each([
  ['S13', 'Sesija 1', 'Predavanja', 'F3', 'F1', afterDeletion, 'Sesija 2'],
  ['S15', 'Predavanja', 'Koren', 'F1', null, { folders: [exercises], materials: [] }, 'Vežbe'],
] as const)('%s nestao je %s, učitava se %s uz poruku', async (_, target, parent, id, parentId, fresh, sibling) => {
  const props = libraryProps()
  render(<MaterialsPicker {...props} />)
  if (parentId) await openFolder('Predavanja')
  await screen.findByText(target)
  props.source.read.mockRejectedValueOnce(missing).mockResolvedValueOnce(fresh)
  await openFolder(target)
  await screen.findByRole('button', { name: sibling })
  expect(screen.getByRole('alert').textContent).toBe(missing.detail)
  expect(screen.queryByText(target)).toBeNull()
  expect(path().getByText(parent).getAttribute('aria-current')).toBe('page')
  expect(props.source.read.mock.calls.slice(-2)).toEqual([['A', id], ['A', parentId]])
  expect(props.onSelect).not.toHaveBeenCalled()
})

it.each([false, true])('S14 S16 nestanak otvorenog foldera, nestao i roditelj: %s', async alsoParent => {
  const props = libraryProps()
  const view = render(<MaterialsPicker {...props} />)
  await enterSession()
  props.source.read.mockRejectedValueOnce(missing)
  if (alsoParent) {
    props.source.read.mockRejectedValueOnce(missing)
      .mockResolvedValueOnce({ folders: [exercises], materials: [] })
  } else {
    props.source.read.mockResolvedValueOnce(afterDeletion)
  }

  view.rerender(<MaterialsPicker {...props} refreshKey={1} />)
  await screen.findByRole('button', { name: alsoParent ? 'Vežbe' : 'Sesija 2' })
  expect(props.source.read.mock.calls.slice(3)).toEqual(
    alsoParent ? [['A', 'F3'], ['A', 'F1'], ['A', null]] : [['A', 'F3'], ['A', 'F1']],
  )
  expect(screen.getByRole('alert').textContent).toBe(missing.detail)
  expect(screen.queryByText('Sesija 1')).toBeNull()
  expect(screen.queryByText('uvod.pdf')).toBeNull()
  expect(screen.queryByText('zadaci.pdf')).toBeNull()
  if (alsoParent) {
    expect(screen.queryByText('Predavanja')).toBeNull()
    expect(screen.queryByRole('button', { name: 'Priloži' })).toBeNull()
  } else {
    expect(screen.getByText('silabus.pdf')).toBeTruthy()
    expect(screen.getAllByRole('button', { name: 'Priloži' })).toHaveLength(1)
  }
  expect(props.onSelect).not.toHaveBeenCalled()
})

it('S21 guild_not_found ne vraća na roditelja', async () => {
  const props = libraryProps()
  const view = render(<MaterialsPicker {...props} />)
  await enterSession()
  const detail = 'Zajednica je obrisana.'
  props.source.read.mockRejectedValueOnce({ status: 404, code: 'guild_not_found', detail })
  view.rerender(<MaterialsPicker {...props} refreshKey={1} />)
  expect((await screen.findByRole('alert')).textContent).toBe(detail)
  expect(screen.queryByRole('navigation')).toBeNull()
  expect(screen.queryByRole('list')).toBeNull()
  expect(screen.queryByRole('button')).toBeNull()
  expect(screen.queryByRole('status')).toBeNull()
  expect(props.source.read.mock.calls.slice(3)).toEqual([['A', 'F3']])
  expect(props.onSelect).not.toHaveBeenCalled()
})

it('S21 folder_not_found na korenu prikazuje poruku bez ponovnog čitanja', async () => {
  const props = setup()
  const first = deferred()
  props.source.read.mockReturnValueOnce(first.promise)
  render(<MaterialsPicker {...props} />)
  expect(screen.getByRole('status').textContent).toBe('Učitavanje…')

  await act(async () => first.reject(missing))
  expect(props.source.read.mock.calls).toEqual([['A', null]])
  expect(screen.getByRole('alert').textContent).toBe(missing.detail)
  expect(screen.queryByRole('navigation')).toBeNull()
  expect(screen.queryByRole('list')).toBeNull()
  expect(screen.queryByRole('button')).toBeNull()
  expect(screen.queryByRole('status')).toBeNull()
  expect(props.onSelect).not.toHaveBeenCalled()
})

const forbidden = { status: 403, code: 'forbidden', detail: 'Zabranjeno čitanje.' }

it.each([['S17', false], ['S18', true]] as const)('%s zabrana ne ostavlja podatke ni radnje', async (_, refresh) => {
  const props = libraryProps()
  if (!refresh) props.source.read.mockRejectedValueOnce(forbidden)
  const view = render(<MaterialsPicker {...props} />)
  if (refresh) {
    await enterSession()
    props.source.read.mockRejectedValueOnce(forbidden)
    view.rerender(<MaterialsPicker {...props} refreshKey={1} />)
  }
  expect((await screen.findByRole('alert')).textContent).toBe('Nemate pristup')
  expect(screen.queryByText(/Predavanja|Sesija|Vežbe|\.pdf/)).toBeNull()
  expect(screen.queryByRole('navigation')).toBeNull()
  expect(screen.queryByRole('list')).toBeNull()
  expect(screen.queryByRole('button')).toBeNull()
  expect(props.source.read.mock.calls.slice(refresh ? 3 : 0)).toEqual([['A', refresh ? 'F3' : null]])
  if (refresh) {
    const next = deferred()
    props.source.read.mockReturnValueOnce(next.promise)
    view.rerender(<MaterialsPicker {...props} refreshKey={2} />)
    expect(props.source.read).toHaveBeenCalledTimes(5)
    expect(screen.queryByText('Predavanja')).toBeNull()
    expect(screen.queryByText('Sesija 1')).toBeNull()
    expect(screen.queryByRole('button')).toBeNull()
    await act(async () => next.reject(forbidden))
    expect(screen.getByRole('alert').textContent).toBe('Nemate pristup')
  }
  expect(props.onSelect).not.toHaveBeenCalled()
})

it('S18 posle zabrane obnavlja putanju i bira samo iz novog sadržaja', async () => {
  const props = libraryProps()
  const view = render(<MaterialsPicker {...props} />)
  await enterSession()
  expect(screen.getByText('uvod.pdf')).toBeTruthy()

  function expectHiddenContents() {
    expect(screen.queryByText(/Predavanja|Sesija|\.pdf/)).toBeNull()
    expect(screen.queryByRole('navigation')).toBeNull()
    expect(screen.queryByRole('list')).toBeNull()
    expect(screen.queryByRole('button')).toBeNull()
  }

  props.source.read.mockRejectedValueOnce(forbidden)
  view.rerender(<MaterialsPicker {...props} refreshKey={1} />)
  expect((await screen.findByRole('alert')).textContent).toBe('Nemate pristup')
  expectHiddenContents()
  expect(props.source.read.mock.calls.slice(3)).toEqual([['A', 'F3']])

  const next = deferred()
  props.source.read.mockReturnValueOnce(next.promise)
  view.rerender(<MaterialsPicker {...props} refreshKey={2} />)
  expect(screen.getByRole('status').textContent).toBe('Učitavanje…')
  expectHiddenContents()

  await act(async () => next.resolve({ folders: [], materials: [intro] }))
  expect(path().getAllByRole('button').map(button => button.textContent)).toEqual(['Koren', 'Predavanja'])
  expect(path().getByText('Sesija 1').getAttribute('aria-current')).toBe('page')
  expect(screen.queryByRole('alert')).toBeNull()
  expect(screen.queryByRole('status')).toBeNull()
  expect(screen.getAllByRole('listitem')).toHaveLength(1)
  expect(screen.queryByText('zadaci.pdf')).toBeNull()
  expect(screen.getAllByRole('button', { name: 'Priloži' })).toHaveLength(1)
  expect(props.onSelect).not.toHaveBeenCalled()
  selectRow('uvod.pdf')
  expect(props.onSelect.mock.calls).toEqual([['R1']])
  expect(props.source.read.mock.calls.slice(3)).toEqual([['A', 'F3'], ['A', 'F3']])
})

it('S20 posle privremenog kvara ponovo čita istu lokaciju', async () => {
  const props = libraryProps()
  const view = render(<MaterialsPicker {...props} />)
  await enterSession()
  props.source.read.mockRejectedValueOnce({
    status: 503, code: 'database_unavailable', detail: 'Nedostupna baza.',
  })
  view.rerender(<MaterialsPicker {...props} refreshKey={1} />)
  expect((await screen.findByRole('alert')).textContent).toBe('Privremena greška. Pokušajte ponovo.')
  expect(screen.queryByRole('list')).toBeNull()
  view.rerender(<MaterialsPicker {...props} refreshKey={2} />)
  await screen.findByText('zadaci.pdf')
  expect(screen.queryByRole('alert')).toBeNull()
  expect(path().getByText('Sesija 1').getAttribute('aria-current')).toBe('page')
  expect(props.source.read.mock.calls.slice(3)).toEqual([['A', 'F3'], ['A', 'F3']])
  expect(props.onSelect).not.toHaveBeenCalled()
})

it.each(['uspeh', 'folder_not_found'])('S22 stari F1 ne remeti F2, ishod: %s', async result => {
  const props = libraryProps()
  const old = deferred()
  render(<MaterialsPicker {...props} />)
  await screen.findByText('Predavanja')
  props.source.read.mockReturnValueOnce(old.promise)
  await openFolder('Predavanja')
  expect(screen.getByRole('status')).toBeTruthy()
  goTo('Koren')
  await openFolder('Vežbe')
  await screen.findByText('zadaci.pdf')

  await act(async () => {
    if (result === 'uspeh') old.resolve(library.F1)
    else old.reject(missing)
  })
  expect(props.source.read.mock.calls).toEqual([['A', null], ['A', 'F1'], ['A', null], ['A', 'F2']])
  expect(screen.queryByRole('alert')).toBeNull()
  expect(path().getByText('Vežbe').getAttribute('aria-current')).toBe('page')
  expect(screen.queryByText('silabus.pdf')).toBeNull()
  selectRow('zadaci.pdf')
  expect(props.onSelect.mock.calls).toEqual([['R2']])
})

const otherRoot = { folders: [{ id: 'F5', name: 'Arhiva B' }], materials: [] }

it('S23 promena zajednice uklanja podatke A i učitava koren B', async () => {
  const props = libraryProps()
  const view = render(<MaterialsPicker {...props} />)
  await enterSession()
  const old = deferred()
  const current = deferred()
  props.source.read.mockReturnValueOnce(old.promise).mockReturnValueOnce(current.promise)
  view.rerender(<MaterialsPicker {...props} refreshKey={1} />)
  expect(screen.queryByRole('button', { name: 'Priloži' })).toBeNull()
  view.rerender(<MaterialsPicker {...props} guildId="B" refreshKey={1} />)
  expect(props.source.read.mock.calls.slice(3)).toEqual([['A', 'F3'], ['B', null]])
  expect(screen.queryByText(/Predavanja|Sesija|\.pdf/)).toBeNull()
  expect(screen.queryByRole('button')).toBeNull()
  await act(async () => current.resolve(otherRoot))
  await act(async () => old.resolve(files))
  expect(screen.getByRole('button', { name: 'Arhiva B' })).toBeTruthy()
  expect(screen.getAllByRole('listitem')).toHaveLength(1)
  expect(screen.queryByRole('alert')).toBeNull()
  expect(screen.queryByRole('button', { name: 'Priloži' })).toBeNull()
  expect(props.onSelect).not.toHaveBeenCalled()
})

it.each(['uspeh', 'forbidden'])('S24 A → B → A odbacuje staro čitanje: %s', async result => {
  const props = libraryProps()
  const old = deferred()
  props.source.read.mockReturnValueOnce(old.promise)
    .mockResolvedValueOnce(otherRoot)
    .mockResolvedValueOnce(root)
  const view = render(<MaterialsPicker {...props} />)
  view.rerender(<MaterialsPicker {...props} guildId="B" />)
  await screen.findByText('Arhiva B')
  view.rerender(<MaterialsPicker {...props} />)
  await screen.findByText('Predavanja')
  await act(async () => {
    if (result === 'uspeh') old.resolve({ folders: [empty], materials: [] })
    else old.reject(forbidden)
  })
  expect(props.source.read.mock.calls).toEqual([['A', null], ['B', null], ['A', null]])
  expect(screen.queryByRole('alert')).toBeNull()
  expect(screen.getAllByRole('listitem').map(row => row.textContent)).toEqual(['Predavanja', 'Vežbe'])
  expect(props.onSelect).not.toHaveBeenCalled()
})

it.each(['uspeh', 'folder_not_found'])('S24 dva osvežavanja F3, stariji ishod: %s', async result => {
  const props = libraryProps()
  const view = render(<MaterialsPicker {...props} />)
  await enterSession()
  const old = deferred()
  const current = deferred()
  props.source.read.mockReturnValueOnce(old.promise).mockReturnValueOnce(current.promise)
  view.rerender(<MaterialsPicker {...props} refreshKey={1} />)
  view.rerender(<MaterialsPicker {...props} refreshKey={2} />)

  function expectFresh() {
    expect(path().getByText('Sesija 1').getAttribute('aria-current')).toBe('page')
    expect(screen.getByText('uvod.pdf')).toBeTruthy()
    expect(screen.queryByText('zadaci.pdf')).toBeNull()
    expect(screen.getAllByRole('button', { name: 'Priloži' })).toHaveLength(1)
    expect(screen.queryByRole('alert')).toBeNull()
    expect(props.source.read.mock.calls.slice(3)).toEqual([['A', 'F3'], ['A', 'F3']])
    expect(props.onSelect).not.toHaveBeenCalled()
  }

  await act(async () => current.resolve({ folders: [], materials: [intro] }))
  expectFresh()
  await act(async () => {
    if (result === 'uspeh') old.resolve(files)
    else old.reject(missing)
  })
  expectFresh()
  selectRow('uvod.pdf')
  expect(props.onSelect.mock.calls).toEqual([['R1']])
})

it('S25 jezik i tema čuvaju otvoren folder i ne ponavljaju čitanje', async () => {
  const props = libraryProps()
  document.documentElement.setAttribute('data-theme', 'light')
  const view = render(<MaterialsPicker {...props} />)
  await enterSession()
  expect(path().getByText('Koren')).toBeTruthy()
  const light = getComputedStyle(screen.getByRole('region', { name: 'Materijali' })).getPropertyValue('--surface')
  expect(light).not.toBe('')
  document.documentElement.setAttribute('data-theme', 'dark')
  view.rerender(<MaterialsPicker {...props} language="en" />)
  expect(path().getByText('Root')).toBeTruthy()
  expect(path().getByText('Sesija 1').getAttribute('aria-current')).toBe('page')
  expect(screen.getAllByRole('button', { name: 'Attach' })).toHaveLength(2)
  expect(screen.queryByText('Priloži')).toBeNull()
  const picker = screen.getByRole('region', { name: 'Materials' })
  const dark = getComputedStyle(picker).getPropertyValue('--surface')
  expect(dark).not.toBe('')
  expect(dark).not.toBe(light)
  expect(picker.lang).toBe('en')
  expect(styles.picker).toBeTruthy()
  expect(picker.classList.contains(styles.picker)).toBe(true)
  expect(document.documentElement.getAttribute('data-theme')).toBe('dark')
  expect(localStorage.length).toBe(0)
  expect(props.source.read).toHaveBeenCalledTimes(3)
  expect(props.onSelect).not.toHaveBeenCalled()
})

it('S25 promena jezika prevodi učitavanje i zabranu bez novog pokušaja', async () => {
  const props = libraryProps()
  const current = deferred()
  props.source.read.mockReturnValueOnce(current.promise)
  const view = render(<MaterialsPicker {...props} language="en" />)
  expect(screen.getByRole('status').textContent).toBe('Loading…')
  await act(async () => current.reject(forbidden))
  expect(screen.getByRole('alert').textContent).toBe('Access denied')
  view.rerender(<MaterialsPicker {...props} />)
  expect(screen.getByRole('alert').textContent).toBe('Nemate pristup')
  expect(props.source.read).toHaveBeenCalledTimes(1)
})

it('S26 StrictMode zadržava poslednje čitanje i jedan izbor po kliku', async () => {
  const props = libraryProps()
  const reads: ReturnType<typeof deferred>[] = []
  props.source.read.mockImplementation(async (_, id) => {
    if (id !== null) return library[id]
    const pending = deferred()
    reads.push(pending)
    return pending.promise
  })
  render(<StrictMode><MaterialsPicker {...props} /></StrictMode>)
  expect(reads.length).toBeGreaterThan(1)
  await act(async () => reads.pop()!.resolve(root))
  await act(async () => {
    for (const old of reads) old.resolve(otherRoot)
  })
  expect(screen.getAllByRole('listitem').map(row => row.textContent)).toEqual(['Predavanja', 'Vežbe'])
  await enterSession()
  expect(screen.getAllByRole('listitem')).toHaveLength(2)
  expect(props.onSelect).not.toHaveBeenCalled()
  selectRow('zadaci.pdf')
  expect(props.onSelect.mock.calls).toEqual([['R2']])
})
