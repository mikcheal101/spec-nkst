import { expect, test, type Page } from '@playwright/test'
import { SUPER_ADMIN, loginAsSuperAdmin } from '../tests/helpers/auth'
import { expectNoHorizontalOverflow, expectVisibleFocus } from './helpers/axe'
import {
  expectNoClippedControls,
  expectNoHorizontalPageOverflow,
  SPOT_CHECK_VIEWPORTS,
  VIEWPORT_MATRIX,
} from './helpers/viewport-matrix'

/**
 * T016 — US1 phone regression suite (specs/018-multi-viewport-responsiveness).
 *
 * Phone tier is 320–599 px: every routed screen must show zero page-level
 * horizontal overflow at the 320 px lower edge and the 375 px representative
 * width, wide tables must collapse to stacked cards, and primary navigation
 * must surface as a bottom bar (`data-testid="bottom-bar"`).
 *
 * Run (fixtures from `npm run prepare:e2e`, loaded by playwright.config.ts):
 *   npx playwright test e2e/responsive-phone.spec.ts --project=chromium
 */

const CREDENTIALS_MISSING =
  !process.env.PROFILE_E2E_USERNAME || !process.env.PROFILE_E2E_PASSWORD

/** 320 px lower edge (spot-check) + 375 px phone representative (matrix). */
const PHONE_VIEWPORTS = [
  SPOT_CHECK_VIEWPORTS.find((viewport) => viewport.width === 320)!,
  VIEWPORT_MATRIX.find((viewport) => viewport.width === 375)!,
]

/** Authenticated routed screens covered by the US1 phone story. */
const AUTHENTICATED_ROUTES = [
  '/dashboard',
  '/churches',
  '/members',
  '/admins',
  '/announcements',
  '/search',
  '/settings',
  '/profile',
  '/onboarding',
]

/** Public auth screens render without a session. */
const PUBLIC_ROUTES = ['/login', '/forgot-password', '/reset-password']

/** Clipping scope: the app shell when present, the document otherwise. */
async function clippingScope(page: Page): Promise<string> {
  return (await page.locator('main').count()) > 0 ? 'main' : 'body'
}

async function expectPhoneReady(page: Page, path: string, width: number) {
  await page.goto(path, { waitUntil: 'domcontentloaded' })
  await expect(page.locator('h1, h2').first(), `ready heading for ${path} at ${width}px`).toBeVisible({
    timeout: 20000,
  })
  // The walk must audit the requested route, never a redirect target.
  expect(
    new URL(page.url()).pathname,
    `expected to stay on ${path} at ${width}px (guard redirect would audit the wrong page)`,
  ).toBe(path)
  // Both overflow helpers agree: viewport-matrix.js is the contract gate and
  // axe.ts is the accessibility gate; either failing is a phone regression.
  await expectNoHorizontalPageOverflow(page)
  await expectNoHorizontalOverflow(page)
  await expectNoClippedControls(page, await clippingScope(page))
}

test.describe('phone regression at 320 and 375 px (US1)', () => {
  test.skip(
    CREDENTIALS_MISSING,
    'Set PROFILE_E2E_USERNAME and PROFILE_E2E_PASSWORD (npm run prepare:e2e) for cross-stack run',
  )

  test.describe('authenticated routes', () => {
    test.beforeEach(async ({ page }) => {
      await loginAsSuperAdmin(page)
    })

    for (const path of AUTHENTICATED_ROUTES) {
      test(`${path} has zero page-level horizontal overflow at 320/375 px`, async ({
        page,
      }) => {
        for (const viewport of PHONE_VIEWPORTS) {
          await page.setViewportSize({ width: viewport.width, height: viewport.height })
          await expectPhoneReady(page, path, viewport.width)
        }
      })
    }

    test('stacked cards replace wide tables at phone widths', async ({ page }) => {
      for (const viewport of PHONE_VIEWPORTS) {
        await page.setViewportSize({ width: viewport.width, height: viewport.height })

        await page.goto('/members', { waitUntil: 'domcontentloaded' })
        await expect(page.locator('h1, h2').first()).toBeVisible({ timeout: 20000 })
        await page.waitForLoadState('networkidle')
        if ((await page.locator('.members-name').count()) > 0) {
          await expect(
            page.locator('.members-table-wrap'),
            `table absent on /members at ${viewport.width}px`,
          ).toBeHidden()
          await expect(
            page.locator('.members-cards .members-card').first(),
            `stacked member card visible at ${viewport.width}px`,
          ).toBeVisible()
        }
        await expectNoHorizontalPageOverflow(page)
        await expectNoHorizontalOverflow(page)

        await page.goto('/admins', { waitUntil: 'domcontentloaded' })
        await expect(page.locator('h1, h2').first()).toBeVisible({ timeout: 20000 })
        await page.waitForLoadState('networkidle')
        if ((await page.locator('.admins-cards .admin-card').count()) > 0) {
          await expect(
            page.locator('.settings-table-wrap'),
            `table absent on /admins at ${viewport.width}px`,
          ).toBeHidden()
          await expect(
            page.locator('.admins-cards .admin-card').first(),
            `stacked admin card visible at ${viewport.width}px`,
          ).toBeVisible()
        }
        await expectNoHorizontalPageOverflow(page)
        await expectNoHorizontalOverflow(page)
      }
    })

    test('bottom bar navigation is present at phone widths', async ({ page }) => {
      for (const viewport of PHONE_VIEWPORTS) {
        await page.setViewportSize({ width: viewport.width, height: viewport.height })
        await page.goto('/dashboard', { waitUntil: 'domcontentloaded' })
        await expect(page.locator('h1, h2').first()).toBeVisible({ timeout: 20000 })
        const bottomBar = page.getByTestId('bottom-bar')
        await expect(bottomBar, `bottom bar visible at ${viewport.width}px`).toBeVisible()
        await expectNoHorizontalPageOverflow(page)
        await expectNoHorizontalOverflow(page)
      }
    })
  })

  test.describe('public auth pages (logged out)', () => {
    for (const path of PUBLIC_ROUTES) {
      test(`${path} has zero page-level horizontal overflow at 320/375 px`, async ({
        page,
      }) => {
        for (const viewport of PHONE_VIEWPORTS) {
          await page.setViewportSize({ width: viewport.width, height: viewport.height })
          await expectPhoneReady(page, path, viewport.width)
        }
      })
    }
  })

  test('full sign-in form workflow completes at 375 px with zero overflow', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 375, height: 667 })
    await page.goto('/login', { waitUntil: 'domcontentloaded' })

    const username = page.getByLabel('Username')
    const password = page.getByLabel('Password')
    const submit = page.getByRole('button', { name: 'Sign In' })
    await expect(username).toBeVisible()
    await expect(password).toBeVisible()
    await expect(submit).toBeVisible()

    // The submit control keeps a rendered focus indicator at phone width.
    await expectVisibleFocus(submit)

    await username.fill(SUPER_ADMIN.username)
    await password.fill(SUPER_ADMIN.password)
    await expectNoHorizontalPageOverflow(page)
    await expectNoHorizontalOverflow(page)

    await submit.click()
    await expect(page).toHaveURL(/\/dashboard/, { timeout: 30000 })
    await expect(page.getByRole('heading', { name: /welcome,/i })).toBeVisible()
    await expectNoHorizontalPageOverflow(page)
    await expectNoHorizontalOverflow(page)
    await expectNoClippedControls(page, await clippingScope(page))
  })
})
