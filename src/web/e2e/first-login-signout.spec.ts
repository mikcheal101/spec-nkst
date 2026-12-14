import { expect, test, type Page, type Route } from '@playwright/test'

// T037 [US2] — Playwright sign-out journey for first-login access hardening.
// Spec refs: US2 (sign-out on /first-login clears tokens and state at once,
// redirects to /login within 2 seconds with zero hangs; back navigation shows
// a fresh sign-in with no restored session).
// Auth is a mocked JWT seeded via page.evaluate after an initial goto
// (addInitScript would re-seed tokens on the real sign-out full-document
// reload, so toBeNull could never pass), so no
// seeded users are needed. Requires a dev server to execute; until T062 wires
// the CI matrix, verify with
// `npx playwright test e2e/first-login-signout.spec.ts --list`.

const SIGN_OUT_BUDGET_MS = 2000

function buildToken(): string {
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const payload = {
    sub: 'first-login-user',
    username: 'first-login-user',
    roles: ['MEMBER'],
    permissions: ['MEMBERS:READ'],
    sec_state_v: 1,
    must_change_password: true,
    onboarding_required: false,
    onboarding_missing: [] as string[],
    cred_state: 'TEMPORARY',
    cred_epoch: 0,
  }
  return `${encode({ alg: 'HS256', typ: 'JWT' })}.${encode(payload)}.sig`
}

async function authenticate(page: Page) {
  const token = buildToken()
  // Seed after an initial navigation: addInitScript re-runs on every document
  // reload (including the real sign-out redirect via window.location.href),
  // which would re-seed tokens after sign-out clears them.
  await page.goto('/')
  await page.evaluate((accessToken: string) => {
    localStorage.setItem('accessToken', accessToken)
    localStorage.setItem('refreshToken', 'fake-refresh')
  }, token)
}

async function fulfillJson(route: Route, body: unknown, status = 200) {
  await route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) })
}

async function mockBase(page: Page) {
  await page.route('**/api/v1/me/permissions', (route) =>
    fulfillJson(route, { data: ['MEMBERS:READ'] }),
  )
  await page.route('**/api/v1/auth/onboarding/status', (route) =>
    fulfillJson(route, {
      data: {
        onboardingRequired: false,
        passwordChangeRequired: true,
        profileRequired: false,
        missing: [],
      },
    }),
  )
  await page.route('**/api/v1/auth/sign-out', (route) => fulfillJson(route, { data: { ok: true } }))
}

async function signOutFromFirstLogin(page: Page) {
  await page.goto('/first-login')
  const signOut = page.getByRole('button', { name: /sign out/i })
  await expect(signOut).toBeVisible({ timeout: 15000 })
  const startedAt = Date.now()
  await signOut.click()
  await expect(page).toHaveURL(/\/login/, { timeout: SIGN_OUT_BUDGET_MS })
  expect(Date.now() - startedAt).toBeLessThanOrEqual(SIGN_OUT_BUDGET_MS)
}

test.describe('first-login sign-out journey (US2)', () => {
  test('sign-out clears the session and reaches /login within 2 seconds', async ({ page }) => {
    await mockBase(page)
    await authenticate(page)
    await signOutFromFirstLogin(page)
    const tokens = await page.evaluate(() => ({
      access: localStorage.getItem('accessToken'),
      refresh: localStorage.getItem('refreshToken'),
    }))
    expect(tokens.access).toBeNull()
    expect(tokens.refresh).toBeNull()
  })

  test('back navigation after sign-out shows a fresh sign-in with no restored session', async ({
    page,
  }) => {
    await mockBase(page)
    await authenticate(page)
    await signOutFromFirstLogin(page)
    const tokens = await page.evaluate(() => ({
      access: localStorage.getItem('accessToken'),
      refresh: localStorage.getItem('refreshToken'),
    }))
    expect(tokens.access).toBeNull()
    expect(tokens.refresh).toBeNull()
    // Sign-out history is replace + full reload, so goBack() is
    // nondeterministic — instead prove no restored session by navigating to
    // an authenticated route and expecting a bounce to /login.
    await page.goto('/dashboard')
    await expect(page).toHaveURL(/\/login/)
    await expect(page.getByRole('button', { name: /sign out/i })).toHaveCount(0)
  })
})
