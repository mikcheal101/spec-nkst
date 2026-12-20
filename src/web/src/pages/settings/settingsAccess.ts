// Single authority model for /settings. The route gate (App.tsx), the nav item
// (LayoutNav.tsx) and the tab admission (Settings.tsx) all derive from these
// groups, so a tab can never be declared legitimate for a principal the route
// redirects. Each group is an OR-set: holding any one authority mounts the tab.
//
// A group is exactly the read authority set of the endpoint its panel calls
// first; action authorities (update/delete) stay inside the panels. Mounting a
// tab for an authority the endpoint rejects is a guaranteed 403, and omitting an
// authority the endpoint accepts makes the tab unreachable for its principal.
//
// Backend sources:
// - GET /roles: RoleController#fetchRoles -> hasAuthority('can_view_roles')
//   (normalized to ROLES:VIEW).
// - GET /users: UserGovernanceController#listUsers -> MEMBERS:READ,
//   MEMBERS:VIEW, can_view_members, SETTINGS:READ, can_read_settings.
// - GET /system-configurations: SystemConfigurationController#list ->
//   SETTINGS:READ, can_read_settings, SETTINGS:VIEW, can_view_settings.
// - Audit log view: AUDIT:READ.

export type SettingsTabKey = 'roles' | 'users' | 'config' | 'audit'

export const SETTINGS_TAB_PERMISSIONS: Record<SettingsTabKey, readonly string[]> = {
  // GET /roles is authorized by can_view_roles (ROLES:VIEW) only.
  roles: ['ROLES:VIEW'],
  // GET /users: the user list is the panel's first unconditional call.
  users: ['MEMBERS:READ', 'MEMBERS:VIEW', 'can_view_members', 'SETTINGS:READ', 'can_read_settings'],
  // GET /system-configurations: SETTINGS:UPDATE only authorizes the PUT.
  config: ['SETTINGS:READ', 'can_read_settings', 'SETTINGS:VIEW', 'can_view_settings'],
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
