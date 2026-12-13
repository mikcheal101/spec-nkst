import { expect, test, type Page, type Route } from '@playwright/test'
import { runViewportMatrix } from './helpers/viewport-matrix'

// Mocked stepper journey. No live stack needed.
// Covers bar, states, ARIA, and overflow at 1920, 768, 375.

function buildToken(): string {
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const payload = {
    sub: 'onboarding-user',
    username: 'onboarding-user',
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

async function mockBase(page: Page, status: unknown) {
  await page.route('**/api/v1/me/permissions', (route) => fulfillJson(route, { data: ['MEMBERS:READ'] }))
  await page.route('**/api/v1/auth/onboarding/status', (route) => fulfillJson(route, { data: status }))
  await page.route('**/api/v1/members/me/tier', (route) =>
    fulfillJson(route, { data: { tier: 'COMMUNICANT', suspended: false, revoked: false, version: 1 } }),
  )
}

const initialStatus = {
  onboardingRequired: true,
  passwordChangeRequired: true,
  profileRequired: true,
  missing: ['PASSWORD', 'PROFILE'],
}

const midStatus = {
  onboardingRequired: true,
  passwordChangeRequired: false,
  profileRequired: true,
  missing: ['PROFILE'],
}

test('onboarding initial states announce Step 1 of 2 at matrix', async ({ page }) => {
  await authenticate(page)
  await mockBase(page, initialStatus)
  await page.goto('/onboarding')
  const stepper = page.getByTestId('onboarding-stepper')
  await expect(stepper).toBeVisible({ timeout: 15000 })
  await runViewportMatrix(page, '.onboarding', async () => {
    await expect(page.getByRole('progressbar', { name: /onboarding progress/i })).toBeVisible()
    await expect(page.getByTestId('onboarding-step-password')).toHaveAttribute('aria-current', 'step')
    await expect(page.getByTestId('onboarding-step-profile')).not.toHaveAttribute('aria-current', 'step')
    await expect(page.getByTestId('onboarding-stepper-position')).toHaveText('Step 1 of 2')
  })
})

test('onboarding mid states announce Step 2 of 2 at matrix', async ({ page }) => {
  await authenticate(page)
  await mockBase(page, midStatus)
  await page.goto('/onboarding')
  const stepper = page.getByTestId('onboarding-stepper')
  await expect(stepper).toBeVisible({ timeout: 15000 })
  await runViewportMatrix(page, '.onboarding', async () => {
    await expect(page.getByRole('progressbar', { name: /onboarding progress/i })).toHaveAttribute('aria-valuenow', '50')
    await expect(page.getByTestId('onboarding-step-password')).not.toHaveAttribute('aria-current', 'step')
    await expect(page.getByTestId('onboarding-step-profile')).toHaveAttribute('aria-current', 'step')
    await expect(page.getByTestId('onboarding-stepper-position')).toHaveText('Step 2 of 2')
    await expect(page.getByTestId('onboarding-stepper-position')).toHaveAttribute('aria-live', 'polite')
  })
})
