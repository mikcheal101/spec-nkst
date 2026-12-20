// Single authority model for /settings. The route gate (App.tsx), the nav item
// (LayoutNav.tsx) and the tab admission (Settings.tsx) all derive from these
// groups, so a tab can never be declared legitimate for a principal the route
// redirects. Each group is an OR-set: holding any one authority mounts the tab.
// GET /roles is authorized by can_view_roles (ROLES:VIEW) only; GET /users by
// MEMBERS:READ/VIEW, can_view_members, SETTINGS:READ or can_read_settings; the
// remaining tabs follow the authorities their panels call.

export type SettingsTabKey = 'roles' | 'users' | 'config' | 'audit'

export const SETTINGS_TAB_PERMISSIONS: Record<SettingsTabKey, readonly string[]> = {
  roles: ['ROLES:VIEW', 'ROLES:READ', 'ROLES:UPDATE', 'ROLES:DELETE'],
  users: ['USERS:READ', 'USERS:UPDATE', 'ROLES:READ', 'ROLES:UPDATE', 'SETTINGS:UPDATE'],
  config: ['SETTINGS:READ', 'SETTINGS:UPDATE', 'CONFIG:READ', 'CONFIG:UPDATE'],
  audit: ['AUDIT:READ'],
}

/** Union of every tab authority: the exact admission set for the route and nav. */
export const SETTINGS_ROUTE_PERMISSIONS: string[] = [
  ...new Set(Object.values(SETTINGS_TAB_PERMISSIONS).flat()),
]

/** True when the principal may mount the tab (any authority in its group). */
export function canAccessSettingsTab(
  tab: SettingsTabKey,
  hasPermission: (required: string | string[]) => boolean,
): boolean {
  return SETTINGS_TAB_PERMISSIONS[tab].some((permission) => hasPermission(permission))
}
