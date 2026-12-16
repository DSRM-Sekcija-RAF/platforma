import { useId, useLayoutEffect, useState } from 'react'
import { labels } from './labels'
import styles from './MaterialsPicker.module.css'
import type { Jezik } from '../settings'
import type { Folder, FolderContents, MaterialsSource } from './types'

type Props = {
  language: Jezik
  guildId: string
  source: MaterialsSource
  // Zadržati isti izvor između čitanja. Nova vrednost pokreće osvežavanje tekuće lokacije.
  refreshKey?: number
  onSelect: (resourceId: string) => void
}

type ReadResult =
  | { kind: 'loaded'; contents: FolderContents }
  | { kind: 'missing'; detail: string }
  | { kind: 'denied' | 'temporary' }

export default function MaterialsPicker(props: Props) {
  const title = labels[props.language].title
  return (
    <section className={styles.picker} lang={props.language} aria-label={title}>
      <h2>{title}</h2>
      <GuildMaterials key={props.guildId} {...props} />
    </section>
  )
}

function GuildMaterials({ guildId, source, refreshKey, onSelect, language }: Props) {
  const t = labels[language]
  const [path, setPath] = useState<Folder[]>([])
  const [result, setResult] = useState<ReadResult>()
  const [hidePath, setHidePath] = useState(false)
  const [notice, setNotice] = useState<string>()

  function navigate(next: Folder[]) {
    setNotice(undefined)
    setPath(next)
  }

  // Pre iscrtavanja nove putanje ukloniti stare radnje i odbaciti oba ishoda starog čitanja.
  useLayoutEffect(() => {
    let active = true
    setResult(undefined)
    source.read(guildId, path.at(-1)?.id ?? null).then(contents => {
      if (!active) return
      setHidePath(false)
      setResult({ kind: 'loaded', contents })
    }, error => {
      if (!active) return
      if (error?.code === 'folder_not_found' && path.length > 0) {
        setNotice(error.detail)
        setPath(path.slice(0, -1))
      } else if (error?.code === 'forbidden') {
        setNotice(undefined)
        setHidePath(true)
        setResult({ kind: 'denied' })
      } else if (error?.code === 'guild_not_found' || error?.code === 'folder_not_found') {
        setNotice(undefined)
        setHidePath(true)
        setResult({ kind: 'missing', detail: error.detail })
      } else {
        setResult({ kind: 'temporary' })
      }
    })
    return () => { active = false }
  }, [guildId, source, refreshKey, path])

  if (result && result.kind !== 'loaded') {
    const message = result.kind === 'missing' ? result.detail : t[result.kind]
    return <p role="alert">{message}</p>
  }

  // Posle zabrane ni imena predaka nisu dostupna dok novo čitanje ne uspe.
  if (hidePath) return <p role="status">{t.loading}</p>

  const contents = result?.contents
  const empty = path.length === 0 ? t.emptyRoot : t.emptyFolder
  return (
    <>
      {notice && <p role="alert">{notice}</p>}
      <nav aria-label={t.path}>
        {[t.root, ...path.map(folder => folder.name)].map((name, index) =>
          index === path.length
            ? <span key={index} aria-current="page">{name}</span>
            : <button key={index} type="button" onClick={() => navigate(path.slice(0, index))}>{name}</button>
        )}
      </nav>
      {!contents && <p role="status">{t.loading}</p>}
      {contents && (
        <ContentsList
          contents={contents}
          empty={empty}
          attach={t.attach}
          onSelect={onSelect}
          onOpen={folder => navigate([...path, folder])}
        />
      )}
    </>
  )
}

type ListProps = {
  contents: FolderContents
  attach: string
  empty: string
  onOpen: (folder: Folder) => void
  onSelect: Props['onSelect']
}

function ContentsList({ contents, empty, attach, onOpen, onSelect }: ListProps) {
  const listId = useId()
  if (!contents.folders.length && !contents.materials.length) return <p>{empty}</p>
  return (
    <ul>
      {contents.folders.map(folder => (
        <li key={folder.id}>
          <button type="button" onClick={() => onOpen(folder)}>{folder.name}</button>
        </li>
      ))}
      {contents.materials.map(item => (
        <li key={item.resource_id}>
          <span id={listId + item.resource_id}>
            <span>{item.name}</span>
            {item.size_bytes !== undefined && <small> {item.size_bytes} B</small>}
          </span>
          <button
            type="button"
            className={styles.attach}
            aria-describedby={listId + item.resource_id}
            onClick={() => onSelect(item.resource_id)}
          >
            {attach}
          </button>
        </li>
      ))}
    </ul>
  )
}
