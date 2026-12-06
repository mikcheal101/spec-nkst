import { expect, test } from '@playwright/test'
import { loginAsSuperAdmin } from '../tests/helpers/auth'
import { expectNoA11yViolations, expectVisibleFocus } from './helpers/axe'

/**
 * Design-system conformance skeleton (T024).
 *
 * Guards the migrated visual language at the token/component level:
 * canonical Tailwind tokens, navy navigation, cyan primary action, a visible
 * focus ring, and zero critical/serious axe findings on `/login` and
 * `/dashboard`. Critical-journey screenshot baselines are added by T084.
 */

async function token(page: import('@playwright/test').Page, name: string) {
  const value = await page.evaluate(
    (property) => getComputedStyle(document.documentElement).getPropertyValue(property).trim(),
    name,
  )
  return value.toLowerCase()
}

async function layerZIndex(locator: import('@playwright/test').Locator) {
  return locator.evaluate((element) => {
    const value = getComputedStyle(element).zIndex
    return value === 'auto' ? 0 : Number(value)
  })
}

/** True when the element at the locator's visual centre belongs to the given selector. */
async function isTopMostAtCentre(
  locator: import('@playwright/test').Locator,
  page: import('@playwright/test').Page,
  selector: string,
) {
  const box = await locator.boundingBox()
  if (!box) return false
  return page.evaluate(
    ({ x, y, rootSelector }) => {
      const element = document.elementFromPoint(x, y)
      const root = document.querySelector(rootSelector)
      return Boolean(element && root && (root === element || root.contains(element)))
    },
    { x: box.x + box.width / 2, y: box.y + box.height / 2, rootSelector: selector },
  )
}

test.describe('design system tokens and auth surface', () => {
  test('canonical tokens, cyan primary action, and focus ring render on /login', async ({ page }) => {
    await page.goto('/login')
    await expect(page.getByRole('button', { name: /sign in/i })).toBeVisible()

    await expect.poll(() => token(page, '--color-nav')).toBe('#0b2545')
    await expect.poll(() => token(page, '--color-accent')).toBe('#0ea5e9')
    await expect.poll(() => token(page, '--color-page')).toBe('#f8fafc')

    const primary = page.getByRole('button', { name: /sign in/i })
    await expect(primary).toHaveCSS('background-color', 'rgb(14, 165, 233)')

    await expectVisibleFocus(page.getByLabel(/username/i))
    await expectNoA11yViolations(page)

    // T084: approved critical-journey baseline (sign-in).
    await expect(page).toHaveScreenshot('design-system-sign-in.png', {
      fullPage: true,
      animations: 'disabled',
      caret: 'hide',
    })
  })
})

test.describe('authenticated shell', () => {
  test('navy sidebar and accessible dashboard render after sign-in', async ({ page }) => {
    // The dashboard's verse of the day is chosen by `new Date().getDate() % 5`
    // (pages/Dashboard.tsx), so an unfrozen clock rotates text inside the
    // approved baseline once per day. Freeze Date only (`setFixedTime` keeps
    // timers running, so React Query and sign-in behave normally) on a calendar
    // day whose index is the one the approved baseline captured: 5 % 5 = 0 is
    // John 3:16. This makes the screenshot deterministic without masking the
    // verse and without regenerating the baseline.
    await page.clock.setFixedTime(new Date('2026-01-05T12:00:00Z'))
    await loginAsSuperAdmin(page)

    const sidebar = page.locator('aside').first()
    await expect(sidebar).toBeVisible()
    await expect(sidebar).toHaveCSS('background-color', 'rgb(11, 37, 69)')

    const activeItem = sidebar.locator('a[aria-current="page"]').first()
    await expect(activeItem).toBeVisible()
    await expect(activeItem).toHaveCSS('background-color', 'rgb(14, 165, 233)')

    await expect(page.getByRole('heading', { name: /welcome,/i })).toBeVisible()
    await expectNoA11yViolations(page)

    // T084: approved critical-journey baselines (shell and dashboard). Counter values are
    // data-dependent, so they are masked; everything else is deterministic.
    await expect(sidebar).toHaveScreenshot('design-system-shell-sidebar.png', {
      animations: 'disabled',
    })
    await expect(page).toHaveScreenshot('design-system-dashboard.png', {
      fullPage: true,
      animations: 'disabled',
      caret: 'hide',
      mask: [page.locator('.stat-card-value')],
    })
  })
})

test.describe('governance surface baseline (T084)', () => {
  test('settings governance tabs render for the signed-in administrator', async ({ page }) => {
    await loginAsSuperAdmin(page)
    await page.goto('/settings')
    await expect(page.getByRole('button', { name: /roles/i }).first()).toBeVisible()
    await expectNoA11yViolations(page)

    await expect(page).toHaveScreenshot('design-system-settings-governance.png', {
      fullPage: true,
      animations: 'disabled',
      caret: 'hide',
    })
  })
})

test.describe('overlay stacking (T067)', () => {
  test.use({ viewport: { width: 375, height: 812 } })

  test('mobile navigation overlay sits below the drawer and the toast layer', async ({ page }) => {
    await loginAsSuperAdmin(page)

    await page.getByRole('button', { name: 'Menu' }).click()
    const backdrop = page.locator('.sidebar-overlay')
    const drawer = page.locator('aside').first()
    const toaster = page.locator('[data-rht-toaster]')

    await expect(backdrop).toBeVisible()
    await expect(drawer).toBeVisible()
    await expect(toaster).toBeAttached()

    const backdropZ = await layerZIndex(backdrop)
    const drawerZ = await layerZIndex(drawer)
    const toasterZ = await layerZIndex(toaster)

    expect(backdropZ).toBeLessThan(drawerZ)
    expect(drawerZ).toBeLessThan(toasterZ)
    await expect.poll(() => isTopMostAtCentre(drawer, page, 'aside')).toBe(true)
  })
})

test.describe('overlay stacking at desktop width (T067)', () => {
  test('confirm dialog sits above the navigation layer and below the toast layer', async ({ page }) => {
    await loginAsSuperAdmin(page)
    await page.goto('/members')
    await expect(page.getByRole('button', { name: /add member/i })).toBeVisible()

    await page.getByRole('button', { name: /add member/i }).click()
    await page.locator('#member-first-name').fill('Overlay probe')
    await page.getByRole('dialog').first().getByRole('button', { name: /^cancel$/i }).click()

    const confirmOverlay = page.locator('.dialog-overlay')
    const dialog = page.getByRole('dialog').filter({ hasText: /discard unsaved changes/i })
    const toaster = page.locator('[data-rht-toaster]')

    await expect(confirmOverlay).toBeVisible()
    await expect(dialog).toBeVisible()
    await expect(toaster).toBeAttached()

    const dialogZ = await layerZIndex(confirmOverlay)
    const toasterZ = await layerZIndex(toaster)

    // The confirm is the topmost interactive layer, but the toast layer still wins.
    expect(dialogZ).toBeGreaterThan(40)
    expect(toasterZ).toBeGreaterThan(dialogZ)
    await expect.poll(() => isTopMostAtCentre(dialog, page, '.dialog-overlay')).toBe(true)
  })

  test('an error toast renders above an open dialog', async ({ page }) => {
    await loginAsSuperAdmin(page)
    await page.goto('/members')

    await page.route('**/api/v1/members/*', async (route) => {
      if (route.request().method() === 'PUT') {
        await route.fulfill({
          status: 500,
          contentType: 'application/json',
          body: JSON.stringify({ message: 'Overlay probe failure' }),
        })
        return
      }
      await route.continue()
    })

    const firstEditableRow = page
      .getByRole('row')
      .filter({ has: page.getByRole('button', { name: /^edit$/i }) })
      .first()
    await firstEditableRow.getByRole('button', { name: /^edit$/i }).click()

    const editDialog = page.getByRole('dialog')
    await expect(editDialog).toBeVisible()
    await page.locator('#member-first-name').fill('Overlay probe edited')
    await page.getByRole('dialog').getByRole('button', { name: /^save$/i }).click()

    const toast = page.locator('[data-rht-toaster]').getByRole('status')
    await expect(toast).toBeVisible()

    const dialogZ = await layerZIndex(page.locator('.mf-overlay').last())
    const toasterZ = await layerZIndex(page.locator('[data-rht-toaster]'))
    expect(toasterZ).toBeGreaterThan(dialogZ)
    await expect.poll(() => isTopMostAtCentre(toast, page, '[data-rht-toaster]')).toBe(true)
  })
})
