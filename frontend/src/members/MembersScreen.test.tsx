import { StrictMode, useState } from 'react'
import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { expect, it, vi } from 'vitest'
import MembersScreen from './MembersScreen'
import type { Member } from './types'

const members: readonly Member[] = [
  { id: 'U1', name: 'Ana', role: 'owner', online: true },
  { id: 'U2', name: 'Boris', role: 'administrator', online: true },
  { id: 'U3', name: 'Jelena', role: 'administrator', online: false },
  { id: 'U4', name: 'Marko', role: 'member', online: true },
  { id: 'U5', name: 'Sara', role: 'member', online: false },
]

function setup(actor = members[3]) {
  const source = {
    list: vi.fn(async (_guild: string) => members),
    changeRole: vi.fn(async () => {}),
    remove: vi.fn(async () => {}),
  }
  return {
    guildId: 'A',
    viewerId: actor.id,
    role: actor.role,
    roleVersion: 0,
    language: 'sr' as const,
    onAccessInvalidated: vi.fn(),
    source,
  }
}

it('S1 prikazuje članove iz A redom, sa njihovim ulogama i prisustvom', async () => {
  const props = setup()
  render(<MembersScreen {...props} />)
  const rows = await screen.findAllByRole('listitem')
  expect(props.source.list).toHaveBeenCalledWith('A')
  expect(rows.map(row => within(row).getByRole('heading').textContent))
    .toEqual(['Ana', 'Boris', 'Jelena', 'Marko', 'Sara'])
  const expected = [
    ['Vlasnik', 'Na mreži'],
    ['Administrator', 'Na mreži'],
    ['Administrator', 'Van mreže'],
    ['Član', 'Na mreži'],
    ['Član', 'Van mreže'],
  ]
  rows.forEach((row, index) => {
    for (const label of expected[index]) expect(within(row).getByText(label)).toBeTruthy()
  })
  expect(props.source.changeRole).not.toHaveBeenCalled()
  expect(props.source.remove).not.toHaveBeenCalled()
})

function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (error: unknown) => void
  const promise = new Promise<T>((success, failure) => {
    resolve = success
    reject = failure
  })
  return { promise, resolve, reject }
}

it('S11 prikazuje učitavanje dok se ne završi čitanje', async () => {
  const props = setup()
  const pending = deferred<readonly Member[]>()
  props.source.list.mockReturnValueOnce(pending.promise)
  render(<MembersScreen {...props} />)
  expect(screen.getByRole('status').textContent).toBe('Učitavanje članova…')
  expect(screen.queryAllByRole('listitem')).toHaveLength(0)
  expect(screen.queryByRole('button')).toBeNull()
  await act(async () => pending.resolve(members))
  expect(screen.queryByRole('status')).toBeNull()
  expect(screen.getAllByRole('listitem')).toHaveLength(5)
})

it('S2 zadržava svih pet članova kada niko nije na mreži', async () => {
  const props = setup()
  props.source.list.mockResolvedValueOnce(members.map(member => ({ ...member, online: false })))
  render(<MembersScreen {...props} />)
  const rows = await screen.findAllByRole('listitem')
  expect(rows).toHaveLength(5)
  for (const row of rows) expect(within(row).getByText('Van mreže')).toBeTruthy()
  expect(screen.queryByText('Na mreži')).toBeNull()
})

async function checkActions(viewer: Member, expected: string[][]) {
  const props = setup(viewer)
  render(<MembersScreen {...props} />)
  const rows = await screen.findAllByRole('listitem')
  expect(rows.map(row => within(row).queryAllByRole('button')
    .map(button => button.textContent).sort())).toEqual(expected)
  expect(props.source.changeRole).not.toHaveBeenCalled()
  expect(props.source.remove).not.toHaveBeenCalled()
}

it('S3 Član vidi svih pet redova bez komandi', async () => {
  await checkActions(members[3], [[], [], [], [], []])
})

const promote = 'Dodeli ulogu Administratora'
const demote = 'Oduzmi ulogu Administratora'
const remove = 'Ukloni člana'

it('S4 Vlasnik vidi samo odgovarajuće komande po redu', async () => {
  await checkActions(members[0], [
    [], [demote, remove], [demote, remove], [promote, remove], [promote, remove],
  ])
})

it('S7 Administrator može ukloniti samo dva obična Člana', async () => {
  await checkActions(members[1], [[], [], [], [remove], [remove]])
})

function row(name: string) {
  const item = screen.getByRole('heading', { name }).closest('li')
  if (!item) throw new Error('Nedostaje red člana ' + name)
  return within(item)
}

function click(name: string, label: string) {
  fireEvent.click(row(name).getByRole('button', { name: label }))
}

it('S5 dodela menja samo Marka nakon potvrđenog uspeha', async () => {
  const props = setup(members[0])
  const pending = deferred<void>()
  props.source.changeRole.mockReturnValueOnce(pending.promise)
  render(<MembersScreen {...props} />)
  await screen.findByText('Marko')
  click('Marko', promote)
  expect(props.source.changeRole).toHaveBeenCalledTimes(1)
  expect(props.source.changeRole).toHaveBeenCalledWith('A', 'U4', 'administrator')
  expect(row('Marko').getByText('Član')).toBeTruthy()
  await act(async () => pending.resolve())
  expect(row('Marko').getByText('Administrator')).toBeTruthy()
  expect(row('Marko').getByText('Na mreži')).toBeTruthy()
  expect(row('Marko').getByRole('button', { name: demote })).toBeTruthy()
  expect(row('Marko').queryByText(promote)).toBeNull()
  expect(row('Sara').getByText('Član')).toBeTruthy()
  expect(props.source.remove).not.toHaveBeenCalled()
})

it('S6 oduzimanje vraća Borisu ulogu Člana i zadržava njegov red', async () => {
  const props = setup(members[0])
  render(<MembersScreen {...props} />)
  await screen.findByText('Boris')
  click('Boris', demote)
  await row('Boris').findByText('Član')
  expect(props.source.changeRole).toHaveBeenCalledTimes(1)
  expect(props.source.changeRole).toHaveBeenCalledWith('A', 'U2', 'member')
  expect(row('Boris').getByRole('button', { name: promote })).toBeTruthy()
  expect(row('Boris').queryByText(demote)).toBeNull()
  expect(row('Jelena').getByText('Administrator')).toBeTruthy()
  expect(screen.getAllByRole('listitem')).toHaveLength(5)
  expect(props.source.remove).not.toHaveBeenCalled()
})

const confirm = 'Potvrdi uklanjanje'
const cancel = 'Odustani'

async function checkRemoval(actor: Member, target: Member) {
  const props = setup(actor)
  const pending = deferred<void>()
  props.source.remove.mockReturnValueOnce(pending.promise)
  render(<MembersScreen {...props} />)
  await screen.findByText(target.name)
  click(target.name, remove)
  expect(props.source.remove).not.toHaveBeenCalled()
  expect(row(target.name).getByText('Ukloniti člana ' + target.name + '?')).toBeTruthy()
  click(target.name, confirm)
  expect(props.source.remove).toHaveBeenCalledTimes(1)
  expect(props.source.remove).toHaveBeenCalledWith('A', target.id)
  expect(screen.getAllByRole('listitem')).toHaveLength(5)
  await act(async () => pending.resolve())
  expect(screen.getAllByRole('heading', { level: 3 }).map(h => h.textContent))
    .toEqual(members.filter(item => item.id !== target.id).map(item => item.name))
  expect(props.source.changeRole).not.toHaveBeenCalled()
}

it('S8 Administrator uklanja Saru van mreže tek posle potvrde', async () => {
  await checkRemoval(members[1], members[4])
})

it.each([members[2], members[3]])('S9 Vlasnik uklanja samo izabrani red $name', async target => {
  await checkRemoval(members[0], target)
})

it('S21 odustajanje zatvara potvrdu bez uklanjanja', async () => {
  const props = setup(members[1])
  render(<MembersScreen {...props} />)
  await screen.findByText('Sara')
  click('Sara', remove)
  expect(row('Sara').getByText('Ukloniti člana Sara?')).toBeTruthy()
  click('Sara', cancel)
  expect(screen.queryByText(confirm)).toBeNull()
  expect(row('Sara').getByRole('button', { name: remove })).toBeTruthy()
  expect(screen.getAllByRole('listitem')).toHaveLength(5)
  expect(props.source.remove).not.toHaveBeenCalled()
})

it.each(['promote', 'remove'] as const)('S12 %s ne dopušta drugi upis u istom redu', async action => {
  const props = setup(members[0])
  const { changeRole, remove: removeMember } = props.source
  const pending = deferred<void>()
  const removing = action === 'remove'
  const command = removing ? removeMember : changeRole
  command.mockReturnValueOnce(pending.promise)
  render(<MembersScreen {...props} />)
  await screen.findByText('Sara')
  if (removing) click('Sara', remove)
  const button = row('Sara').getByRole('button', { name: removing ? confirm : promote })
  fireEvent.click(button)
  fireEvent.click(button)
  expect(command).toHaveBeenCalledTimes(1)
  expect(row('Sara').getByRole('status').textContent).toBe('Obrada…')
  for (const other of row('Sara').queryAllByRole('button')) {
    expect((other as HTMLButtonElement).disabled).toBe(true)
    fireEvent.click(other)
  }
  expect(row('Sara').getByText('Član')).toBeTruthy()
  expect(removing ? changeRole : removeMember).not.toHaveBeenCalled()
  await act(async () => pending.resolve())
  expect(command).toHaveBeenCalledTimes(1)
  expect(screen.queryByText('Obrada…')).toBeNull()
  if (removing) expect(screen.queryByText('Sara')).toBeNull()
  else expect(row('Sara').getByText('Administrator')).toBeTruthy()
})

it('S17 dva ista imena ne spajaju identitete pri dodeli', async () => {
  const props = setup(members[0])
  props.source.list.mockResolvedValueOnce(members.map(item =>
    item.id === 'U5' ? { ...item, name: 'Marko' } : item))
  render(<MembersScreen {...props} />)
  const rows = await screen.findAllByRole('listitem')
  expect(screen.getAllByText('Marko')).toHaveLength(2)
  fireEvent.click(within(rows[4]).getByRole('button', { name: promote }))
  await within(rows[4]).findByText('Administrator')
  expect(within(rows[3]).getByText('Član')).toBeTruthy()
  expect(props.source.changeRole).toHaveBeenCalledTimes(1)
  expect(props.source.changeRole).toHaveBeenCalledWith('A', 'U5', 'administrator')
})

const forbidden = { code: 'forbidden', status: 403, detail: 'Test' }

function expectNoMembers() {
  expect(screen.queryAllByRole('listitem', { hidden: true })).toHaveLength(0)
  expect(screen.queryAllByRole('button', { hidden: true })).toHaveLength(0)
  expect(document.body.textContent).not.toMatch(/Ana|Boris|Jelena|Marko|Sara|Na mreži|Van mreže|Vlasnik|Administrator/)
}

it('S10 zabranjeno prvo čitanje ne otkriva članove', async () => {
  const props = setup()
  props.source.list.mockRejectedValueOnce(forbidden)
  render(<MembersScreen {...props} />)
  expect((await screen.findByRole('alert')).textContent).toBe('Nemate pristup')
  expectNoMembers()
  expect(props.source.list).toHaveBeenCalledTimes(1)
  expect(props.source.changeRole).not.toHaveBeenCalled()
  expect(props.source.remove).not.toHaveBeenCalled()
})

it('S15 zabrana pri novom čitanju uklanja raniji sadržaj i potvrdu', async () => {
  const props = setup(members[1])
  const view = render(<MembersScreen {...props} />)
  await screen.findByText('Sara')
  click('Sara', remove)
  expect(screen.getByText(confirm)).toBeTruthy()
  props.source.list.mockRejectedValueOnce(forbidden)
  view.rerender(<MembersScreen {...props} refreshKey={1} />)
  expect((await screen.findByRole('alert')).textContent).toBe('Nemate pristup')
  expectNoMembers()
  expect(props.source.list).toHaveBeenCalledTimes(2)
  expect(props.source.remove).not.toHaveBeenCalled()
})

const unavailable = { code: 'database_unavailable', status: 503 }
const temporary = 'Privremena greška. Pokušajte ponovo.'

function runCommand(action: 'promote' | 'remove') {
  if (action === 'promote') click('Sara', promote)
  else {
    click('Sara', remove)
    click('Sara', confirm)
  }
}

it.each([
  ['promote', forbidden],
  ['remove', unavailable],
] as const)('S13 odbijena komanda %s ukida stare podatke i zahteva sveža prava', async (action, failure) => {
  const props = setup(members[0])
  const next = deferred<readonly Member[]>()
  const command = action === 'promote' ? props.source.changeRole : props.source.remove
  command.mockRejectedValueOnce(forbidden)
  render(<MembersScreen {...props} />)
  await screen.findByText('Sara')
  props.source.list.mockReturnValueOnce(next.promise)
  runCommand(action)
  expect((await screen.findByRole('alert')).textContent).toBe('Nemate pristup')
  expectNoMembers()
  expect(props.onAccessInvalidated).toHaveBeenCalledTimes(1)
  expect(props.onAccessInvalidated).toHaveBeenCalledWith('A', 'U1')
  expect(props.source.list).toHaveBeenCalledTimes(2)
  await act(async () => next.reject(failure))
  expect(screen.getByRole('alert').textContent)
    .toBe(failure === forbidden ? 'Nemate pristup' : temporary)
  expectNoMembers()
  expect(command).toHaveBeenCalledTimes(1)
  expect(props.source.list).toHaveBeenCalledTimes(2)
})

it.each(['promote', 'remove'] as const)('S14 privremeni kvar za %s čuva red do novog pokušaja', async action => {
  const props = setup(members[0])
  const command = action === 'promote' ? props.source.changeRole : props.source.remove
  command.mockRejectedValueOnce(unavailable)
  render(<MembersScreen {...props} />)
  await screen.findByText('Sara')
  runCommand(action)
  expect((await row('Sara').findByRole('alert')).textContent).toBe(temporary)
  expect(row('Sara').getByText('Član')).toBeTruthy()
  expect(row('Sara').queryByRole('status')).toBeNull()
  expect(command).toHaveBeenCalledTimes(1)
  expect(props.onAccessInvalidated).not.toHaveBeenCalled()
  runCommand(action)
  await waitFor(() => expect(screen.queryByRole('status')).toBeNull())
  expect(command).toHaveBeenCalledTimes(2)
  expect(screen.queryByRole('alert')).toBeNull()
  if (action === 'remove') expect(screen.queryByText('Sara')).toBeNull()
  else expect(row('Sara').getByText('Administrator')).toBeTruthy()
})

it('S24 sveža lista ne vraća stare privilegije pre potvrde uloge', async () => {
  const props = setup(members[1])
  props.source.remove.mockRejectedValueOnce(forbidden)
  const view = render(<MembersScreen {...props} roleVersion={1} />)
  await screen.findByText('Sara')
  // Akter nije na sledećoj stranici. Čitanje ne dokazuje member.manage.
  props.source.list.mockResolvedValueOnce([members[4], members[3]])
  runCommand('remove')
  await waitFor(() => expect(screen.getAllByRole('listitem')).toHaveLength(2))
  expect(screen.queryAllByRole('button')).toHaveLength(0)
  view.rerender(<MembersScreen {...props} refreshKey={2} roleVersion={1} />)
  await screen.findByText('Sara')
  expect(screen.queryAllByRole('button')).toHaveLength(0)
  view.rerender(<MembersScreen {...props} refreshKey={2} roleVersion={2} />)
  expect(row('Sara').getByRole('button', { name: remove })).toBeTruthy()
  expect(screen.queryByText(promote)).toBeNull()
  expect(props.source.remove).toHaveBeenCalledTimes(1)
})

it('S24 potvrda prava pre odbijanja komande ne ukida kasniju zabranu', async () => {
  const props = setup(members[1])
  const pending = deferred<void>()
  props.source.remove.mockReturnValueOnce(pending.promise)
  const view = render(<MembersScreen {...props} />)
  await screen.findByText('Sara')
  runCommand('remove')
  view.rerender(<MembersScreen {...props} roleVersion={1} />)
  await act(async () => pending.reject(forbidden))
  expect(props.onAccessInvalidated).toHaveBeenCalledTimes(1)
  expect(props.source.list).toHaveBeenCalledTimes(2)
  expect(row('Sara').getByText('Član')).toBeTruthy()
  expect(screen.queryAllByRole('button')).toHaveLength(0)
  expect(screen.getByRole('alert').textContent).toBe('Nemate pristup')
  view.rerender(<MembersScreen {...props} roleVersion={2} />)
  expect(row('Sara').getByRole('button', { name: remove })).toBeTruthy()
  expect(screen.queryByRole('alert')).toBeNull()
  expect(props.source.remove).toHaveBeenCalledTimes(1)
})

it('S26 izgubljeno pravo zatvara potvrdu i posle povratka uloge', async () => {
  const props = setup(members[1])
  const view = render(<MembersScreen {...props} />)
  await screen.findByText('Sara')
  click('Sara', remove)
  expect(screen.getByText(confirm)).toBeTruthy()
  view.rerender(<MembersScreen {...props} role="member" roleVersion={1} />)
  expect(row('Boris').getByText('Član')).toBeTruthy()
  expect(screen.getAllByRole('listitem')).toHaveLength(5)
  expect(screen.queryAllByRole('button')).toHaveLength(0)
  expect(screen.queryByText('Ukloniti člana Sara?')).toBeNull()
  view.rerender(<MembersScreen {...props} roleVersion={2} />)
  expect(row('Boris').getByText('Administrator')).toBeTruthy()
  expect(screen.queryByText(confirm)).toBeNull()
  expect(row('Sara').getByRole('button', { name: remove })).toBeTruthy()
  expect(props.source.remove).not.toHaveBeenCalled()
})

const groupB: readonly Member[] = [
  { id: 'U2', name: 'Boris', role: 'member', online: true },
  { id: 'U5', name: 'Sanja', role: 'member', online: false },
]

it('S16 kasni odgovor A ne menja redove i prava u B', async () => {
  const props = setup(members[1])
  const old = deferred<readonly Member[]>()
  props.source.list.mockReturnValueOnce(old.promise).mockResolvedValueOnce(groupB)
  const view = render(<MembersScreen {...props} />)
  view.rerender(<MembersScreen {...props} guildId="B" role="member" />)
  await screen.findByText('Sanja')
  expect(props.source.list).toHaveBeenLastCalledWith('B')
  await act(async () => old.resolve(members))
  expect(screen.queryByText('Sara')).toBeNull()
  expect(screen.getByText('Sanja')).toBeTruthy()
  expect(screen.queryByRole('button')).toBeNull()
})

it('S22 StrictMode zadržava poslednje čitanje i ne duplira komande', async () => {
  const props = setup(members[0])
  const reads: ReturnType<typeof deferred<readonly Member[]>>[] = []
  props.source.list.mockImplementation(() => {
    const request = deferred<readonly Member[]>()
    reads.push(request)
    return request.promise
  })
  render(<StrictMode><MembersScreen {...props} /></StrictMode>)
  const latest = reads.pop()!
  await act(async () => latest.resolve(members))
  expect(screen.getAllByRole('listitem')).toHaveLength(5)
  await act(async () => {
    for (const old of reads.reverse()) old.resolve(groupB)
  })
  expect(screen.getAllByRole('listitem')).toHaveLength(5)
  expect(screen.queryByText('Sanja')).toBeNull()
  expect(props.source.changeRole).not.toHaveBeenCalled()
  expect(props.source.remove).not.toHaveBeenCalled()
  click('Marko', promote)
  await row('Marko').findByText('Administrator')
  expect(props.source.changeRole).toHaveBeenCalledTimes(1)
})

it.each([
  ['promote', 'success'],
  ['promote', 'forbidden'],
  ['remove', 'success'],
  ['remove', 'unavailable'],
] as const)('S23 zakasneli %s iz A sa ishodom %s ne utiče na B', async (action, outcome) => {
  const props = setup(members[0])
  const pending = deferred<void>()
  const command = action === 'promote' ? props.source.changeRole : props.source.remove
  command.mockReturnValueOnce(pending.promise)
  const view = render(<MembersScreen {...props} />)
  await screen.findByText('Sara')
  runCommand(action)
  expect(command).toHaveBeenCalledTimes(1)
  props.source.list.mockResolvedValueOnce(groupB)
  view.rerender(<MembersScreen {...props} guildId="B" role="administrator" />)
  expectNoMembers()
  await screen.findByText('Sanja')
  click('Sanja', remove)
  await act(async () => {
    if (outcome === 'success') pending.resolve()
    else pending.reject(outcome === 'forbidden' ? forbidden : unavailable)
  })
  expect(props.onAccessInvalidated).not.toHaveBeenCalled()
  expect(screen.queryByRole('alert')).toBeNull()
  expect(row('Sanja').getByText('Član')).toBeTruthy()
  expect(row('Sanja').getByText(confirm)).toBeTruthy()
  expect(props.source.list).toHaveBeenCalledTimes(2)
  expect(command).toHaveBeenCalledTimes(1)
})

it.each(['success', 'forbidden'])('S27 A → B → A čuva noviji ishod %s', async result => {
  const props = setup(members[1])
  const old = deferred<readonly Member[]>()
  props.source.list.mockReturnValueOnce(old.promise).mockResolvedValueOnce(groupB)
  const view = render(<MembersScreen {...props} />)
  view.rerender(<MembersScreen {...props} guildId="B" role="member" />)
  await screen.findByText('Sanja')
  if (result === 'success') props.source.list.mockResolvedValueOnce([members[3]])
  else props.source.list.mockRejectedValueOnce(forbidden)
  view.rerender(<MembersScreen {...props} />)
  if (result === 'success') await screen.findByText('Marko')
  else await screen.findByText('Nemate pristup')
  await act(async () => old.resolve(members))
  expect(props.source.list.mock.calls).toEqual([['A'], ['B'], ['A']])
  if (result === 'success') {
    expect(screen.getAllByRole('listitem')).toHaveLength(1)
    expect(row('Marko').getByText(remove)).toBeTruthy()
  } else {
    expectNoMembers()
    expect(screen.getByRole('alert').textContent).toBe('Nemate pristup')
  }
})

it('S18 promena jezika i teme prevodi postojeći prikaz bez novog čitanja', async () => {
  const props = setup(members[0])
  document.documentElement.dataset.theme = 'light'
  const view = render(<MembersScreen {...props} />)
  await screen.findByText('Sara')
  expect(screen.getByRole('heading', { name: 'Članovi' })).toBeTruthy()
  const section = screen.getByRole('list').closest('section')!
  const lightSurface = getComputedStyle(section).getPropertyValue('--surface')
  expect(lightSurface).not.toBe('')
  props.source.changeRole.mockRejectedValueOnce(unavailable)
  click('Marko', promote)
  await row('Marko').findByText(temporary)
  click('Sara', remove)
  document.documentElement.dataset.theme = 'dark'
  view.rerender(<MembersScreen {...props} language="en" />)
  expect(screen.getByRole('heading', { name: 'Members' })).toBeTruthy()
  expect(row('Ana').getByText('Owner')).toBeTruthy()
  expect(row('Marko').getByText('Member')).toBeTruthy()
  expect(row('Marko').getByText('Online')).toBeTruthy()
  expect(row('Sara').getByText('Offline')).toBeTruthy()
  expect(row('Marko').getByText('Make administrator')).toBeTruthy()
  expect(row('Jelena').getByText('Revoke administrator role')).toBeTruthy()
  expect(row('Marko').getByRole('alert').textContent).toBe('Temporary error. Please try again.')
  expect(row('Sara').getByText('Remove Sara?')).toBeTruthy()
  click('Sara', 'Cancel')
  expect(row('Sara').getByText('Remove member')).toBeTruthy()
  expect(document.documentElement.dataset.theme).toBe('dark')
  expect(screen.getByRole('list').className).not.toBe('')
  const darkSurface = getComputedStyle(section).getPropertyValue('--surface')
  expect(darkSurface).not.toBe('')
  expect(darkSurface).not.toBe(lightSurface)
  expect(props.source.list).toHaveBeenCalledTimes(1)
  expect(props.source.changeRole).toHaveBeenCalledTimes(1)
  expect(props.source.remove).not.toHaveBeenCalled()
  expect(localStorage.length).toBe(0)
})

it('S18 učitavanje i zabrana čitanja imaju odgovarajući jezik i pre prikaza liste', async () => {
  const props = setup()
  const pending = deferred<readonly Member[]>()
  props.source.list.mockReturnValueOnce(pending.promise)
  const view = render(<MembersScreen {...props} language="en" />)
  const loading = screen.getByRole('status')
  expect(loading.textContent).toBe('Loading members…')
  expect(loading.closest('[lang]')?.getAttribute('lang')).toBe('en')
  await act(async () => pending.reject(forbidden))
  const alert = screen.getByRole('alert')
  expect(alert.textContent).toBe('Access denied')
  expect(alert.closest('[lang]')?.getAttribute('lang')).toBe('en')
  view.rerender(<MembersScreen {...props} />)
  expect(screen.getByRole('alert').textContent).toBe('Nemate pristup')
  expect(screen.getByRole('alert').closest('[lang]')?.getAttribute('lang')).toBe('sr')
  expect(props.source.list).toHaveBeenCalledTimes(1)
  expectNoMembers()
})

it('S19 novo uspešno čitanje zamenjuje privremenu grešku', async () => {
  const props = setup()
  props.source.list.mockRejectedValueOnce(unavailable)
  const view = render(<MembersScreen {...props} />)
  expect((await screen.findByRole('alert')).textContent).toBe(temporary)
  expectNoMembers()
  view.rerender(<MembersScreen {...props} refreshKey={1} />)
  await screen.findByText('Jelena')
  expect(screen.queryByRole('alert')).toBeNull()
  expect(screen.getAllByRole('listitem')).toHaveLength(5)
  expect(props.source.list.mock.calls).toEqual([['A'], ['A']])
  expect(props.source.changeRole).not.toHaveBeenCalled()
  expect(props.source.remove).not.toHaveBeenCalled()
})

it('S19 novi izvor za istu zajednicu zamenjuje prethodnu grešku čitanja', async () => {
  const props = setup()
  props.source.list.mockRejectedValueOnce(unavailable)
  const view = render(<MembersScreen {...props} />)
  expect((await screen.findByRole('alert')).textContent).toBe(temporary)
  const { source } = setup()
  view.rerender(<MembersScreen {...props} source={source} />)
  await screen.findByText('Sara')
  expect(screen.queryByRole('alert')).toBeNull()
  expect(source.list.mock.calls).toEqual([['A']])
  expect(source.remove).not.toHaveBeenCalled()
  expect(source.changeRole).not.toHaveBeenCalled()
})

it('S25 tastaturni fokus ne šalje komandu, potvrda je vezana za člana', async () => {
  const props = setup(members[0])
  render(<MembersScreen {...props} />)
  await screen.findByText('Sara')
  const target = row('Sara')
  expect(target.getByText('Van mreže')).toBeTruthy()
  const button = target.getByRole('button', { name: remove })
  button.focus()
  expect(document.activeElement).toBe(button)
  expect(button.tabIndex).toBe(0)
  expect(screen.queryByText(confirm)).toBeNull()
  fireEvent.click(button)
  const group = target.getByRole('group', { name: 'Ukloniti člana Sara?' })
  const back = within(group).getByRole('button', { name: cancel })
  expect(document.activeElement).toBe(back)
  fireEvent.click(back)
  expect(document.activeElement).toBe(target.getByRole('button', { name: remove }))
  expect(props.source.remove).not.toHaveBeenCalled()
  expect(props.source.changeRole).not.toHaveBeenCalled()
})

// Roditelj može potvrditi prava već u prvom mikroposlu posle zabrane.
function renderWithQuickConfirmation(action: 'remove' | 'promote') {
  const props = setup(action === 'remove' ? members[1] : members[0])
  const command = action === 'remove' ? props.source.remove : props.source.changeRole
  command.mockRejectedValueOnce(forbidden)
  const next = deferred<readonly Member[]>()
  props.source.list.mockResolvedValueOnce(members).mockReturnValueOnce(next.promise)

  type Options = { guildId?: string, language?: 'sr' | 'en' }

  function Parent({ guildId = 'A', language = 'sr' }: Options) {
    const [version, setVersion] = useState(0)
    return (
      <MembersScreen
        {...props}
        guildId={guildId}
        language={language}
        roleVersion={version}
        onAccessInvalidated={(guildId, viewerId) => {
          props.onAccessInvalidated(guildId, viewerId)
          Promise.resolve().then(() => setVersion(1))
        }}
      />
    )
  }

  const view = render(<Parent />)
  const update = (options: Options) => view.rerender(<Parent {...options} />)
  return { props, next, command, update }
}

it.each(['remove', 'promote'] as const)('S13a brza potvrda prava ne skriva odbijanje za %s', async action => {
  const { props, next, command } = renderWithQuickConfirmation(action)
  await screen.findByText('Sara')
  runCommand(action)
  await waitFor(() => expect(props.source.list).toHaveBeenCalledTimes(2))
  expectNoMembers()
  expect(props.onAccessInvalidated.mock.calls).toEqual([['A', props.viewerId]])
  expect(screen.queryByRole('alert')?.textContent).toBe('Nemate pristup')
  await act(async () => next.resolve([members[4]]))
  expect(screen.getByRole('alert').textContent).toBe('Nemate pristup')
  expect(screen.getAllByRole('listitem')).toHaveLength(1)
  expect(row('Sara').getByText('Član')).toBeTruthy()
  expect(row('Sara').getAllByRole('button').map(button => button.textContent).sort())
    .toEqual(action === 'remove' ? [remove] : [promote, remove])
  expect(command).toHaveBeenCalledTimes(1)
  expect(action === 'remove' ? props.source.changeRole : props.source.remove).not.toHaveBeenCalled()
  expect(props.source.list.mock.calls).toEqual([['A'], ['A']])
})

const failedRemoval = 'Uklanjanje člana nije uspelo.'
const failedRoleChange = 'Promena uloge nije uspela.'

it.each([
  ['rights', 'administrator', 'sr'],
  ['rights', 'member', 'en'],
  ['list', 'administrator', 'en'],
  ['list', 'member', 'sr'],
] as const)('S24a prvo stiže %s, potvrđena uloga %s, jezik %s', async (first, role, language) => {
  const props = setup(members[1])
  const next = deferred<readonly Member[]>()
  props.source.remove.mockRejectedValueOnce(forbidden)
  props.source.list.mockResolvedValueOnce(members).mockReturnValueOnce(next.promise)
  const view = render(<MembersScreen {...props} />)
  await screen.findByText('Sara')
  runCommand('remove')
  await screen.findByRole('alert')
  expectNoMembers()

  const confirmRole = () => view.rerender(
    <MembersScreen {...props} roleVersion={1} role={role} language={language} />,
  )
  if (first === 'rights') {
    confirmRole()
    expectNoMembers()
  }
  await act(async () => next.resolve([members[4]]))
  expect(row('Sara').getByText(first === 'rights' && language === 'en' ? 'Member' : 'Član')).toBeTruthy()
  if (first === 'list') {
    expect(screen.queryByRole('button')).toBeNull()
    expect(screen.getByRole('alert').textContent).toBe('Nemate pristup')
    expect(screen.getByText(failedRemoval)).toBeTruthy()
    confirmRole()
    expect(screen.queryByRole('alert')).toBeNull()
    expect(screen.queryByText(failedRemoval)).toBeNull()
  } else {
    expect(screen.getByRole('alert').textContent).toBe(language === 'en' ? 'Access denied' : 'Nemate pristup')
    expect(screen.getByText(language === 'en' ? 'Could not remove the member.' : failedRemoval)).toBeTruthy()
  }
  const buttons = screen.queryAllByRole('button').map(button => button.textContent)
  expect(buttons).toEqual(role === 'member' ? [] : [language === 'en' ? 'Remove member' : remove])
  expect(props.source.list.mock.calls).toEqual([['A'], ['A']])
  expect(props.onAccessInvalidated).toHaveBeenCalledTimes(1)
  expect(props.source.remove.mock.calls).toEqual([['A', 'U5']])
  expect(props.source.changeRole).not.toHaveBeenCalled()
})

it('S24a nova komanda zatvara prethodno odbijanje bez automatskog ponavljanja', async () => {
  const { props, next, command } = renderWithQuickConfirmation('promote')
  await screen.findByText('Sara')
  runCommand('promote')
  await waitFor(() => expect(props.source.list).toHaveBeenCalledTimes(2))
  await act(async () => next.resolve([members[4]]))
  expect(screen.getByRole('alert').textContent).toBe('Nemate pristup')
  expect(command).toHaveBeenCalledTimes(1)
  const retry = deferred<void>()
  command.mockReturnValueOnce(retry.promise)
  click('Sara', promote)
  expect(screen.queryByRole('alert')).toBeNull()
  expect(screen.queryByText(failedRoleChange)).toBeNull()
  expect(row('Sara').getByText('Član')).toBeTruthy()
  await act(async () => retry.resolve())
  expect(row('Sara').getByText('Administrator')).toBeTruthy()
  expect(command).toHaveBeenCalledTimes(2)
  expect(props.source.remove).not.toHaveBeenCalled()
})

it('S24a namerno osvežavanje zatvara odbijanje posle brze potvrde prava', async () => {
  const props = setup(members[1])
  const next = deferred<readonly Member[]>()
  props.source.remove.mockRejectedValueOnce(forbidden)
  props.source.list.mockResolvedValueOnce(members).mockReturnValueOnce(next.promise)
  const view = render(<MembersScreen {...props} />)
  await screen.findByText('Sara')
  runCommand('remove')
  await screen.findByRole('alert')
  view.rerender(<MembersScreen {...props} roleVersion={1} />)
  await act(async () => next.resolve([members[4]]))
  expect(screen.getByRole('alert').textContent).toBe('Nemate pristup')
  view.rerender(<MembersScreen {...props} roleVersion={1} refreshKey={1} />)
  expectNoMembers()
  await screen.findByText('Marko')
  expect(screen.queryByRole('alert')).toBeNull()
  expect(screen.queryByText(failedRemoval)).toBeNull()
  expect(props.source.list).toHaveBeenCalledTimes(3)
  expect(props.source.remove).toHaveBeenCalledTimes(1)
  // Povratak na početnu vrednost ključa je novo čitanje.
  view.rerender(<MembersScreen {...props} roleVersion={1} />)
  await screen.findByText('Marko')
  expect(screen.queryByRole('alert')).toBeNull()
  expect(props.source.list).toHaveBeenCalledTimes(4)
  expect(props.source.remove).toHaveBeenCalledTimes(1)
})

it.each([
  ['remove', forbidden, 'Nemate pristup'],
  ['promote', unavailable, temporary],
] as const)('S13b posle brze potvrde i %s ostaje samo greška čitanja %s', async (action, failure, message) => {
  const { props, next, command } = renderWithQuickConfirmation(action)
  await screen.findByText('Sara')
  runCommand(action)
  const description = action === 'remove' ? failedRemoval : failedRoleChange
  await screen.findByText(description)
  expectNoMembers()
  await act(async () => next.reject(failure))
  expect(screen.getByRole('alert').textContent).toBe(message)
  expect(screen.queryByText(description)).toBeNull()
  expect(screen.queryByRole('status')).toBeNull()
  expectNoMembers()
  expect(props.source.list.mock.calls).toEqual([['A'], ['A']])
  expect(props.onAccessInvalidated).toHaveBeenCalledTimes(1)
  expect(command).toHaveBeenCalledTimes(1)
  expect(action === 'remove' ? props.source.changeRole : props.source.remove).not.toHaveBeenCalled()
})

it.each(['success', 'forbidden', 'unavailable'])('S23a B odbacuje odbijanje i zakasnelo čitanje A sa ishodom %s', async outcome => {
  const { props, next, update } = renderWithQuickConfirmation('remove')
  await screen.findByText('Sara')
  runCommand('remove')
  await screen.findByText(failedRemoval)
  expect(screen.getByRole('alert').textContent).toBe('Nemate pristup')
  expectNoMembers()

  props.source.list.mockResolvedValueOnce([members[1], groupB[1]])
  update({ guildId: 'B' })
  expect(screen.queryByRole('alert')).toBeNull()
  expect(screen.queryByText(failedRemoval)).toBeNull()
  expectNoMembers()
  await screen.findByText('Sanja')
  click('Sanja', remove)
  await act(async () => {
    if (outcome === 'success') next.resolve(members)
    else next.reject(outcome === 'forbidden' ? forbidden : unavailable)
  })
  expect(screen.getAllByRole('listitem')).toHaveLength(2)
  expect(screen.queryByText('Sara')).toBeNull()
  expect(screen.queryByRole('alert')).toBeNull()
  expect(screen.queryByText(failedRemoval)).toBeNull()
  expect(row('Sanja').getByText(confirm)).toBeTruthy()
  expect(props.source.list.mock.calls).toEqual([['A'], ['A'], ['B']])
  expect(props.onAccessInvalidated.mock.calls).toEqual([['A', 'U2']])
  expect(props.source.remove.mock.calls).toEqual([['A', 'U5']])
  expect(props.source.changeRole).not.toHaveBeenCalled()
})

it.each([
  ['remove', failedRemoval, 'Could not remove the member.'],
  ['promote', failedRoleChange, 'Could not change the role.'],
] as const)('S25 upozorenje za %s imenuje odbijenu radnju u oba jezika', async (action, sr, en) => {
  const { props, next, command, update } = renderWithQuickConfirmation(action)
  await screen.findByText('Sara')
  runCommand(action)
  await screen.findByText(sr)
  const alert = screen.getByRole('alert', { name: sr })
  expect(alert.textContent).toBe('Nemate pristup')
  expect(alert.closest('[lang]')?.getAttribute('lang')).toBe('sr')
  expectNoMembers()
  await act(async () => next.resolve([members[4]]))
  // Dolazak liste nije drugo odbijanje iste komande.
  expect(screen.getByRole('alert')).toBe(alert)
  update({ language: 'en' })
  const translated = screen.getByRole('alert', { name: en })
  expect(translated.textContent).toBe('Access denied')
  expect(translated.closest('[lang]')?.getAttribute('lang')).toBe('en')
  expect(screen.getByText(en)).toBeTruthy()
  expect(screen.queryByText(sr)).toBeNull()
  expect(screen.getAllByRole('alert')).toHaveLength(1)
  expect(screen.getByRole('list').closest('[aria-live], [role="alert"], [role="status"]')).toBeNull()
  expect(row('Sara').getByText('Member')).toBeTruthy()
  expect(props.source.list).toHaveBeenCalledTimes(2)
  expect(command).toHaveBeenCalledTimes(1)
  expect(props.onAccessInvalidated).toHaveBeenCalledTimes(1)
})
