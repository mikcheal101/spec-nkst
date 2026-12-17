export interface UserRow {
  id: string | number | undefined
  username: string
  initial: string
  roles: string[]
  status: string
  isActive: boolean
  isSuperAdmin: boolean
  isRoot: boolean
}

/**
 * Normalizes a raw user payload once so the view never reads unvalidated
 * fields directly. Missing roles, status, and identity fields fall back to
 * the same defaults the view used before.
 */
export function normalizeUserRow(user: any): UserRow {
  const roles: string[] = Array.isArray(user?.roles) ? user.roles.map((role: unknown) => String(role)) : []
  const status = String(user?.status || 'ACTIVE')
  const username = String(user?.username ?? '')
  return {
    id: user?.id,
    username,
    initial: username.charAt(0).toUpperCase(),
    roles,
    status,
    isActive: status.toLowerCase() === 'active',
    isSuperAdmin: roles.some((role) => role.toUpperCase().includes('SUPER_ADMIN')),
    isRoot: Boolean(user?.isRootSuperAdmin || user?.rootSuperAdmin),
  }
}
