import { expect, test, type Page } from '@playwright/test'
import { loginAsSuperAdmin } from '../tests/helpers/auth'
import {
  BUNDLED_LOCALES,
  expectNoRawI18nKeys,
  forEachBundledLocale,
  setLocale,
} from './helpers/locale-scan'
import {
  VIEWPORT_MATRIX,
  expectNoClippedControls,
  expectNoHorizontalPageOverflow,
} from './helpers/viewport-matrix'

/**
 * T022 — /profile locale + password-grid spec (contracts/screen-layout.md §1).
 *
 * Real cross-stack run (no mocking): every bundled locale shows zero raw
 * keys on both profile tabs, and the password group measures 2-per-row at
 * ≥768px / 1-per-row below 768px with zero overflow and zero clipped
 * controls.
 *
 * Run against an integrated stack:
 *   npm run prepare:e2e && npx playwright test e2e/ui-polish-profile.spec.ts --project=chromium
 */

const CREDENTIALS_MISSING =
  !process.env.PROFILE_E2E_USERNAME || !process.env.PROFILE_E2E_PASSWORD

const PASSWORD_FIELDS = [
  'currentPassword',
  'newPassword',
  'confirmPassword',
  'stepUpPassword',
] as const

async function openProfile(page: Page) {
  await page.goto('/profile', { waitUntil: 'domcontentloaded' })
  await expect(page.locator('input[name="firstName"]')).toBeVisible({ timeout: 20000 })
}

async function openSecurityTab(page: Page) {
  const tabs = page.locator('.rounded-card div.border-b > button')
  await expect(tabs).toHaveCount(2, { timeout: 10000 })
  await tabs.nth(1).click()
  for (const name of PASSWORD_FIELDS) {
    await expect(page.locator(`input[name="${name}"]`)).toBeVisible({ timeout: 10000 })
  }
}

test.describe('Profile polish: locale + password grid (real stack)', () => {
  test.skip(
    CREDENTIALS_MISSING,
    'Set PROFILE_E2E_USERNAME and PROFILE_E2E_PASSWORD (npm run prepare:e2e) for cross-stack run',
  )

  test.beforeEach(async ({ page }) => {
    await loginAsSuperAdmin(page)
    await openProfile(page)
  })

  test(`zero raw keys on both tabs in every bundled locale (${BUNDLED_LOCALES.join('/')})`, async ({
    page,
  }) => {
    test.setTimeout(240000)
    await forEachBundledLocale(page, async () => {
      await openProfile(page)
      await expectNoRawI18nKeys(page)
      await openSecurityTab(page)
      await expectNoRawI18nKeys(page)
    })
  })

  test('password grid is 2-per-row at ≥768px and 1-per-row below, with zero overflow', async ({
    page,
  }) => {
    test.setTimeout(180000)
    await setLocale(page, 'en')
    await openProfile(page)
    await openSecurityTab(page)

    for (const viewport of VIEWPORT_MATRIX) {
      await page.setViewportSize({ width: viewport.width, height: viewport.height })
      const boxes = []
      for (const name of PASSWORD_FIELDS) {
        const box = await page.locator(`input[name="${name}"]`).boundingBox()
        expect(box, `${name} visible at ${viewport.width}px`).not.toBeNull()
        boxes.push(box!)
      }

      if (viewport.width >= 768) {
        // Two balanced rows: (current, new) share row one, (confirm, step-up) row two.
        expect(
          Math.abs(boxes[0].y - boxes[1].y),
          `row 1 shares a baseline at ${viewport.width}px`,
        ).toBeLessThanOrEqual(2)
        expect(boxes[1].x, 'row 1 second field sits right of the first').toBeGreaterThan(boxes[0].x)
        expect(
          Math.abs(boxes[2].y - boxes[3].y),
          `row 2 shares a baseline at ${viewport.width}px`,
        ).toBeLessThanOrEqual(2)
        expect(boxes[3].x, 'row 2 second field sits right of the first').toBeGreaterThan(boxes[2].x)
        expect(boxes[2].y, 'row 2 sits below row 1').toBeGreaterThan(boxes[1].y)
        // Even gutters: both rows start at the same left edge.
        expect(Math.abs(boxes[0].x - boxes[2].x)).toBeLessThanOrEqual(2)
      } else {
        // One stacked column: strictly increasing baselines.
        for (let i = 1; i < boxes.length; i += 1) {
          expect(
            boxes[i].y,
            `field ${PASSWORD_FIELDS[i]} stacks below ${PASSWORD_FIELDS[i - 1]} at ${viewport.width}px`,
          ).toBeGreaterThan(boxes[i - 1].y)
        }
      }

      await expectNoHorizontalPageOverflow(page)
      await expectNoClippedControls(page, '.rounded-card')
    }
  })
})
