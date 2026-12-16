export type StartedUpload = { upload_id: string; upload_url: string }

export type FailureReason =
  | 'hash_mismatch' | 'size_mismatch' | 'content_missing'
  | 'deadline_exceeded' | 'access_revoked' | 'target_folder_missing'

export type UploadEvent = {
  name: 'resource.created'
  data: { guild_id: string; resource_id: string; folder_id?: string }
} | {
  name: 'upload.rejected'
  data: { guild_id: string; upload_id: string; uploaded_by: string; reason: FailureReason }
}

export type UploadStatus = { upload_id: string } & (
  | { status: 'verifying' | 'pending' }
  | { status: 'completed'; resource_id: string }
  | { status: 'expired'; failure_reason: FailureReason }
)

export type UploadSource = {
  start(file: File, guildId: string, folderId?: string): Promise<StartedUpload>
  // Izvor prekida aktivni prenos na abort i uklanja slušaoca po završetku prenosa.
  // Tek uspešno razrešenje obećanja dozvoljava komponenti da pozove complete.
  transfer(upload: StartedUpload, file: File, onProgress: (percent: number) => void, signal: AbortSignal): Promise<void>
  read(uploadId: string): Promise<UploadStatus>
  subscribe(listener: (event: UploadEvent) => void): () => void
  complete(uploadId: string): Promise<{ status: 'verifying' } | { status: 'completed'; resource_id: string }>
}
