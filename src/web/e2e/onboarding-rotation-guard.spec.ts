import { expect, test, type Page, type Route } from '@playwright/test'

// Mocked rotation-guard journeys. No helper builds a
// rotation-required session, so this file injects a rotation
// token and mocks APIs as sibling journey specs do.
// Default viewport applies. The guard asserts redirects,
// not layout, so the viewport matrix does not fit here.

const ROTATION_STATUS = {
  onboardingRequired: true,
  passwordChangeRequired: true,
  profileRequired: true,
  missing: ['PASSWORD', 'PROFILE'],
}

function buildToken(roles: string[]): string {
  const encode = (value: unknown): string => Buffer.from(JSON.stringify(value)).toString('base64')
  const payload = {
    sub: 'rotation-user',
    username: 'rotation-user',
    roles,
    permissions: roles.map((role) => `ROLE_${role}`),
    sec_state_v: 1,
    must_change_password: true,
    onboarding_required: true,
    onboarding_missing: ['PASSWORD', 'PROFILE'],
    cred_state: 'TEMPORARY',
    cred_epoch: 1,
  }
  return `${encode({ alg: 'HS256', typ: 'JWT' })}.${encode(payload)}.sig`
}

async function authenticate(page: Page, roles: string[]): Promise<void> {
  const token = buildToken(roles)
  await page.addInitScript((accessToken) => {
    localStorage.setItem('accessToken', accessToken as string)
    localStorage.setItem('refreshToken', 'fake-refresh')
  }, token)
}

async function fulfillJson(route: Route, body: unknown, status = 200): Promise<void> {
  await route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) })
}

async function mockBase(page: Page, permissions: string[]): Promise<void> {
  await page.route('**/api/v1/me/permissions', (route) => fulfillJson(route, { data: permissions }))
  await page.route('**/api/v1/auth/onboarding/status', (route) =>
    fulfillJson(route, { data: ROTATION_STATUS }),
  )
  await page.route('**/api/v1/members/me/tier', (route) =>
    fulfillJson(route, { data: { tier: 'COMMUNICANT', suspended: false, revoked: false, version: 1 } }),
  )
}

async function resumeFrom(page: Page): Promise<unknown> {
  return page.evaluate(() => (window.history.state as { usr?: { from?: unknown } } | null)?.usr?.from ?? null)
}

test('rotation user on /onboarding lands on /first-login with resume state', async ({ page }) => {
  await authenticate(page, ['SUPER_ADMIN'])
  await mockBase(page, ['MEMBERS:READ'])
  await page.goto('/onboarding')
  await expect(page).toHaveURL(/\/first-login/, { timeout: 15000 })
  await expect(page.locator('#currentPassword')).toBeVisible({ timeout: 15000 })
  expect(await resumeFrom(page)).toBe('/onboarding')
})

test('rotation user without portal role on portal page lands on /first-login', async ({ page }) => {
  await authenticate(page, ['MEMBER'])
  await mockBase(page, [])
  await page.goto('/dashboard')
  await expect(page).toHaveURL(/\/first-login/, { timeout: 15000 })
  await expect(page.locator('#currentPassword')).toBeVisible({ timeout: 15000 })
  await expect(page.getByText(/no portal access/i)).toHaveCount(0)
  await expect(page.getByText(/access denied/i)).toHaveCount(0)
})
