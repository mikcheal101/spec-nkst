import type { Page } from '@playwright/test'

/**
 * US6 permission-gated route support.
 *
 * The release fixture's SUPER_ADMIN lacks six granular client permissions
 * (`can_read_pastor`, `can_read_elders`, `can_read_deacons`,
 * `can_read_contribution`, `can_read_projects`, `can_read_notification`, plus
 * the matching `can_view_*` detail permissions), so `PermissionRoute` redirects
 * those routes to /dashboard. That redirect is correct RBAC behavior and MUST
 * NOT be weakened by a visual-polish audit.
 *
 * This helper opens only the CLIENT gate for audit purposes: it intercepts
 * `/api/v1/me/permissions` (fetched once at `AuthProvider` mount, which is
 * what populates `user.permissions` in context), forwards the request upstream
 * with the real session token, and fulfills with the union of the REAL server
 * permissions plus the requested extras. Backend authorization, tokens, data
 * responses, and guard behavior are untouched — whatever the backend serves
 * (rows, empty states, or errors) is what the audit scans.
 *
 * Register BEFORE sign-in: the permissions fetch fires during the login
 * reload, so the mock must already be installed.
 */
export async function grantClientPermissions(page: Page, extra: string[]): Promise<void> {
  await page.route('**/api/v1/me/permissions', async (route) => {
    // The mount-time fetch fires while the stack may still be settling; retry
    // the upstream read so a single slow/empty response cannot wipe the REAL
    // server grants out of the union. Extras are always included, so the
    // client gate opens even in the degraded case (loudly, via the pathname
    // assertion — never a vacuous scan).
    let current: string[] = []
    for (let attempt = 0; attempt < 3 && current.length === 0; attempt += 1) {
      try {
        const upstream = await route.fetch({ timeout: 15000 })
        // The endpoint returns EITHER `{ data: [...] }`/`{ data: { permissions: [...] } }`
        // (api-envelope shape) OR the raw `{ permissions: [...], roles, ... }` object
        // with no `data` envelope — accept every shape.
        const payload: unknown = await upstream.json().catch(() => null)
        const envelope = (payload as { data?: unknown } | null)?.data ?? payload
        const list = Array.isArray(envelope)
          ? envelope
          : Array.isArray((envelope as { permissions?: unknown } | null)?.permissions)
            ? (envelope as { permissions: unknown[] }).permissions
            : []
        current = list.filter((entry): entry is string => typeof entry === 'string')
      } catch {
        current = []
      }
    }
    try {
      const union = [...new Set([...current, ...extra])]
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: union }),
      })
    } catch {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: extra }),
      })
    }
  })
}

/** Client-gate permissions for the six routes the fixture cannot otherwise render. */
export const GATED_ROUTE_PERMISSIONS = [
  'can_read_pastor',
  'can_view_pastor',
  'can_read_elders',
  'can_view_elders',
  'can_read_deacons',
  'can_view_deacons',
  'can_read_contribution',
  'can_read_projects',
  'can_read_notification',
]
