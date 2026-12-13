import { expect, test, type Page, type Route } from '@playwright/test'
import { runViewportMatrix } from './helpers/viewport-matrix'

// Mocked dashboard journeys. No live stack needed.
// Covers fallback copy, no reason leak, and layout stability.

function buildToken(): string {
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const payload = {
    sub: 'dashboard-user',
    username: 'dashboard-user',
    roles: ['SUPER_ADMIN'],
    permissions: ['MEMBERS:READ'],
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

function countersWith(availability: Record<string, { status: string; value?: number; reason?: string }>) {
  return {
    dailyMessage: null,
    members: 12,
    contributions: 5000,
    churches: 3,
    projects: 2,
    announcements: 4,
    availability,
  }
}

const available = (value = 1) => ({ status: 'AVAILABLE', value })
const unavailable = (reason = 'PROVIDER_TIMEOUT') => ({ status: 'UNAVAILABLE', reason })

async function mockBase(page: Page, counters: unknown) {
  await page.route('**/api/v1/me/permissions', (route) => fulfillJson(route, { data: ['MEMBERS:READ'] }))
  await page.route('**/api/v1/auth/onboarding/status', (route) =>
    fulfillJson(route, {
      data: { onboardingRequired: false, passwordChangeRequired: false, profileRequired: false, missing: [] },
    }),
  )
  await page.route('**/api/v1/members/me/tier', (route) =>
    fulfillJson(route, { data: { tier: 'COMMUNICANT', suspended: false, revoked: false, version: 1 } }),
  )
  await page.route('**/api/v1/dashboard/counters', (route) => fulfillJson(route, { data: counters }))
}

const leakedReasons = ['NO_PROVIDER_CONFIGURED', 'PROVIDER_TIMEOUT', 'PROVIDER_ERROR', 'FORBIDDEN']

test('dashboard single provider failure keeps fallback copy exact', async ({ page }) => {
  await authenticate(page)
  await mockBase(
    page,
    countersWith({
      members: unavailable(),
      contributions: available(5000),
      churches: available(3),
      projects: available(2),
      announcements: available(4),
    }),
  )
  await page.goto('/dashboard')
  await expect(page.getByText('Unable to load').first()).toBeVisible({ timeout: 15000 })
  await expect(page.getByText('Please contact your technical team if this persists.').first()).toBeVisible()
  const bodyText = (await page.locator('body').textContent()) ?? ''
  for (const reason of leakedReasons) expect(bodyText).not.toContain(reason)
  expect(await page.locator('.module-card').count()).toBeGreaterThan(0)
  expect(await page.locator('.module-badge').count()).toBeGreaterThan(0)
})

test('dashboard all providers failed stays stable at matrix', async ({ page }) => {
  await authenticate(page)
  await mockBase(
    page,
    countersWith({
      members: unavailable(),
      contributions: unavailable(),
      churches: unavailable(),
      projects: unavailable(),
      announcements: unavailable(),
    }),
  )
  await page.goto('/dashboard')
  await expect(page.getByText('Unable to load').first()).toBeVisible({ timeout: 15000 })
  await runViewportMatrix(page, 'body', async () => {
    await expect(page.getByText('Unable to load').first()).toBeVisible()
    await expect(page.getByText('Please contact your technical team if this persists.').first()).toBeVisible()
    const bodyText = (await page.locator('body').textContent()) ?? ''
    for (const reason of leakedReasons) expect(bodyText).not.toContain(reason)
    expect(await page.locator('.module-card').count()).toBeGreaterThan(0)
  })
})
