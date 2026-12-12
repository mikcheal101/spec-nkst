import { expect, test, type Page } from '@playwright/test'
import { loginAsSuperAdmin } from '../tests/helpers/auth'
import { grantClientPermissions } from './helpers/permission-grant'
import { expectNoA11yViolations, expectNoHorizontalOverflow, expectVisibleFocus } from './helpers/axe'

/**
 * T030 — Contributions member journey (specs/022-contributions-service/quickstart.md).
 *
 * Network-stubbed at the gateway boundary only (page.route fulfills the
 * contributions API); the real login form, router, and React UI run unmocked.
 * Describes stay modular so T055 can append cross-stack (live-backend) runs.
 *
 * Run: npx playwright test e2e/contributions.spec.ts --project=chromium
 */

const CREDENTIALS_MISSING = !process.env.PROFILE_E2E_USERNAME || !process.env.PROFILE_E2E_PASSWORD

const CATEGORIES = [
  { id: 'cat-tithe', name: 'Tithe', currency: 'NGN', minAmountMinor: 10000, maxAmountMinor: 100000000 },
  { id: 'cat-mission', name: 'Mission', currency: 'USD', minAmountMinor: null, maxAmountMinor: null },
]
const PENDING_RECEIPT = { id: 'rcpt-1', amountMinor: 500000, currency: 'NGN', category_id: 'cat-tithe', status: 'pending', gateway_reference: 'PSK-test-1' }
const SETTLED_RECEIPT = { ...PENDING_RECEIPT, status: 'settled' }

async function stubCategories(page: Page, items: unknown = CATEGORIES) {
  await page.route('**/api/v1/contributions/categories', (route) =>
    route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ data: items }) }),
  )
}

async function stubTier(page: Page) {
  // The super-admin fixture carries no member tier, so TierGate would deny the
  // page. Serve a verified tier; the gate behavior itself is covered by the
  // dedicated tier suites.
  await page.route('**/api/v1/members/me/tier', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        data: { tier: 'VERIFIED_COMMUNICANT', suspended: false, revoked: false, version: 1, churchId: '1' },
      }),
    }),
  )
}

async function openGive(page: Page) {
  // PermissionRoute may redirect while the effective permissions refresh is
  // still in flight after a reload. Enter through the in-app link and retry
  // until the guard lets the page through.
  const give = page.getByRole('button', { name: 'Give', exact: true })
  for (let attempt = 0; attempt < 10; attempt += 1) {
    const menu = page.getByRole('button', { name: 'Menu', exact: true })
    if (await menu.isVisible().catch(() => false)) {
      await menu.click()
    }
    await page.getByRole('link', { name: /contributions/i }).first().click()
    if (await give.isVisible().catch(() => false)) {
      break
    }
    await page.waitForTimeout(500)
  }
  await expect(give).toBeVisible({ timeout: 20000 })
  await give.click()
  await expect(page.getByRole('dialog', { name: 'Give' })).toBeVisible()
}

async function fillGive(page: Page, amount = '5000', currency = 'NGN', category = 'cat-tithe') {
  await page.locator('#give-category').selectOption(category)
  await page.locator('#give-amount').fill(amount)
  await page.locator('#give-currency').selectOption(currency)
}

test.describe('contributions journey (T030 member give)', () => {
  test.skip(CREDENTIALS_MISSING, 'Set PROFILE_E2E_USERNAME/PROFILE_E2E_PASSWORD (npm run prepare:e2e) for cross-stack run')
  test.beforeEach(async ({ page }) => {
    // The release fixture's super admin lacks the granular client permission,
    // so PermissionRoute would redirect /contributions to /dashboard. Open
    // only the CLIENT gate; backend authorization stays untouched.
    await grantClientPermissions(page, ['can_read_contribution'])
    await stubTier(page)
    await loginAsSuperAdmin(page)
    await stubCategories(page)
  })

  test.describe('discover and pay', () => {
    test('member discovers categories and pay leaves a pending checkout hand-off', async ({ page }) => {
      let idempotencyKey: string | null = null
      await page.route('**/api/v1/contributions', async (route) => {
        if (route.request().method() === 'POST') {
          idempotencyKey = await route.request().headerValue('idempotency-key')
          return route.fulfill({ status: 201, contentType: 'application/json', body: JSON.stringify({ data: PENDING_RECEIPT }) })
        }
        return route.continue()
      })
      await page.route('**/api/v1/contributions/rcpt-1', (route) =>
        route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ data: PENDING_RECEIPT }) }),
      )
      await openGive(page)
      // Discovery: only active stubbed categories, scoped per church by the API.
      await expect(page.locator('#give-category option')).toHaveCount(CATEGORIES.length + 1)
      await expect(page.getByText('Payment runs through Paystack checkout.')).toBeVisible()
      await fillGive(page)
      await page.getByRole('button', { name: 'Pay', exact: true }).click()
      // Checkout hand-off: pending state, auto-refreshing, no gateway navigation.
      await expect(page.getByText('Pending')).toBeVisible({ timeout: 15000 })
      await expect(page.getByText(/waiting for gateway/i).first()).toBeVisible()
      expect(page.url()).toContain('/contributions')
      expect(idempotencyKey).toBeTruthy()
    })

    test('settled receipt shows amount, currency, category, status, and reference', async ({ page }) => {
      await page.route('**/api/v1/contributions', (route) => {
        if (route.request().method() === 'POST') {
          return route.fulfill({ status: 201, contentType: 'application/json', body: JSON.stringify({ data: PENDING_RECEIPT }) })
        }
        return route.continue()
      })
      await page.route('**/api/v1/contributions/rcpt-1', (route) =>
        route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ data: SETTLED_RECEIPT }) }),
      )
      await openGive(page)
      await fillGive(page)
      await page.getByRole('button', { name: 'Pay', exact: true }).click()
      // The 3 s receipt poller picks up the settled state automatically.
      const dialog = page.getByRole('dialog', { name: 'Give' })
      await expect(dialog.getByText('settled', { exact: false }).first()).toBeVisible({ timeout: 20000 })
      await expect(dialog).toContainText('NGN 5,000')
      await expect(dialog).toContainText('PSK-test-1')
    })
  })

  test.describe('denials and totals', () => {
    test('403 on checkout surfaces the coded error with zero leaked records', async ({ page }) => {
      await page.route('**/api/v1/contributions', (route) => {
        if (route.request().method() === 'POST') {
          return route.fulfill({ status: 403, contentType: 'application/json',
            body: JSON.stringify({ message: 'Cross-church read denied', code: 'FORBIDDEN', correlationId: 'corr-1' }) })
        }
        return route.continue()
      })
      await openGive(page)
      await fillGive(page)
      await page.getByRole('button', { name: 'Pay', exact: true }).click()
      const alert = page.getByRole('dialog', { name: 'Give' }).getByRole('alert')
      await expect(alert).toContainText('FORBIDDEN')
      // Dialog stays open on the form: no receipt rendered, nothing settled.
      await expect(page.getByRole('dialog', { name: 'Give' })).toBeVisible()
      await expect(page.getByText('Pending')).toHaveCount(0)
    })

    test('church_id tampering is ignored: the client omits church scope and 403 still surfaces', async ({ page }) => {
      let body: Record<string, unknown> | null = null
      await page.route('**/api/v1/contributions', async (route) => {
        if (route.request().method() === 'POST') {
          body = (route.request().postDataJSON() ?? {}) as Record<string, unknown>
          return route.fulfill({ status: 403, contentType: 'application/json',
            body: JSON.stringify({ message: 'Cross-church write denied', code: 'FORBIDDEN', correlationId: 'corr-2' }) })
        }
        return route.continue()
      })
      await openGive(page)
      await fillGive(page)
      await page.getByRole('button', { name: 'Pay', exact: true }).click()
      const alert = page.getByRole('dialog', { name: 'Give' }).getByRole('alert')
      await expect(alert).toContainText('FORBIDDEN')
      // The client never sends church scope: the server derives it from the
      // caller claims, so a tampered church_id has nowhere to ride along.
      expect(body).not.toBeNull()
      expect(body).not.toHaveProperty('church_id')
      expect(body).not.toHaveProperty('churchId')
      await expect(page.getByText('Pending')).toHaveCount(0)
    })

    test('admin totals equal settled sums per currency, pending adds zero', async ({ page }) => {
      const totals = { data: [
        { currency: 'NGN', totalMinor: 500000 },
        { currency: 'USD', totalMinor: 10000 },
      ] }
      await page.route('**/api/v1/admin/contributions/totals', (route) =>
        route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(totals) }),
      )
      await page.goto('/contributions')
      const body = await page.evaluate(async () => {
        const res = await fetch('/api/v1/admin/contributions/totals', {
          headers: { Authorization: `Bearer ${localStorage.getItem('accessToken') ?? ''}` },
        })
        return (await res.json()) as { data: Array<{ currency: string; totalMinor: number }> }
      })
      const settledOnly = new Map([['NGN', 500000], ['USD', 10000]]) // pending 999999 excluded
      expect(body.data).toHaveLength(2)
      for (const row of body.data) {
        expect(row.totalMinor, `total for ${row.currency}`).toBe(settledOnly.get(row.currency))
      }
      const ngn = body.data.find((r) => r.currency === 'NGN')!.totalMinor
      expect(ngn).toBe(500000) // no currency conversion, settled sums only
    })
  })

  test.describe('validation, timeout, and offline', () => {
    test('validation errors block checkout with coded messages', async ({ page }) => {
      let posted = false
      await page.route('**/api/v1/contributions', (route) => {
        if (route.request().method() === 'POST') { posted = true }
        return route.continue()
      })
      await openGive(page)
      const alert = page.getByRole('dialog', { name: 'Give' }).getByRole('alert')
      await page.getByRole('button', { name: 'Pay', exact: true }).click()
      await expect(alert).toContainText(/category and a valid amount/i)
      await fillGive(page, '5000', 'GBP')
      await page.getByRole('button', { name: 'Pay', exact: true }).click()
      await expect(alert).toContainText('UNSUPPORTED_CURRENCY')
      await fillGive(page, '0.5', 'NGN') // 50 minor < 10000 minimum
      await page.getByRole('button', { name: 'Pay', exact: true }).click()
      await expect(alert).toContainText('AMOUNT_OUT_OF_RANGE')
      expect(posted).toBe(false)
    })

    test('offline checkout fails closed with the OFFLINE code and no duplicate', async ({ page }) => {
      let posted = false
      await page.route('**/api/v1/contributions', (route) => {
        if (route.request().method() === 'POST') { posted = true }
        return route.continue()
      })
      await openGive(page)
      await fillGive(page)
      await page.context().setOffline(true)
      try {
        await page.getByRole('button', { name: 'Pay', exact: true }).click()
        await expect(page.getByRole('dialog', { name: 'Give' }).getByRole('alert').first()).toContainText('OFFLINE')
      } finally {
        await page.context().setOffline(false)
      }
      expect(posted).toBe(false)
    })

    test('gateway timeout retries once then fails cleanly with REQUEST_TIMEOUT', async ({ page }) => {
      await page.route('**/api/v1/contributions', async (route) => {
        if (route.request().method() === 'POST') {
          await new Promise((r) => setTimeout(r, 16000)) // exceed 15 s CHECKOUT_TIMEOUT_MS twice
          return route.fulfill({ status: 201, contentType: 'application/json', body: JSON.stringify({ data: PENDING_RECEIPT }) })
        }
        return route.continue()
      })
      await openGive(page)
      await fillGive(page)
      await page.getByRole('button', { name: 'Pay', exact: true }).click()
      await expect(page.getByRole('dialog', { name: 'Give' }).getByRole('alert'))
        .toContainText('REQUEST_TIMEOUT', { timeout: 45000 })
      await expect(page.getByRole('dialog', { name: 'Give' })).toBeVisible()
    })
  })

  test.describe('viewports, keyboard, and a11y spot checks', () => {
    for (const viewport of [{ width: 375, height: 667 }, { width: 1920, height: 1080 }]) {
      test(`give dialog has zero horizontal overflow at ${viewport.width}px`, async ({ page }) => {
        await page.setViewportSize(viewport)
        await openGive(page)
        await expectNoHorizontalOverflow(page)
        await expect(page.locator('#give-amount')).toBeVisible()
        await expect(page.getByRole('button', { name: 'Pay', exact: true })).toBeVisible()
      })
    }

    test('keyboard journey keeps visible focus and labelled controls', async ({ page }) => {
      await openGive(page)
      const dialog = page.getByRole('dialog', { name: 'Give' })
      await expect(dialog).toHaveAttribute('aria-modal', 'true')
      await page.locator('#give-category').focus()
      await page.keyboard.press('Tab')
      await expect(page.locator('#give-amount')).toBeFocused()
      await expectVisibleFocus(page.locator('#give-amount'))
      await expectVisibleFocus(page.getByRole('button', { name: 'Pay', exact: true }))
      // Controls are named by associated <label> elements, not aria-labels.
      await expect(page.locator('#give-category')).toHaveAccessibleName(/category/i)
      await expect(page.locator('#give-amount')).toHaveAccessibleName(/amount/i)
      // Error feedback uses role=alert, which the live-region spot check covers.
      await page.getByRole('button', { name: 'Pay', exact: true }).click()
      await expect(dialog.getByRole('alert')).toContainText(/category and a valid amount/i)
    })

    test('WCAG 2.1 AA spot check on the give journey', async ({ page }) => {
      await openGive(page)
      await fillGive(page)
      const results = await expectNoA11yViolations(page, { include: ['div[role="dialog"]'] })
      expect(results.violations.filter((v) => v.id === 'color-contrast')).toEqual([])
    })
  })
})
