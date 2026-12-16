import type { Jezik } from '../settings'
import type { MemberAction } from './memberActions'
import type { Role } from './types'

export type Labels = {
  title: string
  loading: string
  busy: string
  denied: string
  removalFailed: string
  roleChangeFailed: string
  temporary: string
  roles: Record<Role, string>
  actions: Record<MemberAction, string>
  online: string
  offline: string
  question: (name: string) => string
  confirm: string
  cancel: string
}

export const labels: Record<Jezik, Labels> = {
  sr: {
    title: 'Članovi',
    loading: 'Učitavanje članova…',
    busy: 'Obrada…',
    denied: 'Nemate pristup',
    removalFailed: 'Uklanjanje člana nije uspelo.',
    roleChangeFailed: 'Promena uloge nije uspela.',
    temporary: 'Privremena greška. Pokušajte ponovo.',
    roles: { owner: 'Vlasnik', administrator: 'Administrator', member: 'Član' },
    actions: {
      promote: 'Dodeli ulogu Administratora',
      demote: 'Oduzmi ulogu Administratora',
      remove: 'Ukloni člana',
    },
    online: 'Na mreži',
    offline: 'Van mreže',
    question: name => `Ukloniti člana ${name}?`,
    confirm: 'Potvrdi uklanjanje',
    cancel: 'Odustani',
  },
  en: {
    title: 'Members',
    loading: 'Loading members…',
    busy: 'Working…',
    denied: 'Access denied',
    removalFailed: 'Could not remove the member.',
    roleChangeFailed: 'Could not change the role.',
    temporary: 'Temporary error. Please try again.',
    roles: { owner: 'Owner', administrator: 'Administrator', member: 'Member' },
    actions: {
      promote: 'Make administrator',
      demote: 'Revoke administrator role',
      remove: 'Remove member',
    },
    online: 'Online',
    offline: 'Offline',
    question: name => `Remove ${name}?`,
    confirm: 'Confirm removal',
    cancel: 'Cancel',
  },
}
