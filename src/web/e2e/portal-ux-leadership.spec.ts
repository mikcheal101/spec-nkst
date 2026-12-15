import { expect, test, type Page, type Route } from '@playwright/test'

// T034 [US4] — Playwright leadership assign/remove journey.
// Spec refs: FR-022 (assign, view, update, remove titles on existing
// members only; removal keeps member and marks title inactive), SC-014
// (assign, view, update, remove for pastor, elder, deacon with zero
// dead links). Contract: contracts/leadership-assignment.openapi.yaml.
// Auth is a mocked JWT via addInitScript (pattern from
// admins-removal.spec.ts), so no seeded users are needed. Requires a dev
// server to execute; until the suite runs in CI, verify with
// `npx playwright test e2e/portal-ux-leadership.spec.ts --list`.

const LEADERSHIP_PERMISSIONS = [
  'can_read_pastor',
  'can_create_pastor',
  'can_update_pastor',
  'can_delete_pastor',
  'can_read_elders',
  'can_create_elders',
  'can_delete_elders',
  'can_read_deacons',
  'can_create_deacons',
  'can_delete_deacons',
  'can_read_members',
  'can_read_church',
]

function buildToken(): string {
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const payload = {
    sub: 'lead-admin',
    username: 'lead-admin',
    roles: ['SUPER_ADMIN'],
    permissions: LEADERSHIP_PERMISSIONS,
    sec_state_v: 1,
    must_change_password: false,
    onboarding_required: false,
    onboarding_missing: [] as string[],
    cred_state: 'ACTIVE',
    cred_epoch: 1,
  }
  return `${encode({ alg: 'HS256', typ: 'JWT' })}.${encode(payload)}.sig`
}

async function authenticate(page: Page) {
  const token = buildToken()
  await page.addInitScript((accessToken) => {
    localStorage.setItem('accessToken', accessToken)
    localStorage.setItem('refreshToken', 'fake-refresh')
  }, token)
}

async function fulfillJson(route: Route, body: unknown, status = 200) {
  await route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) })
}

const MEMBER = {
  id: 10,
  firstName: 'Existing',
  lastName: 'Member',
  middleName: '',
  email: 'existing.member@example.com',
  phoneNumber: '1234567890',
}

const PASTOR_ROW = {
  id: 1,
  firstName: 'Existing',
  lastName: 'Member',
  middleName: '',
  email: 'existing.member@example.com',
  phoneNumber: '1234567890',
  gender: 'Male',
  position: 'Senior Pastor',
  pastorRoleId: 1,
  church: { id: 1, name: 'Grace Church' },
}

async function mockLeadership(page: Page) {
  await page.route('**/api/**', async (route) => {
    const url = new URL(route.request().url())
    const path = url.pathname
    if (path === '/api/v1/me/permissions') {
      await fulfillJson(route, { data: LEADERSHIP_PERMISSIONS })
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
    if (path === '/api/v1/pastors' && route.request().method() === 'GET') {
      await fulfillJson(route, { content: [PASTOR_ROW], totalPages: 1, totalElements: 1 })
      return
    }
    if (path === '/api/v1/pastor-roles') {
      await fulfillJson(route, { content: [{ id: 1, name: 'Senior Pastor' }], totalPages: 1, totalElements: 1 })
      return
    }
    if (path === '/api/v1/churches' && route.request().method() === 'GET') {
      await fulfillJson(route, { content: [{ id: 1, name: 'Grace Church' }], totalPages: 1, totalElements: 1 })
      return
    }
    if (path === '/api/v1/members/search') {
      await fulfillJson(route, { content: [MEMBER], totalPages: 1, totalElements: 1 })
      return
    }
    if (path === '/api/v1/members' && route.request().method() === 'GET') {
      await fulfillJson(route, { content: [MEMBER], totalPages: 1, totalElements: 1 })
      return
    }
    if (path === '/api/v1/elders' && route.request().method() === 'GET') {
      await fulfillJson(route, { content: [], totalPages: 0, totalElements: 0 })
      return
    }
    if (path === '/api/v1/deacons' && route.request().method() === 'GET') {
      await fulfillJson(route, { content: [], totalPages: 0, totalElements: 0 })
      return
    }
    if (path === '/api/v1/deacons/search') {
      await fulfillJson(route, { content: [], totalPages: 0, totalElements: 0 })
      return
    }
    if (path === '/api/v1/pastors/1' && route.request().method() === 'DELETE') {
      await fulfillJson(route, { data: null }, 204)
      return
    }
    await fulfillJson(route, { data: [] })
  })
}

test.describe('leadership entry points (US4)', () => {
  test('pastors, elders, and deacons entries open valid views with zero dead links', async ({ page }) => {
    await authenticate(page)
    await mockLeadership(page)
    const entries = [
      { path: '/pastors', heading: 'Pastors' },
      { path: '/elders', heading: 'Elders' },
      { path: '/deacons', heading: 'Deacons' },
    ]
    for (const entry of entries) {
      await page.goto(entry.path)
      await expect(page.getByRole('heading', { name: entry.heading }).first()).toBeVisible({ timeout: 15000 })
    }
  })
})

test.describe('leadership assign on existing members (US4)', () => {
  test('pastor assign offers existing members only with no new account', async ({ page }) => {
    await authenticate(page)
    await mockLeadership(page)
    await page.goto('/pastors')
    await expect(page.getByRole('heading', { name: 'Pastors' }).first()).toBeVisible({ timeout: 15000 })
    await page.getByRole('button', { name: /add pastor/i }).click()
    await expect(page.getByText(/existing member only/i)).toBeVisible()
    await expect(page.getByText(/no new account/i)).toBeVisible()
    await expect(page.getByPlaceholder(/first name/i)).toHaveCount(0)
  })
})

test.describe('leadership removal keeps member (US4)', () => {
  test('pastor removal keeps the member and marks the title inactive', async ({ page }) => {
    await authenticate(page)
    await mockLeadership(page)
    await page.goto('/pastors')
    await expect(page.getByRole('heading', { name: 'Pastors' }).first()).toBeVisible({ timeout: 15000 })
    await page.locator('[title="Delete"]').first().click()
    await expect(page.getByText(/member record stays/i)).toBeVisible()
    await expect(page.getByText(/title becomes inactive/i)).toBeVisible()
  })
})
