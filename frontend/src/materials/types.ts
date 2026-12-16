export type Folder = { id: string; name: string }
export type Material = { resource_id: string; name: string; size_bytes?: number }

export type FolderContents = {
  folders: readonly Folder[]
  materials: readonly Material[]
}

export type MaterialsSource = {
  read(guildId: string, folderId: string | null): Promise<FolderContents>
}
