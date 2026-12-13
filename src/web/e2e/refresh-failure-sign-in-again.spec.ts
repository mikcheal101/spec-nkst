import { expect, test, type Page, type Route } from '@playwright/test'

const PERMISSIONS = ['MEMBERS:READ']

function buildToken(overrides: Record<string, unknown> = {}): string {
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const payload = {
    sub: 'first-login-user',
    username: 'first-login-user',
    roles: ['MEMBER'],
    permissions: PERMISSIONS,
    sec_state_v: 1,
    must_change_password: true,
    onboarding_required: false,
    onboarding_missing: [] as string[],
    cred_state: 'TEMPORARY',
    cred_epoch: 0,
    ...overrides,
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

test('refresh failure offers sign-in action and reaches login in 10 seconds', async ({ page }) => {
  await authenticate(page)
  await page.route('**/api/v1/me/permissions', (route) => fulfillJson(route, { data: PERMISSIONS }))
  await page.route('**/api/v1/auth/first-login/change-password', (route) =>
    fulfillJson(route, { data: { changed: true } }),
  )
  await page.route('**/api/v1/auth/sign-in', (route) =>
    fulfillJson(route, { message: 'Session refresh failed' }, 401),
  )

  await page.goto('/first-login')
  await page.locator('#currentPassword').fill('Temp!Passw0rd123')
  await page.locator('#newPassword').fill('Rotated!Passw0rd123')
  await page.locator('#confirmPassword').fill('Rotated!Passw0rd123')
  await page.getByRole('button', { name: /update password/i }).click()

  await expect(page.getByRole('alert').filter({ hasText: /session could not be refreshed/i })).toBeVisible()

  // Selector maps to locale key firstLogin.signInAgainAction.
  const signInAgain = page.getByRole('button', { name: /sign in with new password/i })
  await expect(signInAgain).toBeVisible()

  // SC-001 bound: navigation to /login stays under 10 seconds from activation.
  const startedAt = Date.now()
  await signInAgain.click()
  await expect(page).toHaveURL(/\/login/, { timeout: 10000 })
  expect(Date.now() - startedAt).toBeLessThan(10000)

  // Banner action clears tokens so a stale session cannot persist.
  const tokens = await page.evaluate(() => ({
    access: localStorage.getItem('accessToken'),
    refresh: localStorage.getItem('refreshToken'),
  }))
  expect(tokens.access).toBeNull()
  expect(tokens.refresh).toBeNull()
})
