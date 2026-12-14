import type { User } from '../../context/AuthContextSession'

export interface PortalFixtureUser extends User {
  isBaptised?: boolean
  leadershipTitle?: string
  leadershipTitles?: string[]
  hasAuthority?: boolean
}

export const portalRoles: string[] = ['ELDER', 'ADMIN', 'SUPER_ADMIN', 'PASTOR', 'DEACON', 'CHURCH_ADMIN']

function staffUser(username: string, role: string): PortalFixtureUser {
  return { username, churchId: '1', permissions: [], roles: [role] }
}

export const plainBaptised: PortalFixtureUser = {
  username: 'plain-baptised',
  churchId: '1',
  permissions: ['MEMBERS:VIEW'],
  roles: ['MEMBER'],
  isBaptised: true,
}

export const plainNonBaptised: PortalFixtureUser = {
  username: 'plain-non-baptised',
  churchId: '1',
  permissions: ['MEMBERS:VIEW'],
  roles: ['MEMBER'],
  isBaptised: false,
}

export const elder: PortalFixtureUser = staffUser('elder-user', 'ELDER')

export const admin: PortalFixtureUser = staffUser('admin-user', 'ADMIN')

export const superAdmin: PortalFixtureUser = staffUser('super-admin-user', 'SUPER_ADMIN')

export const pastor: PortalFixtureUser = staffUser('pastor-user', 'PASTOR')

export const deacon: PortalFixtureUser = staffUser('deacon-user', 'DEACON')

export const churchAdmin: PortalFixtureUser = staffUser('church-admin-user', 'CHURCH_ADMIN')

export const leadershipTitle: PortalFixtureUser = {
  username: 'title-holder',
  churchId: '1',
  permissions: ['MEMBERS:VIEW'],
  roles: ['MEMBER'],
  isBaptised: true,
  leadershipTitle: 'Choir Leader',
  leadershipTitles: ['Choir Leader'],
  hasAuthority: true,
}

export const portalUsers: PortalFixtureUser[] = [elder, admin, superAdmin, pastor, deacon, churchAdmin]

export const nonPortalUsers: PortalFixtureUser[] = [plainBaptised, plainNonBaptised, leadershipTitle]
