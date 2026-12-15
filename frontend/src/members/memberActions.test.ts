import { expect, it } from 'vitest'
import { memberActions } from './memberActions'
import type { Role } from './types'

// §7.2, slučajevi upotrebe, napomena 1. Redosled dugmadi nije uslov.
const cases: [Role | null, Role, boolean, string[]][] = [
  ['owner', 'owner', true, []],
  ['owner', 'administrator', false, ['demote', 'remove']],
  ['owner', 'member', false, ['promote', 'remove']],
  ['administrator', 'owner', false, []],
  ['administrator', 'administrator', false, []],
  ['administrator', 'member', false, ['remove']],
  ['member', 'owner', false, []],
  ['member', 'administrator', false, []],
  ['member', 'member', false, []],
  ['administrator', 'administrator', true, []],
  ['member', 'member', true, []],
  ['administrator', 'member', true, []],
  [null, 'member', false, []],
  [null, 'administrator', false, []],
  [null, 'owner', false, []],
]

it.each(cases)('S20 akter %s, cilj %s, sopstveni red %s', (actor, target, self, expected) => {
  expect([...memberActions(actor, target, self)].sort()).toEqual(expected)
})
