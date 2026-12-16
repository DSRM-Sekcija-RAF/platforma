import { useLayoutEffect, useRef, useState } from 'react'
import type { Jezik } from '../../settings'
import type { UploadSource } from './types'
import styles from './FileUpload.module.css'
import { messages, problem, type UploadError, type Warning } from './messages'
import { watchUpload } from './watchUpload'

type Props = {
  language: Jezik
  guildId: string
  viewerId: string
  folderId?: string
  source: UploadSource
  onReady: (resourceId: string) => void
}

type View =
  | { phase: 'idle' }
  | { phase: 'error'; message?: UploadError; detail?: string; retry?: boolean }
  | { phase: 'starting' | 'finishing' | 'ready'; name: string }
  | { phase: 'verifying'; name: string; warning?: Warning }
  | { phase: 'transfer'; name: string; percent: number; cancel: () => void }

function writeError(error: unknown): View {
  const { code, detail } = problem(error)
  if (code === 'forbidden') return { phase: 'error', message: 'forbidden', retry: false }
  if (code === 'storage_unavailable') return { phase: 'error', message: 'storageUnavailable' }
  if (code === 'database_unavailable' || code === 'internal_error') {
    return { phase: 'error', message: 'temporary' }
  }
  if (detail) {
    if (code === 'folder_not_found' || code === 'upload_not_found') {
      return { phase: 'error', detail, retry: false }
    }
    if (code === 'file_too_large') return { phase: 'error', detail, message: 'tooLarge' }
    if (code === 'upload_expired' || code === 'storage_full') return { phase: 'error', detail }
  }
  return { phase: 'error', message: 'transferFailed' }
}

export default function FileUpload(props: Props) {
  return <UploadSession key={JSON.stringify([props.guildId, props.viewerId])} {...props} />
}

function UploadSession({ language, guildId, viewerId, folderId, source, onReady }: Props) {
  const t = messages[language]
  const input = useRef<HTMLInputElement>(null)
  const [view, setView] = useState<View>({ phase: 'idle' })
  const busy = 'name' in view && view.phase !== 'ready'

  const active = useRef<AbortController>()
  useLayoutEffect(() => () => active.current?.abort(), [])

  async function choose(file?: File) {
    // Drugi drop može stići pre nego što React prikaže zauzetu kontrolu.
    if (!file || active.current) return
    const name = file.name
    const attempt = new AbortController()
    active.current = attempt
    const { signal } = attempt
    function finish(next: View) {
      if (signal.aborted) return
      active.current = undefined
      attempt.abort()
      setView(next)
    }

    setView({ phase: 'starting', name })
    try {
      const upload = await source.start(file, guildId, folderId)
      if (signal.aborted) return
      let transferring = true
      const cancel = () => {
        if (transferring) finish({ phase: 'idle' })
      }
      const progress = (percent: number) => {
        if (transferring && !signal.aborted) setView({ phase: 'transfer', name, percent, cancel })
      }
      progress(0)
      await source.transfer(upload, file, progress, signal)
      transferring = false
      if (signal.aborted) return
      setView({ phase: 'finishing', name })
      const result = await source.complete(upload.upload_id)
      if (signal.aborted) return

      function ready(resourceId: string) {
        if (signal.aborted || resourceId !== upload.upload_id) return
        finish({ phase: 'ready', name })
        onReady(resourceId)
      }
      if (result.status === 'completed') {
        ready(result.resource_id)
      } else {
        setView({ phase: 'verifying', name })
        watchUpload({
          source, guildId, viewerId, id: upload.upload_id, signal, ready,
          rejected: reason => finish({
            phase: 'error',
            message: reason,
            retry: reason !== 'access_revoked' && reason !== 'target_folder_missing',
          }),
          failed: (message, detail) => finish({
            phase: 'error', message: detail ? undefined : message, detail, retry: false,
          }),
          warning: warning => setView({ phase: 'verifying', name, warning }),
        })
      }
    } catch (error) {
      finish(writeError(error))
    }
  }

  return (
    <section
      className={styles.upload}
      aria-label={t.title}
      onDragOver={event => event.preventDefault()}
      onDrop={event => {
        event.preventDefault()
        void choose(event.dataTransfer.files[0])
      }}
    >
      <label className={styles.choose}>
        <span>{t.choose}</span>
        <input
          ref={input}
          disabled={busy}
          type="file"
          aria-label={t.choose}
          onChange={event => {
            const file = event.target.files?.[0]
            event.target.value = ''
            void choose(file)
          }}
        />
      </label>
      {!busy && <span className={styles.hint}>{t.drop}</span>}
      {'name' in view && <strong>{view.name}</strong>}
      {view.phase === 'verifying' && (
        <div role="status">{t.verifying} <span>{t.explanation}</span></div>
      )}
      {view.phase === 'verifying' && view.warning && <p role="alert">{t[view.warning]}</p>}
      {view.phase === 'ready' && <p role="status">✓ {t.ready}</p>}
      {view.phase === 'error' && (
        <div>
          <p role="alert">{[view.detail, view.message && t[view.message]].filter(Boolean).join(' ')}</p>
          {view.retry !== false && (
            <button type="button" onClick={() => input.current?.click()}>{t.retry}</button>
          )}
          <button type="button" onClick={() => setView({ phase: 'idle' })}>{t.close}</button>
        </div>
      )}
      {view.phase === 'transfer' && (
        <div className={styles.transfer}>
          <progress aria-label={t.progress} max={100} value={view.percent} />
          <span>{view.percent}%</span>
          <button type="button" onClick={view.cancel}>{t.cancel}</button>
        </div>
      )}
    </section>
  )
}
