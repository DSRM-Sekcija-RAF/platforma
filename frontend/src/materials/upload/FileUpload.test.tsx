import { StrictMode } from 'react'
import { act, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import FileUpload from './FileUpload'
import type { UploadSource, UploadStatus } from './types'

function setup() {
  return {
    language: 'sr' as const,
    guildId: 'A',
    viewerId: 'member',
    folderId: 'F1',
    source: {
      start: vi.fn<UploadSource['start']>(),
      read: vi.fn<UploadSource['read']>(),
      complete: vi.fn<UploadSource['complete']>(),
      transfer: vi.fn<UploadSource['transfer']>(),
      subscribe: vi.fn<UploadSource['subscribe']>(),
    },
    onReady: vi.fn(),
  }
}

function picker() {
  return screen.getByLabelText<HTMLInputElement>('Izaberi fajl')
}

function expectUnavailable() {
  expect(screen.queryByText(/Dostupno za prilog/)).toBeNull()
}

it('S1 izbor je dostupan bez započetog prenosa', () => {
  const props = setup()
  render(<FileUpload {...props} />)
  expect(picker().type).toBe('file')
  expect(picker().disabled).toBe(false)
  expect(screen.queryByRole('progressbar')).toBeNull()
  expect(screen.queryByRole('alert')).toBeNull()
  expect(screen.queryByRole('status')).toBeNull()
  expectUnavailable()
  for (const operation of Object.values(props.source)) expect(operation).not.toHaveBeenCalled()
  expect(props.onReady).not.toHaveBeenCalled()
})

function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (reason: unknown) => void
  const promise = new Promise<T>((ok, fail) => { resolve = ok; reject = fail })
  return { promise, resolve, reject }
}

const file = new File(['sadržaj'], 'predavanje-05.pdf', { type: 'application/pdf' })
const upload = { upload_id: 'U1', upload_url: 'https://blob.invalid/first' }

function pending() {
  const props = setup()
  const put = deferred<void>()
  props.source.start.mockResolvedValue(upload)
  props.source.transfer.mockReturnValue(put.promise)
  return { props, source: props.source, put }
}

async function select(selected = file) {
  await act(async () => { fireEvent.change(picker(), { target: { files: [selected] } }) })
}

async function drop(selected = file) {
  await act(async () => {
    fireEvent.drop(screen.getByRole('region', { name: 'Otpremanje fajla' }), {
      dataTransfer: { files: [selected] },
    })
  })
}

it.each([['izbor', select], ['prevlačenje', drop]] as const)('S2 S3 %s pokreće prenos izabranog fajla', async (_, choose) => {
  const { props, source } = pending()
  render(<FileUpload {...props} />)
  await choose()
  expect(source.start.mock.calls).toEqual([[file, 'A', 'F1']])
  expect(source.start.mock.calls[0][0]).toBe(file)
  expect(source.transfer).toHaveBeenCalledTimes(1)
  expect(source.transfer.mock.calls[0][0]).toBe(upload)
  expect(source.transfer.mock.calls[0][1]).toBe(file)
  expect(screen.getByText(file.name)).toBeTruthy()
  expect(screen.getByRole<HTMLProgressElement>('progressbar').value).toBe(0)
  expect(props.onReady).not.toHaveBeenCalled()
})

function expectProgress(percent: number) {
  const bar = screen.getByRole<HTMLProgressElement>('progressbar')
  expect(bar.value).toBe(percent)
  expect(bar.max).toBe(100)
  expect(screen.getByText(percent + '%')).toBeTruthy()
}

it('S4 S5 S6 napredak i drugi izbor ne pokreću complete pre uspešnog prenosa', async () => {
  const { props, source, put } = pending()
  source.complete.mockReturnValue(deferred<typeof verifying>().promise)
  render(<FileUpload {...props} />)
  await select()
  const other = new File(['b'], 'drugi.pdf')
  await drop(other)
  expect(picker().disabled).toBe(true)
  expect(source.start).toHaveBeenCalledTimes(1)
  expect(screen.getByText(file.name)).toBeTruthy()
  const progress = source.transfer.mock.calls[0][2]
  for (const percent of [0, 25, 64, 90, 100]) {
    act(() => progress(percent))
    expectProgress(percent)
    expect(source.complete).not.toHaveBeenCalled()
    expect(source.read).not.toHaveBeenCalled()
    expect(screen.queryByText(/Obrađuje se/)).toBeNull()
    expectUnavailable()
  }
  await act(async () => put.resolve())
  expect(source.complete.mock.calls).toEqual([['U1']])
  expect(screen.queryByText(/Obrađuje se/)).toBeNull()
  expect(source.read).not.toHaveBeenCalled()
  expect(props.onReady).not.toHaveBeenCalled()
  expectUnavailable()
})

const verifying = { status: 'verifying' } as const
const completed = { status: 'completed', resource_id: 'U1' } as const
const created = { name: 'resource.created', data: { guild_id: 'A', resource_id: 'U1' } } as const

function accepted() {
  const context = pending()
  const { source } = context
  const unsubscribe = vi.fn()
  source.subscribe.mockReturnValue(unsubscribe)
  source.complete.mockResolvedValue(verifying)
  source.read.mockResolvedValue({ ...verifying, upload_id: 'U1' })
  return { ...context, unsubscribe }
}

async function finishTransfer(put: ReturnType<typeof deferred<void>>) {
  await select()
  await act(async () => put.resolve())
}

function expectVerifying() {
  expect(screen.getByRole('status').textContent).toContain('Obrađuje se…')
  expect(screen.getByText(/Server proverava/)).toBeTruthy()
  expectUnavailable()
}

function expectReady(props: ReturnType<typeof setup>) {
  expect(screen.getAllByText(file.name)).toHaveLength(1)
  expect(screen.getByRole('status').textContent).toContain('✓')
  expect(screen.getByText(/Dostupno za prilog uz poruku/)).toBeTruthy()
  expect(screen.queryByText(/Obrađuje se/)).toBeNull()
  expect(props.onReady.mock.calls).toEqual([['U1']])
}

it('S7 S8 posle 202 samo resource.created potvrđuje materijal', async () => {
  const { props, source, put, unsubscribe } = accepted()
  render(<FileUpload {...props} />)
  await finishTransfer(put)
  expectVerifying()
  expect(props.onReady).not.toHaveBeenCalled()
  expect(source.subscribe).toHaveBeenCalledTimes(1)
  act(() => source.subscribe.mock.calls[0][0](created))
  expectReady(props)
  expect(unsubscribe).toHaveBeenCalledTimes(1)
})

it.each(['complete', 'WS'])('S9 S10 jedna potvrda preko %s bez duplikata', async path => {
  const { props, source, put } = accepted()
  if (path === 'complete') source.complete.mockResolvedValue(completed)
  render(<FileUpload {...props} />)
  await finishTransfer(put)
  if (path === 'WS') {
    const publish = source.subscribe.mock.calls[0][0]
    act(() => { publish(created); publish(created) })
  }
  expectReady(props)
  expect(source.complete).toHaveBeenCalledTimes(1)
  expect(source.read).not.toHaveBeenCalled()
})

const tooLarge = {
  status: 413, code: 'file_too_large', title: 'Prevelik fajl', detail: 'Odabrani PDF prelazi ograničenje zajednice.',
}

function click(name: string) {
  fireEvent.click(screen.getByRole('button', { name }))
}

it.each(['drugi.pdf', file.name])('S11 S12 S13 posle 413 čeka novi izbor %s', async name => {
  const { props, source } = pending()
  source.start.mockRejectedValueOnce(tooLarge)
  render(<FileUpload {...props} />)
  await select()
  expect(screen.getByRole('alert').textContent).toContain(tooLarge.detail)
  expect(screen.getByRole('alert').textContent).toContain('Prenos nije počeo')
  expect(screen.queryByRole('progressbar')).toBeNull()
  expectUnavailable()
  const open = vi.spyOn(picker(), 'click')
  click('Pokušaj ponovo')
  expect(open).toHaveBeenCalledTimes(1)
  expect(source.start).toHaveBeenCalledTimes(1)
  expect(source.transfer).not.toHaveBeenCalled()
  expect(source.complete).not.toHaveBeenCalled()
  expect(source.read).not.toHaveBeenCalled()
  expect(props.onReady).not.toHaveBeenCalled()
  const smaller = new File(['a'], name)
  await select(smaller)
  expect(source.start).toHaveBeenCalledTimes(2)
  expect(source.start.mock.calls[1][0]).toBe(smaller)
  expect(source.transfer).toHaveBeenCalledTimes(1)
  expect(source.transfer.mock.calls[0][1]).toBe(smaller)
  expect(screen.queryByRole('alert')).toBeNull()
  expect(screen.getByText(name)).toBeTruthy()
  expectProgress(0)
})

it('S11 S14 odustajanje i zatvaranje ne šalju prethodni fajl', async () => {
  const { props, source } = pending()
  source.start.mockRejectedValueOnce(tooLarge)
  render(<FileUpload {...props} />)
  await select()
  click('Pokušaj ponovo')
  fireEvent.change(picker(), { target: { files: [] } })
  click('Zatvori')
  expect(screen.queryByRole('alert')).toBeNull()
  expect(picker().disabled).toBe(false)
  expect(source.start).toHaveBeenCalledTimes(1)
  expect(source.transfer).not.toHaveBeenCalled()
})

afterEach(() => { vi.useRealTimers() })

function clock() {
  vi.useFakeTimers()
  return async (ms: number) => {
    await act(async () => { await vi.advanceTimersByTimeAsync(ms) })
  }
}

const processing = { ...verifying, upload_id: 'U1', expires_at: '2020-01-01T00:00:00Z' }
const success = { ...completed, upload_id: 'U1' }

it('S15 S16 S10 S21 bez WS potvrde čita do uspeha i ignoriše kasni WS', async () => {
  const tick = clock()
  const { props, source, put, unsubscribe } = accepted()
  source.read.mockResolvedValueOnce(processing).mockResolvedValueOnce(processing).mockResolvedValueOnce(success)
  render(<FileUpload {...props} />)
  await finishTransfer(put)
  const notify = source.subscribe.mock.calls[0][0]
  await tick(1999)
  expect(source.read).not.toHaveBeenCalled()
  await tick(1)
  expect(source.read.mock.calls).toEqual([['U1']])
  expectVerifying()
  await tick(2000)
  expectVerifying()
  expect(props.onReady).not.toHaveBeenCalled()
  await tick(2000)
  expectReady(props)
  expect(unsubscribe).toHaveBeenCalledTimes(1)
  act(() => notify(created))
  await tick(20000)
  expectReady(props)
  expect(source.read.mock.calls).toEqual([['U1'], ['U1'], ['U1']])
})

it('S17 HTTP 200 expired prekida praćenje i nudi novi pokušaj', async () => {
  const tick = clock()
  const { props, source, put, unsubscribe } = accepted()
  source.read.mockResolvedValue({ upload_id: 'U1', status: 'expired', failure_reason: 'hash_mismatch' })
  render(<FileUpload {...props} />)
  await finishTransfer(put)
  await tick(2000)
  expect(screen.getByRole('alert').textContent).toContain('Provera sadržaja nije uspela')
  expect(screen.getByRole('button', { name: 'Pokušaj ponovo' })).toBeTruthy()
  expect(unsubscribe).toHaveBeenCalledTimes(1)
  await tick(12000)
  expectUnavailable()
  expect(props.onReady).not.toHaveBeenCalled()
  expect(source.read.mock.calls).toEqual([['U1']])
})

it('S18 WS pre prvog intervala sprečava čitanje', async () => {
  const tick = clock()
  const { props, source, put } = accepted()
  render(<FileUpload {...props} />)
  await finishTransfer(put)
  await tick(1999)
  act(() => source.subscribe.mock.calls[0][0](created))
  await tick(10000)
  expectReady(props)
  expect(source.read).not.toHaveBeenCalled()
})

it('S18 S19 S20 nema preklapanja ni povratka u obradu posle uspeha', async () => {
  const tick = clock()
  const { props, source, put } = accepted()
  const first = deferred<typeof processing>()
  const second = deferred<typeof processing>()
  source.read.mockReturnValueOnce(first.promise).mockReturnValueOnce(second.promise)
  render(<FileUpload {...props} />)
  await finishTransfer(put)
  await tick(11000)
  expectVerifying()
  expect(source.read).toHaveBeenCalledTimes(1)
  await act(async () => first.resolve(processing))
  await tick(1999)
  expect(source.read).toHaveBeenCalledTimes(1)
  await tick(1)
  expect(source.read).toHaveBeenCalledTimes(2)
  act(() => source.subscribe.mock.calls[0][0](created))
  expectReady(props)
  await act(async () => second.resolve(processing))
  await tick(10000)
  expectReady(props)
  expect(source.read).toHaveBeenCalledTimes(2)
})

it('S18 S20 rani događaj propušten pre 202 nadoknađuje GET', async () => {
  const tick = clock()
  const { props, source, put } = accepted()
  const response = deferred<typeof verifying>()
  source.complete.mockReturnValue(response.promise)
  source.read.mockResolvedValue(success)
  render(<FileUpload {...props} />)
  await finishTransfer(put)
  expect(source.complete.mock.calls).toEqual([['U1']])
  expect(source.subscribe).not.toHaveBeenCalled()
  await act(async () => response.resolve(verifying))
  await tick(2000)
  expect(source.read.mock.calls).toEqual([['U1']])
  expectReady(props)
})

it.each([0, 2000])('S31 demontaža posle %i ms prekida praćenje', async elapsed => {
  const tick = clock()
  const { props, source, put, unsubscribe } = accepted()
  const read = deferred<typeof success>()
  source.read.mockReturnValue(read.promise)
  const view = render(<FileUpload {...props} />)
  await finishTransfer(put)
  const publish = source.subscribe.mock.calls[0][0]
  await tick(elapsed)
  const calls = elapsed === 0 ? 0 : 1
  expect(source.read).toHaveBeenCalledTimes(calls)
  view.unmount()
  expect(unsubscribe).toHaveBeenCalledTimes(1)
  await tick(10000)
  await act(async () => read.resolve(success))
  act(() => publish(created))
  expect(source.read).toHaveBeenCalledTimes(calls)
  expect(props.onReady).not.toHaveBeenCalled()
})

it.each([64, 100])('S36 greška prenosa na %i%% ostavlja izbor bez complete', async percent => {
  const { props, source, put } = pending()
  render(<FileUpload {...props} />)
  await select()
  act(() => source.transfer.mock.calls[0][2](percent))
  await act(async () => put.reject(new Error('PUT')))
  expect(screen.getByRole('alert').textContent).toContain('Prenos nije uspeo')
  expect(picker().disabled).toBe(false)
  expect(screen.queryByRole('progressbar')).toBeNull()
  expect(source.complete).not.toHaveBeenCalled()
  expect(source.read).not.toHaveBeenCalled()
  expect(props.onReady).not.toHaveBeenCalled()
  expectUnavailable()
})

const rejection = {
  name: 'upload.rejected',
  data: { guild_id: 'A', upload_id: 'U1', uploaded_by: 'member', reason: 'hash_mismatch' },
} as const

it('S22 odbijanje preko WS zaustavlja praćenje i nudi novi pokušaj', async () => {
  const tick = clock()
  const { props, source, put, unsubscribe } = accepted()
  render(<FileUpload {...props} />)
  await finishTransfer(put)
  act(() => source.subscribe.mock.calls[0][0](rejection))
  expect(screen.getByRole('alert').textContent).toContain('Provera sadržaja nije uspela')
  expect(screen.getByRole('button', { name: 'Pokušaj ponovo' })).toBeTruthy()
  await tick(5000)
  expect(source.read).not.toHaveBeenCalled()
  expect(unsubscribe).toHaveBeenCalledTimes(1)
  expect(props.onReady).not.toHaveBeenCalled()
})

it.each([
  ['size_mismatch', 'Veličina fajla se ne poklapa', true],
  ['content_missing', 'Sadržaj fajla nije pronađen', true],
  ['deadline_exceeded', 'Rok za otpremanje je istekao', true],
  ['access_revoked', 'Prijavite se ponovo i proverite pristup', false],
  ['target_folder_missing', 'Izaberite drugi folder', false],
] as const)('S22 S23 razlog %s određuje narednu radnju', async (reason, message, retry) => {
  const tick = clock()
  const { props, source, put } = accepted()
  source.read.mockResolvedValue({ upload_id: 'U1', status: 'expired', failure_reason: reason })
  render(<FileUpload {...props} />)
  await finishTransfer(put)
  await tick(10000)
  expect(screen.getByRole('alert').textContent).toContain(message)
  expect(!!screen.queryByRole('button', { name: 'Pokušaj ponovo' })).toBe(retry)
  expect(source.read).toHaveBeenCalledTimes(1)
  expect(source.start).toHaveBeenCalledTimes(1)
  expect(props.onReady).not.toHaveBeenCalled()
  expectUnavailable()
})

it('S22 S24 complete vrati upload_expired i detalj bez ponavljanja', async () => {
  const tick = clock()
  const { props, source, put } = accepted()
  const detail = 'Rok za ovaj dokument je prošao.'
  source.complete.mockRejectedValue({
    status: 410, code: 'upload_expired', detail, failure_reason: 'deadline_exceeded',
  })
  render(<FileUpload {...props} />)
  await finishTransfer(put)
  expect(screen.getByRole('alert').textContent).toContain(detail)
  expect(picker().disabled).toBe(false)
  await tick(6000)
  expect(source.subscribe).not.toHaveBeenCalled()
  expect(source.read).not.toHaveBeenCalled()
  expect(source.complete.mock.calls).toEqual([['U1']])
  expect(props.onReady).not.toHaveBeenCalled()
})

it('S25 privremene greške ponavljaju samo GET uz rast i reset razmaka', async () => {
  const tick = clock()
  const { props, source, put } = accepted()
  source.read
    .mockRejectedValueOnce(new TypeError('offline'))
    .mockRejectedValueOnce({ status: 500, code: 'internal_error' })
    .mockRejectedValueOnce({ status: 503, code: 'database_unavailable' })
    .mockRejectedValueOnce({ status: 503, code: 'storage_unavailable' })
    .mockRejectedValueOnce(new TypeError('offline'))
    .mockResolvedValueOnce({ ...verifying, upload_id: 'U1' })
    .mockResolvedValueOnce({ ...completed, upload_id: 'U1' })
  render(<FileUpload {...props} />)
  await finishTransfer(put)
  const delays = [2000, 2000, 4000, 8000, 16000, 16000, 2000]
  for (const [index, delay] of delays.entries()) {
    await tick(delay - 1)
    expect(source.read).toHaveBeenCalledTimes(index)
    expectVerifying()
    await tick(1)
    expect(source.read).toHaveBeenNthCalledWith(index + 1, 'U1')
    if (index < 5) {
      expect(screen.getByRole('alert').textContent).toContain(
        index === 0 || index === 4 ? 'Nema veze' : 'Privremena greška',
      )
      if (index === 1 || index === 2 || index === 3) {
        expect(screen.getByRole('alert').textContent).toBe('Privremena greška. Pokušajte ponovo.')
      }
    } else expect(screen.queryByRole('alert')).toBeNull()
  }
  expectReady(props)
  for (const operation of [source.start, source.transfer, source.complete]) {
    expect(operation).toHaveBeenCalledTimes(1)
  }
})

it.each([
  [403, 'forbidden', 'Nemate pristup'],
  [404, 'upload_not_found', 'Traženo otpremanje ne postoji.'],
] as const)('S25 S26 S27 posle %i uklanja naziv i prekida praćenje', async (status, code, message) => {
  const tick = clock()
  const { props, source, put, unsubscribe } = accepted()
  source.read.mockRejectedValue({ status, code, detail: status === 403 ? 'Zabranjeno' : message })
  render(<FileUpload {...props} />)
  await finishTransfer(put)
  await tick(2000)
  act(() => source.subscribe.mock.calls[0][0](created))
  await tick(10000)
  expect(screen.getByRole('alert').textContent).toBe(message)
  expect(screen.queryByText(file.name)).toBeNull()
  expect(screen.queryByRole('status')).toBeNull()
  expect(source.read).toHaveBeenCalledTimes(1)
  expect(unsubscribe).toHaveBeenCalledTimes(1)
  expect(props.onReady).not.toHaveBeenCalled()
})

it('S28 izdvaja događaje i odgovore pravog pokušaja', async () => {
  const tick = clock()
  const { props, source, put } = accepted()
  source.read
    .mockResolvedValueOnce({ status: 'expired', upload_id: 'U2', failure_reason: 'access_revoked' })
    .mockResolvedValueOnce({ status: 'completed', upload_id: 'U2', resource_id: 'U2' })
    .mockResolvedValueOnce({ ...completed, upload_id: 'U1' })
  render(<FileUpload {...props} />)
  await finishTransfer(put)
  const publish = source.subscribe.mock.calls[0][0]
  act(() => {
    publish({ ...created, data: { ...created.data, guild_id: 'B' } })
    publish({ ...created, data: { ...created.data, resource_id: 'U2' } })
    publish({ ...rejection, data: { ...rejection.data, guild_id: 'B' } })
    publish({ ...rejection, data: { ...rejection.data, upload_id: 'U2' } })
    publish({ ...rejection, data: { ...rejection.data, uploaded_by: 'other' } })
  })
  expectVerifying()
  await tick(4000)
  expectVerifying()
  expect(props.onReady).not.toHaveBeenCalled()
  await tick(2000)
  expect(source.read.mock.calls).toEqual([['U1'], ['U1'], ['U1']])
  expectReady(props)
})

const secondFile = new File(['drugi'], 'drugi.pdf')
const secondUpload = { upload_id: 'U2', upload_url: 'https://blob.invalid/second' }

async function startSecond({ source }: ReturnType<typeof pending>) {
  const next = deferred<void>()
  source.start.mockResolvedValueOnce(secondUpload)
  source.transfer.mockReturnValueOnce(next.promise)
  source.complete.mockResolvedValueOnce({ status: 'completed', resource_id: 'U2' })
  await select(secondFile)
  act(() => source.transfer.mock.calls[1][2](25))
  return next
}

async function expectSecond(props: ReturnType<typeof setup>, next: ReturnType<typeof deferred<void>>) {
  expectProgress(25)
  expect(screen.getByText(secondFile.name)).toBeTruthy()
  expect(screen.queryByText(file.name)).toBeNull()
  expect(props.onReady).not.toHaveBeenCalled()
  await act(async () => next.resolve())
  expect(screen.getByText(/Dostupno za prilog/)).toBeTruthy()
  expect(props.onReady.mock.calls).toEqual([['U2']])
}

it.each(['uspeh', 'greška'])('S29 zakasneli %s ne menja drugi pokušaj', async result => {
  const tick = clock()
  const context = accepted()
  const { props, source, put } = context
  const firstRead = deferred<UploadStatus>()
  source.read.mockReturnValueOnce(firstRead.promise)
  render(<FileUpload {...props} />)
  await finishTransfer(put)
  act(() => source.transfer.mock.calls[0][2](75))
  expectVerifying()
  await tick(2000)
  expect(source.read).toHaveBeenCalledTimes(1)
  const publish = source.subscribe.mock.calls[0][0]
  act(() => publish(rejection))
  const next = await startSecond(context)
  await act(async () => {
    publish(created)
    source.transfer.mock.calls[0][2](95)
    if (result === 'uspeh') firstRead.resolve({ ...completed, upload_id: 'U1' })
    else firstRead.reject(new TypeError('offline'))
  })
  await tick(4000)
  expect(source.read).toHaveBeenCalledTimes(1)
  await expectSecond(props, next)
  expect(source.complete.mock.calls).toEqual([['U1'], ['U2']])
})

it.each([{ guildId: 'B' }, { viewerId: 'other' }])('S30 promena konteksta %j uklanja staro stanje i posle povratka', async change => {
  const tick = clock()
  const { props, source, put, unsubscribe } = accepted()
  const read = deferred<UploadStatus>()
  source.read.mockRejectedValueOnce(new TypeError('offline')).mockReturnValueOnce(read.promise)
  const { rerender } = render(<FileUpload {...props} />)
  await finishTransfer(put)
  await tick(4000)
  expect(screen.getByRole('alert')).toBeTruthy()
  expect(source.read).toHaveBeenCalledTimes(2)
  rerender(<FileUpload {...props} {...change} />)
  expect(screen.queryByText(file.name)).toBeNull()
  expect(screen.queryByRole('alert')).toBeNull()
  expect(unsubscribe).toHaveBeenCalledTimes(1)
  rerender(<FileUpload {...props} />)
  await act(async () => {
    source.subscribe.mock.calls[0][0](created)
    read.resolve({ ...completed, upload_id: 'U1' })
  })
  await tick(10000)
  expect(picker().disabled).toBe(false)
  expect(screen.queryByRole('status')).toBeNull()
  expect(screen.queryByText(file.name)).toBeNull()
  expect(source.read).toHaveBeenCalledTimes(2)
  expect(props.onReady).not.toHaveBeenCalled()
})

it('S32 StrictMode zadržava jedan pokušaj i jedno aktivno praćenje', async () => {
  const tick = clock()
  const { props, source, put } = accepted()
  const listeners = new Set<(event: typeof created) => void>()
  source.subscribe.mockImplementation(listener => {
    listeners.add(listener)
    return () => listeners.delete(listener)
  })
  render(<StrictMode><FileUpload {...props} /></StrictMode>)
  await finishTransfer(put)
  await tick(2000)
  expect(listeners.size).toBe(1)
  for (const operation of [source.start, source.transfer, source.complete, source.read]) {
    expect(operation).toHaveBeenCalledTimes(1)
  }
  act(() => listeners.forEach(listener => listener(created)))
  await tick(6000)
  expectReady(props)
  expect(listeners.size).toBe(0)
  expect(source.read).toHaveBeenCalledTimes(1)
})

it('S33 promena jezika i teme čuva napredak i prevodi ishod bez novog prenosa', async () => {
  const { props, source, put } = accepted()
  document.documentElement.dataset.theme = 'light'
  const { rerender } = render(<FileUpload {...props} />)
  await select()
  act(() => source.transfer.mock.calls[0][2](64))
  const surface = () => getComputedStyle(screen.getByRole('region')).getPropertyValue('--surface')
  const light = surface()
  expect(light).not.toBe('')
  document.documentElement.dataset.theme = 'dark'
  rerender(<FileUpload {...props} language="en" />)
  expect(surface()).not.toBe('')
  expect(surface()).not.toBe(light)
  expect(screen.getByLabelText('Choose file')).toBeTruthy()
  expectProgress(64)
  expect(screen.getByText(file.name)).toBeTruthy()
  await act(async () => put.resolve())
  expect(screen.getByRole('status').textContent).toContain('Processing…')
  rerender(<FileUpload {...props} />)
  expectVerifying()
  act(() => source.subscribe.mock.calls[0][0](rejection))
  expect(screen.getByRole('alert').textContent).toContain('Provera sadržaja')
  rerender(<FileUpload {...props} language="en" />)
  expect(screen.getByRole('alert').textContent).toContain('Content verification failed')
  expect(screen.getByRole('button', { name: 'Try again' })).toBeTruthy()
  expect(document.documentElement.dataset.theme).toBe('dark')
  expect(localStorage.length).toBe(0)
  for (const operation of [source.start, source.transfer, source.complete, source.subscribe]) {
    expect(operation).toHaveBeenCalledTimes(1)
  }
  expect(source.read).not.toHaveBeenCalled()
})

it('S33 promena jezika čuva serverski detail', async () => {
  const { props, source } = pending()
  source.start.mockRejectedValue(tooLarge)
  const { rerender } = render(<FileUpload {...props} />)
  await select()
  rerender(<FileUpload {...props} language="en" />)
  const alert = screen.getByRole('alert').textContent
  expect(alert).toContain(tooLarge.detail)
  expect(alert).toContain('Transfer did not start.')
  expect(source.start).toHaveBeenCalledTimes(1)
})

// jsdom ne aktivira kontrolu posle Enter. Simuliramo podrazumevani klik samo ako nije sprečen.
function enter(control: HTMLElement) {
  control.focus()
  expect(document.activeElement).toBe(control)
  expect(control.tabIndex).toBe(0)
  if (fireEvent.keyDown(control, { key: 'Enter' })) fireEvent.click(control, { detail: 0 })
  fireEvent.keyUp(control, { key: 'Enter' })
}

it('S34 imenovane kontrole i statusi ne šalju roditeljsku formu', async () => {
  const { props, source, put } = accepted()
  source.start.mockRejectedValueOnce(tooLarge)
  const submit = vi.fn()
  render(
    <form onSubmit={event => { event.preventDefault(); submit() }}>
      <FileUpload {...props} />
    </form>,
  )
  const open = vi.fn()
  picker().addEventListener('click', open)
  enter(picker())
  expect(open).toHaveBeenCalledTimes(1)
  await select()
  expect(screen.getByRole('alert').textContent).toContain(tooLarge.detail)
  enter(screen.getByRole('button', { name: 'Pokušaj ponovo' }))
  expect(open).toHaveBeenCalledTimes(2)
  enter(screen.getByRole('button', { name: 'Zatvori' }))
  expect(screen.queryByRole('alert')).toBeNull()
  expect(source.start).toHaveBeenCalledTimes(1)
  await select()
  act(() => source.transfer.mock.calls[0][2](64))
  expect(screen.getByRole<HTMLProgressElement>('progressbar', { name: 'Napredak prenosa' }).value).toBe(64)
  await act(async () => put.resolve())
  expectVerifying()
  expect(submit).not.toHaveBeenCalled()
  expect(source.transfer).toHaveBeenCalledTimes(1)
  expect(source.complete).toHaveBeenCalledTimes(1)
})

it.each(['napredak', 'uspeh', 'greška'])('S35 prekid izvora pre complete i kasni signal (%s)', async result => {
  const context = accepted()
  const { props, source, put } = context
  const stop = vi.fn()
  source.transfer.mockImplementationOnce((_upload, _file, _progress, signal) => {
    signal.addEventListener('abort', stop, { once: true })
    // Već zakazani odgovor može stići i po prekidu.
    return put.promise
  })
  const submit = vi.fn()
  render(
    <form onSubmit={event => { event.preventDefault(); submit() }}>
      <FileUpload {...props} />
    </form>,
  )
  await select()
  const progress = source.transfer.mock.calls[0][2]
  act(() => progress(64))
  expectProgress(64)
  enter(screen.getByRole('button', { name: 'Otkaži' }))
  expect(stop).toHaveBeenCalledTimes(1)
  expect(source.transfer.mock.calls[0][3].aborted).toBe(true)
  expect(source.complete).not.toHaveBeenCalled()
  expect(picker().disabled).toBe(false)
  expect(screen.queryByRole('progressbar')).toBeNull()
  expect(screen.queryByText(file.name)).toBeNull()
  expect(submit).not.toHaveBeenCalled()
  const next = await startSecond(context)
  await act(async () => {
    if (result === 'napredak') progress(100)
    else if (result === 'uspeh') put.resolve()
    else put.reject(new Error('otkazano'))
  })
  expect(source.complete).not.toHaveBeenCalled()
  await expectSecond(props, next)
  expect(source.complete.mock.calls).toEqual([['U2']])
  expect(source.read).not.toHaveBeenCalled()
  expect(stop).toHaveBeenCalledTimes(1)
  expect(screen.queryByRole('button', { name: 'Otkaži' })).toBeNull()
})

it('S35 posle uspešnog prenosa nema otkazivanja dok complete čeka ni tokom obrade', async () => {
  const { props, source, put } = accepted()
  const wait = deferred<typeof verifying>()
  source.complete.mockReturnValue(wait.promise)
  render(<FileUpload {...props} />)
  await select()
  expect(screen.getByRole('button', { name: 'Otkaži' })).toBeTruthy()
  await act(async () => put.resolve())
  expect(source.complete.mock.calls).toEqual([['U1']])
  expect(screen.queryByRole('button', { name: 'Otkaži' })).toBeNull()
  await act(async () => wait.resolve(verifying))
  expectVerifying()
  expect(screen.queryByRole('button', { name: 'Otkaži' })).toBeNull()
})

it('S10 WS pa completed iz već pokrenutog GET-a predaju ID samo jednom', async () => {
  const tick = clock()
  const { props, source, put } = accepted()
  const read = deferred<UploadStatus>()
  source.read.mockReturnValueOnce(read.promise)
  render(<FileUpload {...props} />)
  await finishTransfer(put)
  await tick(2000)
  expect(source.read.mock.calls).toEqual([['U1']])
  act(() => source.subscribe.mock.calls[0][0](created))
  expectReady(props)
  await act(async () => read.resolve(success))
  await tick(6000)
  expectReady(props)
  expect(source.read).toHaveBeenCalledTimes(1)
})

it('S6 dva uzastopna prevlačenja dok početak čeka daju jedan pokušaj', async () => {
  const { props, source } = pending()
  const start = deferred<typeof upload>()
  source.start.mockReturnValue(start.promise)
  render(<FileUpload {...props} />)
  const area = screen.getByRole('region', { name: 'Otpremanje fajla' })
  act(() => {
    fireEvent.drop(area, { dataTransfer: { files: [file] } })
    fireEvent.drop(area, { dataTransfer: { files: [secondFile] } })
  })
  expect(source.start.mock.calls).toEqual([[file, 'A', 'F1']])
  expect(source.transfer).not.toHaveBeenCalled()
  await act(async () => start.resolve(upload))
  expect(source.transfer).toHaveBeenCalledTimes(1)
  expect(source.transfer.mock.calls[0][1]).toBe(file)
  expect(screen.getByText(file.name)).toBeTruthy()
  expectProgress(0)
})

async function rejectWrite(operation: 'start' | 'complete', error: unknown) {
  const tick = clock()
  const { props, source, put } = pending()
  source[operation].mockRejectedValueOnce(error)
  const view = render(<FileUpload {...props} />)
  if (operation === 'start') await select()
  else await finishTransfer(put)

  expect(screen.getByRole('alert')).toBeTruthy()
  await tick(20000)
  expect(source.start.mock.calls).toEqual([[file, 'A', 'F1']])
  expect(source.transfer).toHaveBeenCalledTimes(operation === 'start' ? 0 : 1)
  expect(source.complete.mock.calls).toEqual(operation === 'start' ? [] : [['U1']])
  expect(source.subscribe).not.toHaveBeenCalled()
  expect(source.read).not.toHaveBeenCalled()
  expect(props.onReady).not.toHaveBeenCalled()
  expect(screen.queryByText(file.name)).toBeNull()
  expect(screen.queryByRole('progressbar')).toBeNull()
  expect(screen.queryByRole('status')).toBeNull()
  expectUnavailable()
  return { props, source, ...view }
}

it.each(['start', 'complete'] as const)('S37 zabrana pristupa pri %s prekida pokušaj', async operation => {
  const { source } = await rejectWrite(operation, { status: 403, code: 'forbidden', detail: 'Zabranjeno.' })
  expect(screen.getByRole('alert').textContent).toBe('Nemate pristup')
  expect(screen.queryByRole('button', { name: 'Pokušaj ponovo' })).toBeNull()
  click('Zatvori')
  expect(screen.queryByRole('alert')).toBeNull()
  expect(source.start).toHaveBeenCalledTimes(1)
  expect(source.complete).toHaveBeenCalledTimes(operation === 'start' ? 0 : 1)
})

it('S36 sam HTTP 403 pri direktnom PUT-u ne znači gubitak članstva', async () => {
  const { props, source, put } = pending()
  render(<FileUpload {...props} />)
  await select()
  expectProgress(0)
  await act(async () => put.reject({ status: 403 }))
  expect(screen.getByRole('alert').textContent).toBe('Prenos nije uspeo. Pokušajte ponovo.')
  expect(picker().disabled).toBe(false)
  expect(source.transfer).toHaveBeenCalledTimes(1)
  expect(source.complete).not.toHaveBeenCalled()
  expect(source.read).not.toHaveBeenCalled()
  expect(props.onReady).not.toHaveBeenCalled()
})

it.each([
  ['start', 'folder_not_found', 'Odredišni folder više ne postoji.'],
  ['complete', 'upload_not_found', 'Otpremanje više nije pronađeno.'],
] as const)('S38 %s čuva detail za %s bez ponavljanja', async (operation, code, detail) => {
  const { props, source, rerender } = await rejectWrite(operation, { status: 404, code, detail })
  expect(screen.getByRole('alert').textContent).toBe(detail)
  expect(screen.queryByRole('button', { name: 'Pokušaj ponovo' })).toBeNull()
  rerender(<FileUpload {...props} language="en" />)
  expect(screen.getByRole('alert').textContent).toBe(detail)
  expect(source.start).toHaveBeenCalledTimes(1)

  if (operation === 'start') {
    rerender(<FileUpload {...props} folderId="F2" />)
    expect(source.start).toHaveBeenCalledTimes(1)
    await select(secondFile)
    expect(source.start).toHaveBeenCalledTimes(2)
    expect(source.start).toHaveBeenLastCalledWith(secondFile, 'A', 'F2')
    expect(source.transfer.mock.calls[0][1]).toBe(secondFile)
    expect(screen.queryByRole('alert')).toBeNull()
    expectProgress(0)
  }
})

it.each([
  ['start', 503, 'storage_unavailable'],
  ['complete', 500, 'internal_error'],
  ['complete', 503, 'database_unavailable'],
] as const)('S39 privremena greška pri %s (%i %s) ne ponavlja upis', async (operation, status, code) => {
  const { props, rerender } = await rejectWrite(operation, { status, code })
  const message = screen.getByRole('alert').textContent
  expect(message).toContain('Privremena greška. Pokušajte ponovo.')
  if (code === 'storage_unavailable') {
    expect(message).toContain('Skladište fajlova je nedostupno.')
    rerender(<FileUpload {...props} language="en" />)
    expect(screen.getByRole('alert').textContent).toContain('File storage is unavailable.')
  } else {
    expect(message).toBe('Privremena greška. Pokušajte ponovo.')
  }
})

it('S40 nepoznat kod greške pri čitanju prekida praćenje', async () => {
  const tick = clock()
  const { props, source, put, unsubscribe } = accepted()
  source.read.mockRejectedValueOnce({ code: 'unknown_test_code' })
  render(<FileUpload {...props} />)
  await finishTransfer(put)
  expectVerifying()
  await tick(2000)
  expect(screen.getByRole('alert').textContent).toBe('Provera statusa nije uspela.')
  expect(unsubscribe).toHaveBeenCalledTimes(1)
  act(() => source.subscribe.mock.calls[0][0](created))
  await tick(20000)
  expect(screen.getByRole('alert').textContent).toBe('Provera statusa nije uspela.')
  expect(screen.queryByRole('status')).toBeNull()
  expect(screen.queryByRole('button', { name: 'Pokušaj ponovo' })).toBeNull()
  expect(source.read.mock.calls).toEqual([['U1']])
  expect(source.start).toHaveBeenCalledTimes(1)
  expect(source.transfer).toHaveBeenCalledTimes(1)
  expect(source.complete.mock.calls).toEqual([['U1']])
  expect(props.onReady).not.toHaveBeenCalled()
})

it('S41 storage_full prikazuje serverski detail pre prenosa', async () => {
  const detail = 'Na skladištu nema dovoljno prostora za ovaj dokument.'
  const { props, rerender } = await rejectWrite('start', { status: 507, code: 'storage_full', detail })
  expect(screen.getByRole('alert').textContent).toBe(detail)
  rerender(<FileUpload {...props} language="en" />)
  expect(screen.getByRole('alert').textContent).toBe(detail)
})
