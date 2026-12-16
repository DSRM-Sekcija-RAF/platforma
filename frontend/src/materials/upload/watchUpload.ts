import { problem, type Warning } from './messages'
import type { FailureReason, UploadSource } from './types'

const interval = 2000

type Watch = {
  source: UploadSource
  guildId: string
  viewerId: string
  id: string
  signal: AbortSignal
  ready(id: string): void
  rejected(reason: FailureReason): void
  failed(message: 'forbidden' | 'notFound' | 'checkFailed', detail?: string): void
  warning(message?: Warning): void
}

// WS i čitanje dele životni vek pokušaja. Sledeći GET čeka završetak prethodnog.
export function watchUpload({ source, guildId, viewerId, id, signal, ready, rejected, failed, warning }: Watch) {
  let delay = interval
  async function poll() {
    let status
    try {
      status = await source.read(id)
    } catch (error) {
      if (signal.aborted) return
      const { code, detail } = problem(error)
      if (code === 'forbidden') return failed('forbidden')
      if (code === 'upload_not_found') return failed('notFound', detail)
      if (code && code !== 'internal_error' && code !== 'database_unavailable' && code !== 'storage_unavailable') {
        return failed('checkFailed')
      }
      warning(code ? 'temporary' : 'offline')
      timer = setTimeout(poll, delay)
      delay = Math.min(delay * 2, 16000)
      return
    }
    if (signal.aborted) return
    delay = interval
    warning()
    if (status.upload_id === id) {
      if (status.status === 'completed' && status.resource_id === id) return ready(id)
      if (status.status === 'expired') return rejected(status.failure_reason)
    }
    timer = setTimeout(poll, interval)
  }

  let timer = setTimeout(poll, interval)
  const stop = source.subscribe(event => {
    if (event.data.guild_id !== guildId) return
    if (event.name === 'resource.created') ready(event.data.resource_id)
    else if (event.data.upload_id === id && event.data.uploaded_by === viewerId) rejected(event.data.reason)
  })
  function dispose() {
    clearTimeout(timer)
    stop()
  }
  if (signal.aborted) dispose()
  else signal.addEventListener('abort', dispose, { once: true })
}
