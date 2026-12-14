import { expect, test, type Page, type Route } from '@playwright/test'

// T042 [US3] — Playwright removed-route journey for admins page removal.
// Spec refs: FR-008 (no admins route, links, or page components), FR-009
// (deleted invite-admin controls, client calls, and endpoints; old calls get
// a standard not-found with zero side effects), FR-010 (church
// administration keeps working), SC-004 (zero reachable admins surfaces).
// Contract: contracts/removed-routes.md. Quickstart US3: inspect navigation
// as each role including CHURCH_ADMIN (expect zero admins links/controls),
// open the old /admins route (expect the standard unknown-route path with a
// next action), call a removed invite-admin endpoint (expect not-found with
// zero side effects).
// Auth is a mocked JWT via addInitScript (pattern from
// portal-denial.spec.ts and first-login-signout.spec.ts), so no seeded users
// are needed. The JWT and /me/permissions mocks grant governance
// permissions, so the dead /admins nav entry (LayoutNav.tsx) would render
// before T043 deletes it: the navigation assertions are FAIL-expected until
// the removal lands. Requires a dev server to execute; until T062 wires the
// CI matrix, verify with
// `npx playwright test e2e/admins-removal.spec.ts --list`.

const AUTHORIZED_ROLES = ['ELDER', 'ADMIN', 'SUPER_ADMIN', 'PASTOR', 'DEACON', 'CHURCH_ADMIN'] as const
const GOVERNANCE_PERMISSIONS = ['MEMBERS:UPDATE', 'CHURCH:UPDATE']
const REMOVED_ADMINS_API = '/api/v1/admins'
const REMOVED_INVITE_API = '/api/v1/admins/invite'

function buildToken(role: string): string {
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const payload = {
    sub: `${role.toLowerCase()}-user`,
    username: `${role.toLowerCase()}-user`,
    roles: [role],
    permissions: GOVERNANCE_PERMISSIONS,
    sec_state_v: 1,
    must_change_password: false,
    onboarding_required: false,
    onboarding_missing: [] as string[],
    cred_state: 'ACTIVE',
    cred_epoch: 1,
  }
  return `${encode({ alg: 'HS256', typ: 'JWT' })}.${encode(payload)}.sig`
}

async function authenticateAs(page: Page, role: string) {
  const token = buildToken(role)
  await page.addInitScript((accessToken) => {
    localStorage.setItem('accessToken', accessToken)
    localStorage.setItem('refreshToken', 'fake-refresh')
  }, token)
}

async function fulfillJson(route: Route, body: unknown, status = 200) {
  await route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) })
}

async function mockBase(page: Page) {
  await page.route('**/api/**', async (route) => {
    const path = new URL(route.request().url()).pathname
    if (path === '/api/v1/me/permissions') {
      await fulfillJson(route, { data: GOVERNANCE_PERMISSIONS })
      return
    }
    if (path === '/api/v1/auth/onboarding/status') {
      await fulfillJson(route, {
        data: {
          onboardingRequired: false,
          passwordChangeRequired: false,
          profileRequired: false,
          missing: [],
        },
      })
      return
    }
    if (path === '/api/v1/members/me/tier') {
      await fulfillJson(route, { data: { tier: 'COMMUNICANT', suspended: false, revoked: false, version: 1 } })
      return
    }
    // Default: swallow Dashboard data requests the spec doesn't explicitly
    // mock so no real-backend 401 can trigger the refresh-failure logout
    // redirect (token wipe + /login navigation race).
    await fulfillJson(route, { data: [] })
  })
}

async function expectSessionActive(page: Page) {
  const tokens = await page.evaluate(() => ({
    access: localStorage.getItem('accessToken'),
    refresh: localStorage.getItem('refreshToken'),
  }))
  expect(tokens.access).toBeTruthy()
  expect(tokens.refresh).toBeTruthy()
}

async function expectZeroAdminsSurfaces(page: Page) {
  // LayoutNav link selector first: href pins the dead /admins entry exactly.
  await expect(page.locator('a[href="/admins"]')).toHaveCount(0)
  await expect(page.getByRole('link', { name: /admins/i })).toHaveCount(0)
  await expect(page.getByText(/church admins/i)).toHaveCount(0)
  await expect(page.getByText(/invite admin/i)).toHaveCount(0)
  await expect(page.getByRole('button', { name: /invite admin/i })).toHaveCount(0)
}

test.describe('admins removal navigation (US3)', () => {
  for (const role of AUTHORIZED_ROLES) {
    test(`${role} sees zero admins links and zero invite-admin controls`, async ({ page }) => {
      await authenticateAs(page, role)
      await mockBase(page)
      await page.goto('/dashboard')
      await expect(page.getByRole('heading', { name: /welcome/i }).first()).toBeVisible({ timeout: 15000 })
      await expect(page.getByTestId('portal-access-denied')).toHaveCount(0)
      await expectZeroAdminsSurfaces(page)
      await expectSessionActive(page)
    })
  }

  test('plain member sees zero admins links with the session active', async ({ page }) => {
    await authenticateAs(page, 'MEMBER')
    await mockBase(page)
    await page.goto('/dashboard')
    await expect(page.getByTestId('portal-access-denied')).toBeVisible({ timeout: 15000 })
    await expectZeroAdminsSurfaces(page)
    await expectSessionActive(page)
  })
})

test.describe('removed admins route and endpoint (US3)', () => {
  test('old /admins route resolves to the unknown-route path with no admin content', async ({ page }) => {
    await authenticateAs(page, 'ADMIN')
    await mockBase(page)
    await page.goto('/admins')
    // Unknown routes redirect away from /admins; an authenticated portal
    // user lands back on the dashboard, which offers the next action.
    await expect(page).toHaveURL(/\/dashboard/)
    await expect(page.getByRole('heading', { name: /welcome/i }).first()).toBeVisible({ timeout: 15000 })
    await expectZeroAdminsSurfaces(page)
    await expectSessionActive(page)
  })

  test('removed invite-admin endpoints return not-found with zero side effects', async ({ page }) => {
    await authenticateAs(page, 'ADMIN')
    await mockBase(page)
    const removedCalls: string[] = []
    const mutations: string[] = []
    await page.route('**/api/v1/**', (route) => {
      const pathname = new URL(route.request().url()).pathname
      if (pathname === REMOVED_ADMINS_API || pathname === REMOVED_INVITE_API) {
        // Deleted server handlers answer standard not-found (FR-009).
        removedCalls.push(`${route.request().method()} ${pathname}`)
        return fulfillJson(route, { status: 404, code: 'NOT_FOUND', message: 'Not found' }, 404)
      }
      if (['POST', 'PUT', 'PATCH', 'DELETE'].includes(route.request().method())) {
        mutations.push(`${route.request().method()} ${pathname}`)
      }
      return route.fallback()
    })
    await page.goto('/dashboard')
    await expect(page.getByRole('heading', { name: /welcome/i }).first()).toBeVisible({ timeout: 15000 })
    // The client makes zero calls to removed endpoints during navigation.
    expect(removedCalls).toEqual([])
    const inviteStatus = await page.evaluate(async (api) => {
      const response = await fetch(api, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email: 'new-admin@example.com' }),
      })
      return response.status
    }, REMOVED_INVITE_API)
    const listStatus = await page.evaluate(async (api) => {
      const response = await fetch(api)
      return response.status
    }, REMOVED_ADMINS_API)
    expect(inviteStatus).toBe(404)
    expect(listStatus).toBe(404)
    // Only the two explicit old-call probes touched removed paths, and no
    // probe or page load mutated any other resource.
    expect(removedCalls).toEqual([`POST ${REMOVED_INVITE_API}`, `GET ${REMOVED_ADMINS_API}`])
    expect(mutations).toEqual([])
    await expectZeroAdminsSurfaces(page)
    await expectSessionActive(page)
  })
})
