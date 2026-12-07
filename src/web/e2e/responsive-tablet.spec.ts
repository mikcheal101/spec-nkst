import { expect, test, type Page } from '@playwright/test'
import { loginAsSuperAdmin } from '../tests/helpers/auth'
import { expectNoA11yViolations } from './helpers/axe'
import {
  expectNoClippedControls,
  expectNoHorizontalPageOverflow,
} from './helpers/viewport-matrix'

/**
 * T022 — US2 tablet rotation + split-screen suite (specs/018-multi-viewport-responsiveness).
 *
 * - Rotation: portrait (768x1024) to landscape (1024x768) with the add-member
 *   form open on /members. All entered values survive without a reload.
 * - Split-screen: 512x768 (≈50% of a 1024 px landscape tablet). Navigation
 *   stays reachable, the members table (or its stacked-card fallback) stays
 *   readable, and the page has zero horizontal overflow.
 *
 * Real-stack suite: needs PROFILE_E2E_USERNAME/PROFILE_E2E_PASSWORD
 * (`npm run prepare:e2e` from src/web). Skips with a clear message otherwise,
 * following the ui-polish-contrast-responsive-audit.spec.ts pattern.
 *
 * Run:
 *   npx playwright test e2e/responsive-tablet.spec.ts --project=chromium
 */

const CREDENTIALS_MISSING =
  !process.env.PROFILE_E2E_USERNAME || !process.env.PROFILE_E2E_PASSWORD

const TABLET_PORTRAIT = { width: 768, height: 1024 }
const TABLET_LANDSCAPE = { width: 1024, height: 768 }
/** 50% split of a 1024 px landscape tablet (spec US2 independent test). */
const SPLIT_HALF_WIDTH = { width: 512, height: 768 }

const FIRST_NAME = 'Ada'
const LAST_NAME = 'Lovelace'
const PHONE = '0240000011'

async function openAddMemberDialog(page: Page) {
  await page.goto('/members', { waitUntil: 'domcontentloaded' })
  const addMember = page.getByRole('button', { name: /add member/i })
  await expect(addMember, 'add-member CTA is visible').toBeVisible({ timeout: 20000 })
  await addMember.click()
  const dialog = page.getByRole('dialog', { name: /add member/i })
  await expect(dialog, 'add-member dialog opens').toBeVisible({ timeout: 10000 })
  return dialog
}

test.describe('US2 tablet rotation and split-screen (real stack)', () => {
  test.skip(
    CREDENTIALS_MISSING,
    'Set PROFILE_E2E_USERNAME and PROFILE_E2E_PASSWORD (npm run prepare:e2e) for cross-stack run',
  )

  test.beforeEach(async ({ page }) => {
    await loginAsSuperAdmin(page)
  })

  test('rotation keeps open-form values from portrait to landscape', async ({ page }) => {
    await page.setViewportSize(TABLET_PORTRAIT)
    const dialog = await openAddMemberDialog(page)

    await page.locator('#member-first-name').fill(FIRST_NAME)
    await page.locator('#member-last-name').fill(LAST_NAME)
    await page.locator('#member-phone').fill(PHONE)
    const urlBefore = new URL(page.url()).pathname

    // Rotate without navigation: resize only, never reload.
    await page.setViewportSize(TABLET_LANDSCAPE)

    expect(new URL(page.url()).pathname, 'rotation must not navigate away').toBe(urlBefore)
    await expect(dialog, 'dialog stays open across rotation').toBeVisible()
    await expect(page.locator('#member-first-name')).toHaveValue(FIRST_NAME)
    await expect(page.locator('#member-last-name')).toHaveValue(LAST_NAME)
    await expect(page.locator('#member-phone')).toHaveValue(PHONE)

    await expectNoHorizontalPageOverflow(page)
    await expectNoClippedControls(page, '.mf-dialog')
    await expectNoA11yViolations(page, { include: ['.mf-dialog'] })
  })

  test('50% split-screen width keeps navigation and tables usable', async ({ page }) => {
    await page.setViewportSize(SPLIT_HALF_WIDTH)
    await page.goto('/members', { waitUntil: 'domcontentloaded' })
    await expect(page.locator('h1, h2').first(), 'members heading renders').toBeVisible({
      timeout: 20000,
    })

    // Navigation stays reachable: either the inline sidebar link or the
    // off-canvas sidebar behind the hamburger menu at narrow widths.
    const menuButton = page.getByRole('button', { name: /menu/i })
    if (await menuButton.isVisible()) {
      await menuButton.click()
    }
    const membersNav = page
      .locator('nav[aria-label="Primary"] a[href="/members"]')
      .first()
    await expect(membersNav, 'members navigation stays reachable').toBeVisible({
      timeout: 10000,
    })

    // Tables stay readable: the desktop table or the stacked-card fallback
    // below 600 px shows at least one data row without its own horizontal scroll.
    const table = page.locator('.members-table').first()
    const card = page.locator('[data-testid="member-card"], .member-card').first()
    if ((await table.count()) > 0 && (await table.isVisible())) {
      await expect(table.locator('tbody tr').first(), 'table has a readable row').toBeVisible()
      const tableOverflow = await table.evaluate((element) => ({
        scrollWidth: element.scrollWidth,
        clientWidth: element.clientWidth,
      }))
      expect(
        tableOverflow.scrollWidth,
        'members table must not scroll horizontally at split width',
      ).toBeLessThanOrEqual(tableOverflow.clientWidth + 1)
    } else if ((await card.count()) > 0 && (await card.isVisible())) {
      await expect(card, 'stacked member card stays readable').toBeVisible()
    } else {
      // Empty directory is valid: the heading plus the add CTA prove the
      // surface rendered instead of clipping away.
      await expect(
        page.getByRole('button', { name: /add member/i }),
        'add-member CTA stays reachable on empty directory',
      ).toBeVisible()
    }

    await expectNoHorizontalPageOverflow(page)
    await expectNoClippedControls(page, 'main')
    await expectNoA11yViolations(page, { include: ['main'] })
  })
})
