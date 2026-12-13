import { expect, test, type Page, type Route } from '@playwright/test'
import { runViewportMatrix } from './helpers/viewport-matrix'

// Mocked profile journeys. No live stack needed.
// Covers clean load and true-denial panel at 1920, 768, 375.

function buildToken(): string {
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const payload = {
    sub: 'profile-user',
    username: 'profile-user',
    roles: ['SUPER_ADMIN'],
    permissions: ['PROFILE:READ', 'PROFILE:UPDATE'],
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

const cleanStatus = {
  onboardingRequired: false,
  passwordChangeRequired: false,
  profileRequired: false,
  missing: [],
}

const cleanProfile = {
  firstName: 'Jane',
  lastName: 'Doe',
  email: 'jane@test.com',
  phoneNumber: '1234567890',
  username: 'profile-user',
}

async function mockBase(page: Page) {
  await page.route('**/api/v1/me/permissions', (route) =>
    fulfillJson(route, { data: ['PROFILE:READ', 'PROFILE:UPDATE'] }),
  )
  await page.route('**/api/v1/auth/onboarding/status', (route) => fulfillJson(route, { data: cleanStatus }))
  await page.route('**/api/v1/members/me/tier', (route) =>
    fulfillJson(route, { data: { tier: 'COMMUNICANT', suspended: false, revoked: false, version: 1 } }),
  )
}

test('profile clean load shows no denial at matrix', async ({ page }) => {
  await authenticate(page)
  await mockBase(page)
  await page.route('**/api/v1/profile', (route) => fulfillJson(route, { data: cleanProfile }))
  await page.goto('/profile')
  await expect(page.getByRole('heading', { name: /profile/i }).first()).toBeVisible({ timeout: 15000 })
  await expect(page.locator('input[name="firstName"]')).toHaveValue('Jane')
  await runViewportMatrix(page, '.page', async () => {
    await expect(page.getByTestId('profile-access-denied')).toHaveCount(0)
    await expect(page.getByTestId('profile-load-error')).toHaveCount(0)
    await expect(page.locator('input[name="firstName"]')).toHaveValue('Jane')
  })
})

test('profile true denial shows panel with no retry at matrix', async ({ page }) => {
  await authenticate(page)
  await mockBase(page)
  await page.route('**/api/v1/profile', (route) =>
    fulfillJson(route, { status: 403, code: 'FORBIDDEN', message: 'Denied' }, 403),
  )
  await page.goto('/profile')
  const panel = page.getByTestId('profile-access-denied')
  await expect(panel).toBeVisible({ timeout: 15000 })
  await runViewportMatrix(page, '.page', async () => {
    await expect(panel).toContainText('Access denied')
    await expect(panel).toContainText('Contact your church administrator for access.')
    await expect(panel.getByRole('button')).toHaveCount(0)
    await expect(page.locator('input[name="firstName"]')).toHaveCount(0)
  })
  const tokens = await page.evaluate(() => ({
    access: localStorage.getItem('accessToken'),
    refresh: localStorage.getItem('refreshToken'),
  }))
  expect(tokens.access).not.toBeNull()
  expect(tokens.refresh).not.toBeNull()
})
