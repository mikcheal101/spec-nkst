export type PermObj = { id?: number; name?: string; key?: string; legacyAlias?: string; resource?: string; action?: string }
export type RoleLike = { id?: string | number; name: string; description?: string; permissions?: Array<string | PermObj>; displayName?: string; isSystem?: boolean; isProtected?: boolean; active?: boolean }

export function toPermNames(perms: unknown): string[] {
  if (!Array.isArray(perms)) return []
  return perms.map((p: any) => (typeof p === 'string' ? p : p?.name)).filter(Boolean)
}

export function normalizeRole(raw: any): RoleLike {
  return { ...raw, permissions: toPermNames(raw?.permissions) }
}

export function permAction(name: string): string {
  return name.replace(/^CAN_/, '').split('_')[0]?.toLowerCase() || ''
}

export const permActionColor: Record<string, string> = {
  create: 'var(--color-success)',
  read: 'var(--color-accent-strong)',
  view: 'var(--color-accent-strong)',
  update: '#2563eb',
  delete: 'var(--color-danger)',
}

export const permissionGroups: Record<string, string[]> = {
  Members: ['CAN_CREATE_MEMBERS', 'CAN_READ_MEMBERS', 'CAN_VIEW_MEMBERS', 'CAN_UPDATE_MEMBERS', 'CAN_DELETE_MEMBERS'],
  Pastors: ['CAN_CREATE_PASTORS', 'CAN_READ_PASTORS', 'CAN_VIEW_PASTORS', 'CAN_UPDATE_PASTORS', 'CAN_DELETE_PASTORS'],
  Elders: ['CAN_CREATE_ELDERS', 'CAN_READ_ELDERS', 'CAN_VIEW_ELDERS', 'CAN_UPDATE_ELDERS', 'CAN_DELETE_ELDERS'],
  Deacons: ['CAN_CREATE_DEACONS', 'CAN_READ_DEACONS', 'CAN_VIEW_DEACONS', 'CAN_UPDATE_DEACONS', 'CAN_DELETE_DEACONS'],
  Churches: ['CAN_CREATE_CHURCH', 'CAN_READ_CHURCH', 'CAN_VIEW_CHURCH', 'CAN_UPDATE_CHURCH', 'CAN_DELETE_CHURCH'],
  Announcements: ['CAN_CREATE_ANNOUNCEMENTS', 'CAN_READ_ANNOUNCEMENTS', 'CAN_VIEW_ANNOUNCEMENTS', 'CAN_UPDATE_ANNOUNCEMENTS', 'CAN_DELETE_ANNOUNCEMENTS'],
  Contributions: ['CAN_CREATE_CONTRIBUTION', 'CAN_READ_CONTRIBUTION', 'CAN_VIEW_CONTRIBUTION', 'CAN_UPDATE_CONTRIBUTION', 'CAN_DELETE_CONTRIBUTION'],
  Projects: ['CAN_CREATE_PROJECTS', 'CAN_READ_PROJECTS', 'CAN_VIEW_PROJECTS', 'CAN_UPDATE_PROJECTS', 'CAN_DELETE_PROJECTS'],
  Notifications: ['CAN_CREATE_NOTIFICATION', 'CAN_READ_NOTIFICATION', 'CAN_VIEW_NOTIFICATION', 'CAN_UPDATE_NOTIFICATION', 'CAN_DELETE_NOTIFICATION'],
  Settings: ['CAN_CREATE_SETTINGS', 'CAN_READ_SETTINGS', 'CAN_VIEW_SETTINGS', 'CAN_UPDATE_SETTINGS', 'CAN_DELETE_SETTINGS'],
  Roles: ['CAN_CREATE_ROLES', 'CAN_READ_ROLES', 'CAN_VIEW_ROLES', 'CAN_UPDATE_ROLES', 'CAN_DELETE_ROLES'],
  Permissions: ['CAN_CREATE_PERMISSIONS', 'CAN_READ_PERMISSIONS', 'CAN_VIEW_PERMISSIONS', 'CAN_UPDATE_PERMISSIONS', 'CAN_DELETE_PERMISSIONS'],
}

export const ACTION_ORDER = ['create', 'read', 'view', 'update', 'delete']

export function groupRolePermissions(permissions: Array<string | PermObj> | undefined): Record<string, string[]> {
  const grouped: Record<string, string[]> = {}
  for (const p of permissions ?? []) {
    const name = typeof p === 'string' ? p : p?.name
    if (!name) continue
    const action = permAction(name)
    if (!grouped[action]) grouped[action] = []
    const resource = name.replace(/^CAN_\w+_/, '').replace(/_/g, ' ')
    grouped[action].push(resource)
  }
  // Backend permission ordering is not guaranteed stable; sort each group so
  // the role cards (and their visual baselines) are deterministic across
  // requests.
  for (const key of Object.keys(grouped)) grouped[key].sort((a, b) => a.localeCompare(b))
  return grouped
}
