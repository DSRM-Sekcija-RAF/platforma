import type { Jezik } from '../../settings'
import type { FailureReason } from './types'

export type UploadError = FailureReason | 'tooLarge' | 'transferFailed'
  | 'forbidden' | 'notFound' | 'checkFailed' | 'temporary' | 'storageUnavailable'
export type Warning = 'offline' | 'temporary'

const temporary = {
  sr: 'Privremena greška. Pokušajte ponovo.',
  en: 'Temporary error. Please try again.',
}

const sr = {
  title: 'Otpremanje fajla',
  cancel: 'Otkaži',
  progress: 'Napredak prenosa',
  choose: 'Izaberi fajl',
  drop: 'ili prevuci fajl ovde',
  verifying: 'Obrađuje se…',
  explanation: 'Server proverava sadržaj. Materijal još nije dostupan.',
  ready: 'Dostupno za prilog uz poruku',
  retry: 'Pokušaj ponovo',
  close: 'Zatvori',
  tooLarge: 'Prenos nije počeo.',
  transferFailed: 'Prenos nije uspeo. Pokušajte ponovo.',
  forbidden: 'Nemate pristup',
  notFound: 'Otpremanje nije pronađeno.',
  checkFailed: 'Provera statusa nije uspela.',
  temporary: temporary.sr,
  storageUnavailable: 'Skladište fajlova je nedostupno. ' + temporary.sr,
  offline: 'Nema veze sa serverom. Pokušavam ponovo…',
  hash_mismatch: 'Provera sadržaja nije uspela.',
  size_mismatch: 'Veličina fajla se ne poklapa.',
  content_missing: 'Sadržaj fajla nije pronađen.',
  deadline_exceeded: 'Rok za otpremanje je istekao.',
  access_revoked: 'Pristup više ne važi. Prijavite se ponovo i proverite pristup.',
  target_folder_missing: 'Folder više ne postoji. Izaberite drugi folder.',
}

export const messages: Record<Jezik, typeof sr> = {
  sr,
  en: {
    title: 'File upload',
    cancel: 'Cancel',
    progress: 'Transfer progress',
    choose: 'Choose file',
    drop: 'or drop a file here',
    verifying: 'Processing…',
    explanation: 'The server is checking the content. The file is not available yet.',
    ready: 'Ready to attach to a message',
    retry: 'Try again',
    close: 'Close',
    tooLarge: 'Transfer did not start.',
    transferFailed: 'Transfer failed. Please try again.',
    forbidden: 'Access denied',
    notFound: 'Upload not found.',
    checkFailed: 'Could not check the upload status.',
    temporary: temporary.en,
    storageUnavailable: 'File storage is unavailable. ' + temporary.en,
    offline: 'No connection to the server. Retrying…',
    hash_mismatch: 'Content verification failed.',
    size_mismatch: 'File size does not match.',
    content_missing: 'File content not found.',
    deadline_exceeded: 'The upload deadline has passed.',
    access_revoked: 'Access expired. Sign in again and check your permissions.',
    target_folder_missing: 'The folder no longer exists. Choose another folder.',
  },
}

export function problem(error: unknown) {
  if (!error || typeof error !== 'object') return {}
  const code = 'code' in error && typeof error.code === 'string' ? error.code : undefined
  const detail = 'detail' in error && typeof error.detail === 'string' ? error.detail : undefined
  return { code, detail }
}
