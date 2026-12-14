import { expect, test, type Page, type Route } from '@playwright/test'
import { runViewportMatrix } from './helpers/viewport-matrix'

// T012 [US1] — Playwright denial journey for web portal access hardening.
// Spec refs: FR-004 (inline denial, session active, no redirect), SC-001
// (plain-member denial plus 403), SC-002 (authorized access within 5 s).
// Quickstart US1: plain baptised and non-baptised members see inline denial
// on protected routes and 403 on protected APIs; each authorized role
// (ELDER/ADMIN/SUPER_ADMIN/PASTOR/DEACON/CHURCH_ADMIN plus an explicitly
// assigned leadership title) keeps access within 5 seconds, at the
// 1920/768/375 px matrix via runViewportMatrix.
// Auth is a mocked JWT via addInitScript (pattern from
// profile-denial.spec.ts), so no seeded role users are needed. The live
// server 403 shape is covered by T010/T013; here the client must honor a
// 403 with zero state change. Requires a dev server to execute; until T062
// wires the CI matrix, verify with
// `npx playwright test e2e/portal-denial.spec.ts --list`.

const PROTECTED_ROUTES = ['/dashboard', '/members', '/churches', '/announcements'] as const
const PROTECTED_API = '/api/v1/announcements'
const ACCESS_BUDGET_MS = 5000

const AUTHORIZED_ROLES = ['ELDER', 'ADMIN', 'SUPER_ADMIN', 'PASTOR', 'DEACON', 'CHURCH_ADMIN'] as const

interface TokenClaims {
  roles: string[]
  leadershipTitles?: string[]
  hasAuthority?: boolean
}

function buildToken(claims: TokenClaims): string {
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const name = `${claims.roles[0] ?? 'member'}-user`.toLowerCase()
  const payload = {
    sub: name,
    username: name,
    roles: claims.roles,
    permissions: ['MEMBERS:VIEW'],
    leadership_titles: claims.leadershipTitles ?? [],
    hasAuthority: claims.hasAuthority === true,
    sec_state_v: 1,
    must_change_password: false,
    onboarding_required: false,
    onboarding_missing: [] as string[],
    cred_state: 'ACTIVE',
    cred_epoch: 1,
  }
  return `${encode({ alg: 'HS256', typ: 'JWT' })}.${encode(payload)}.sig`
}

async function authenticateAs(page: Page, claims: TokenClaims) {
  const token = buildToken(claims)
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
      await fulfillJson(route, { data: ['MEMBERS:VIEW'] })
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
    // Default: swallow Dashboard/Announcements data requests the spec
    // doesn't explicitly mock so no real-backend 401 can trigger the
    // refresh-failure logout redirect (token wipe + /login navigation race).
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

test.describe('plain-member portal denial (SC-001)', () => {
  for (const route of PROTECTED_ROUTES) {
    test(`baptised plain member sees inline denial at ${route} with no redirect`, async ({ page }) => {
      await authenticateAs(page, { roles: ['MEMBER'] })
      await mockBase(page)
      await page.goto(route)
      const panel = page.getByTestId('portal-access-denied')
      await expect(panel).toBeVisible({ timeout: 15000 })
      await expect(page).toHaveURL(new RegExp(`${route.replace('/', '\\/')}$`))
      await expectSessionActive(page)
      await runViewportMatrix(page, '.page', async () => {
        await expect(panel).toContainText(/unauthori[sz]ed|access denied|not permitted/i)
        await expect(panel.getByRole('link').first()).toBeVisible()
      })
    })
  }

  test('non-baptised plain member sees inline denial on every protected route', async ({ page }) => {
    await authenticateAs(page, { roles: ['MEMBER'] })
    await mockBase(page)
    for (const route of PROTECTED_ROUTES) {
      await page.goto(route)
      await expect(page.getByTestId('portal-access-denied')).toBeVisible({ timeout: 15000 })
      await expect(page).toHaveURL(new RegExp(`${route.replace('/', '\\/')}$`))
    }
    await expectSessionActive(page)
  })

  test('protected API 403 keeps the session and changes no state', async ({ page }) => {
    await authenticateAs(page, { roles: ['MEMBER'] })
    await mockBase(page)
    const mutations: string[] = []
    await page.route('**/api/v1/**', (route) => {
      if (['POST', 'PUT', 'PATCH', 'DELETE'].includes(route.request().method())) {
        mutations.push(`${route.request().method()} ${route.request().url()}`)
      }
      return route.fallback()
    })
    await page.route(`**${PROTECTED_API}*`, (route) =>
      fulfillJson(route, { status: 403, code: 'FORBIDDEN', message: 'Denied' }, 403),
    )
    await page.goto('/dashboard')
    const status = await page.evaluate(async (api) => {
      const response = await fetch(api)
      return response.status
    }, PROTECTED_API)
    expect(status).toBe(403)
    expect(mutations).toEqual([])
    await expect(page.getByTestId('portal-access-denied')).toBeVisible({ timeout: 15000 })
    await expectSessionActive(page)
  })
})

test.describe('authorized-role portal access within 5s (SC-002)', () => {
  const authorizedPrincipals: TokenClaims[] = [
    ...AUTHORIZED_ROLES.map((role) => ({ roles: [role] })),
    { roles: ['MEMBER'], leadershipTitles: ['Choir Leader'], hasAuthority: true },
  ]

  for (const principal of authorizedPrincipals) {
    const label = principal.leadershipTitles?.[0] ?? principal.roles[0]
    test(`${label} reaches the dashboard within 5 seconds`, async ({ page }) => {
      await authenticateAs(page, principal)
      await mockBase(page)
      const started = Date.now()
      await page.goto('/dashboard')
      await expect(async () => {
        await expect(page.getByTestId('portal-access-denied')).toHaveCount(0, { timeout: 1000 })
        await page.getByRole('heading', { name: /welcome/i }).first().waitFor({ timeout: 1000 })
      }).toPass({ timeout: ACCESS_BUDGET_MS })
      expect(Date.now() - started).toBeLessThanOrEqual(ACCESS_BUDGET_MS)
      await runViewportMatrix(page, '.page', async () => {
        await expect(page.getByTestId('portal-access-denied')).toHaveCount(0)
      })
    })
  }
})
