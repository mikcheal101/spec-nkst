import { expect, test, type Page, type Route } from '@playwright/test'

// US1 profile access journey. Uses mocked routes. Needs no live stack.
// Proves secondary 403/404 never denies the main form, true denial
// keeps exact copy, and each loader settles with zero stuck spinners.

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

async function mockBase(page: Page, statusHandler: (route: Route) => Promise<void>) {
  await page.route('**/api/v1/me/permissions', (route) =>
    fulfillJson(route, { data: ['PROFILE:READ', 'PROFILE:UPDATE'] }),
  )
  await page.route('**/api/v1/auth/onboarding/status', statusHandler)
  await page.route('**/api/v1/members/me/tier', (route) =>
    fulfillJson(route, { data: { tier: 'COMMUNICANT', suspended: false, revoked: false, version: 1 } }),
  )
  await page.route('**/api/v1/profile', (route) => fulfillJson(route, { data: cleanProfile }))
}

async function expectSettled(page: Page) {
  await expect(page.locator('input[name="firstName"]')).toHaveValue('Jane')
  await expect(page.locator('.spinner')).toHaveCount(0)
}

test('secondary 403 keeps the main form usable with a neutral fallback', async ({ page }) => {
  await authenticate(page)
  await mockBase(page, (route) =>
    fulfillJson(route, { status: 403, code: 'FORBIDDEN', message: 'Denied' }, 403),
  )
  await page.goto('/profile')
  await expectSettled(page)
  await expect(page.getByTestId('account-profile-unavailable')).toBeVisible()
  await expect(page.getByTestId('profile-access-denied')).toHaveCount(0)
  await expect(page.getByTestId('profile-load-error')).toHaveCount(0)
})

test('secondary 404 keeps the main form usable with a neutral fallback', async ({ page }) => {
  await authenticate(page)
  await mockBase(page, (route) =>
    fulfillJson(route, { status: 404, code: 'NOT_FOUND', message: 'Missing' }, 404),
  )
  await page.goto('/profile')
  await expectSettled(page)
  await expect(page.getByTestId('account-profile-unavailable')).toBeVisible()
  await expect(page.getByTestId('profile-access-denied')).toHaveCount(0)
  await expect(page.getByTestId('profile-load-error')).toHaveCount(0)
})

test('true main denial keeps fail-closed panel with exact copy', async ({ page }) => {
  await authenticate(page)
  await page.route('**/api/v1/me/permissions', (route) =>
    fulfillJson(route, { data: ['PROFILE:READ', 'PROFILE:UPDATE'] }),
  )
  await page.route('**/api/v1/auth/onboarding/status', (route) => fulfillJson(route, { data: cleanStatus }))
  await page.route('**/api/v1/members/me/tier', (route) =>
    fulfillJson(route, { data: { tier: 'COMMUNICANT', suspended: false, revoked: false, version: 1 } }),
  )
  await page.route('**/api/v1/profile', (route) =>
    fulfillJson(route, { status: 403, code: 'FORBIDDEN', message: 'Denied' }, 403),
  )
  await page.goto('/profile')
  const panel = page.getByTestId('profile-access-denied')
  await expect(panel).toBeVisible({ timeout: 15000 })
  await expect(panel).toContainText('Access denied')
  await expect(panel).toContainText('Contact your church administrator for access.')
  await expect(panel.getByRole('button')).toHaveCount(0)
  await expect(page.locator('input[name="firstName"]')).toHaveCount(0)
})
