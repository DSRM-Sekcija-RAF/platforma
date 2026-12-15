import type { Role } from './types'

export type MemberAction = 'promote' | 'demote' | 'remove'

export function memberActions(actor: Role | null, target: Role, self: boolean): MemberAction[] {
  if (self || target === 'owner') return []
  if (actor === 'owner') return [target === 'member' ? 'promote' : 'demote', 'remove']
  if (actor === 'administrator' && target === 'member') return ['remove']
  return []
}
