export type Role = 'owner' | 'administrator' | 'member'

export type Member = {
  id: string
  name: string
  role: Role
  online: boolean
}

export type MembersSource = {
  changeRole(guildId: string, userId: string, role: Exclude<Role, 'owner'>): Promise<void>
  remove(guildId: string, userId: string): Promise<void>
  list(guildId: string): Promise<readonly Member[]>
}
