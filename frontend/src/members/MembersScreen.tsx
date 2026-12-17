import { useEffect, useId, useLayoutEffect, useRef, useState } from 'react'
import type { Jezik } from '../settings'
import { labels, type Labels } from './labels'
import styles from './MembersScreen.module.css'
import { memberActions, type MemberAction } from './memberActions'
import type { Member, MembersSource, Role } from './types'

type Props = {
  language: Jezik
  guildId: string
  refreshKey?: number
  // Novi objekat izvora pokreće novo čitanje. Za isti izvor menjati refreshKey.
  source: MembersSource
  onAccessInvalidated: (guildId: string, viewerId: string) => void
  viewerId: string
  role: Role | null
  // Roditelj povećava verziju kada potvrdi prava, čak i ako je uloga ista.
  roleVersion: number
}

function isForbidden(error: unknown) {
  return typeof error === 'object' && error !== null && 'code' in error && error.code === 'forbidden'
}

export default function MembersScreen(props: Props) {
  return (
    <section className={styles.screen} lang={props.language}>
      <GuildMembers key={JSON.stringify([props.guildId, props.viewerId])} {...props} />
    </section>
  )
}

function GuildMembers(props: Props) {
  const { source, refreshKey, roleVersion } = props
  const [input, setInput] = useState({ source, refreshKey, version: 0 })
  if (input.source !== source || !Object.is(input.refreshKey, refreshKey)) {
    setInput({ source, refreshKey, version: input.version + 1 })
  }

  const [denial, setDenial] = useState<{
    roleVersion: number
    action: MemberAction
    listVersion: number
  }>()
  const stale = denial !== undefined && roleVersion <= denial.roleVersion

  function invalidate(action: MemberAction) {
    setDenial({ roleVersion, action, listVersion: input.version })
    props.onAccessInvalidated(props.guildId, props.viewerId)
  }

  return (
    <MemberList
      key={JSON.stringify([input.version, denial?.roleVersion])}
      {...props}
      role={stale ? null : props.role}
      awaitingRole={stale}
      deniedAction={denial?.listVersion === input.version ? denial.action : undefined}
      invalidate={invalidate}
    />
  )
}

type ListProps = Pick<Props, 'guildId' | 'source' | 'viewerId' | 'role' | 'language'> & {
  awaitingRole: boolean
  deniedAction?: MemberAction
  invalidate: (action: MemberAction) => void
}

function MemberList({ guildId, source, viewerId, role, awaitingRole, deniedAction, invalidate, language }: ListProps) {
  const t = labels[language]
  const actionLabelId = useId()
  const [members, setMembers] = useState<readonly Member[]>()
  const [error, setError] = useState<'denied' | 'temporary'>()

  // Ako je lista prikazana pre potvrde prava, potvrda zatvara upozorenje (S24).
  // U suprotnom ishod komande ostaje vidljiv i posle brzog osvežavanja prava.
  const [keepDenial, setKeepDenial] = useState(true)
  useEffect(() => {
    if (members && awaitingRole) setKeepDenial(false)
  }, [members, awaitingRole])
  const showDenial = deniedAction && (awaitingRole || keepDenial)

  // Zabrana važi za prava u trenutku odgovora, čak i ako su osvežena tokom upisa.
  // Posle demontaže odgovor više ne sme da utiče na roditelja.
  const currentInvalidation = useRef<ListProps['invalidate'] | null>(null)
  useLayoutEffect(() => {
    currentInvalidation.current = invalidate
    return () => { currentInvalidation.current = null }
  }, [invalidate])

  useEffect(() => {
    let active = true
    source.list(guildId).then(
      rows => { if (active) setMembers(rows) },
      reason => { if (active) setError(isForbidden(reason) ? 'denied' : 'temporary') },
    )
    return () => { active = false }
  }, [guildId, source])

  async function execute(id: string, action: MemberAction) {
    setKeepDenial(false)
    try {
      if (action === 'remove') {
        await source.remove(guildId, id)
        setMembers(current => current?.filter(item => item.id !== id))
      } else {
        const next = action === 'promote' ? 'administrator' : 'member'
        await source.changeRole(guildId, id, next)
        setMembers(current => current?.map(item => item.id === id ? { ...item, role: next } : item))
      }
    } catch (reason) {
      if (!isForbidden(reason)) throw reason
      currentInvalidation.current?.(action)
    }
  }

  if (error) return <p role="alert">{t[error]}</p>
  const notice = showDenial && (
    <p>
      <span id={actionLabelId}>{deniedAction === 'remove' ? t.removalFailed : t.roleChangeFailed}</span>{' '}
      <span role="alert" aria-labelledby={actionLabelId}>{t.denied}</span>
    </p>
  )
  if (!members && !notice) return <p role="status">{t.loading}</p>

  return (
    <>
      {members && <h2>{t.title}</h2>}
      {notice}
      {members && (
        <ul className={styles.list}>
          {members.map(member => (
            <MemberRow
              key={member.id}
              member={member.id === viewerId && role ? { ...member, role } : member}
              t={t}
              allowed={memberActions(role, member.role, member.id === viewerId)}
              onAction={action => execute(member.id, action)}
            />
          ))}
        </ul>
      )}
    </>
  )
}

type RowProps = {
  member: Member
  t: Labels
  allowed: MemberAction[]
  onAction: (action: MemberAction) => Promise<void>
}

function MemberRow({ member, allowed, onAction, t }: RowProps) {
  const [state, setState] = useState<'idle' | 'confirm' | 'busy' | 'error'>('idle')

  const questionId = useId()
  const removeButton = useRef<HTMLButtonElement>(null)
  const previousState = useRef(state)

  useLayoutEffect(() => {
    if (previousState.current === 'confirm' && state === 'idle') removeButton.current?.focus()
    previousState.current = state
  }, [state])

  // Odbaci započetu potvrdu čim pravo nestane, čak i ako se kasnije vrati.
  if (state === 'confirm' && !allowed.includes('remove')) setState('idle')

  async function submit(action: MemberAction) {
    setState('busy')
    try {
      await onAction(action)
      setState('idle')
    } catch {
      setState('error')
    }
  }

  return (
    <li className={styles.row}>
      <div className={styles.identity}>
        <h3>{member.name}</h3>
        <span className={styles.role}>{t.roles[member.role]}</span>
        <span className={member.online ? styles.online : styles.offline}>
          {member.online ? t.online : t.offline}
        </span>
      </div>
      <div className={styles.actions}>
        {state === 'error' && <span role="alert">{t.temporary}</span>}
        {state === 'busy' && <span role="status">{t.busy}</span>}
        {state === 'confirm' ? (
          <div role="group" aria-labelledby={questionId} className={styles.actions}>
            <span id={questionId}>{t.question(member.name)}</span>
            <button type="button" className={styles.danger} onClick={() => submit('remove')}>{t.confirm}</button>
            <button autoFocus type="button" onClick={() => setState('idle')}>{t.cancel}</button>
          </div>
        ) : allowed.map(action => (
          <button
            type="button"
            key={action}
            ref={action === 'remove' ? removeButton : undefined}
            className={action === 'remove' ? styles.danger : undefined}
            disabled={state === 'busy'}
            onClick={() => action === 'remove' ? setState('confirm') : submit(action)}
          >
            {t.actions[action]}
          </button>
        ))}
      </div>
    </li>
  )
}
