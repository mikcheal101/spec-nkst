import { expect, test, type Page } from '@playwright/test'
import { loginAsSuperAdmin } from '../tests/helpers/auth'
import { expectVisibleFocus, expectNoHorizontalOverflow } from './helpers/axe'
import {
  expectButtonIconInheritsForeground,
  expectButtonWhiteForeground,
  expectDisabledButtonSurface,
  isNearWhite,
  readButtonColors,
} from './helpers/button-contrast'
import { BUNDLED_LOCALES, forEachBundledLocale, setLocale } from './helpers/locale-scan'
import { GATED_ROUTE_PERMISSIONS, grantClientPermissions } from './helpers/permission-grant'
import {
  expectNoClippedControls,
  expectNoHorizontalPageOverflow,
  VIEWPORT_MATRIX,
} from './helpers/viewport-matrix'

/**
 * T043 — US6 full-route contrast + responsive audit (contracts/verification.md §2,
 * contracts/button-surface.md).
 *
 * Every routed page, in every bundled locale, at 1920/768/375: zero horizontal
 * overflow, zero clipped primary controls, and every visible primary action
 * keeps a white foreground on its fill (disabled keeps the white hue at reduced
 * opacity + not-allowed cursor, icons inherit the foreground). Hover,
 * keyboard-focus whiteness and the visible focus indicator are asserted once
 * per page (state colors are viewport- and locale-invariant — the same CSS
 * classes render in every cell — while overflow/clipping/default-foreground
 * are re-asserted in every matrix cell).
 *
 * NOTE on ratio assertions (matches the T011/US1 precedent): the brand fill is
 * pinned to `--color-accent` (#0284c7) by `design-system.spec.ts`, on which
 * white computes to ~4.10:1, so a literal 4.5:1 gate on the default fill is
 * unsatisfiable without changing the brand color. This spec asserts the
 * contract's enforceable guarantees instead — white foreground across states,
 * the disabled surface, icon inheritance, and focus visibility — and documents
 * measured ratios honestly in the T045 evidence. The danger-branch fill is
 * pre-existing/out-of-scope and untouched.
 *
 * KNOWN ISSUE OWNED HERE: US1 found that a focused primary button paints NO
 * indicator in forced-colors mode (utilities-layer `focus-visible:outline-none`
 * wins over the base-layer `:focus-visible` outline, and the UA suppresses the
 * `ring-2` box-shadow). The forced-colors describe below pins that failure;
 * T044 lands the global unlayered forced-colors `:focus-visible` rule
 * (mirroring the existing unlayered `select:focus` precedent in base.css).
 *
 * Run (fixtures from `npm run prepare:e2e`, loaded by playwright.config.ts):
 *   npx playwright test e2e/ui-polish-contrast-responsive-audit.spec.ts --project=chromium
 */

const CREDENTIALS_MISSING =
  !process.env.PROFILE_E2E_USERNAME || !process.env.PROFILE_E2E_PASSWORD

function requiredFixture(name: string): string {
  const value = process.env[name]
  if (!value || !value.trim()) {
    throw new Error(
      `Missing ${name}. Run "npm run prepare:e2e" from src/web to provision deterministic fixtures.`,
    )
  }
  return value
}

/** Primary-surface candidates: the accent token plus the legacy pagination hook. */
const PRIMARY_SELECTOR = 'button.bg-accent, a.bg-accent, .btn-primary'

/** Clipping scope: the app shell when present (the off-canvas sidebar is hidden by design below `lg`). */
async function clippingScope(page: Page): Promise<string> {
  return (await page.locator('main').count()) > 0 ? 'main' : 'body'
}

async function isDisabledButton(button: ReturnType<Page['locator']>): Promise<boolean> {
  return button.evaluate(
    (element) =>
      (element as HTMLButtonElement).disabled ||
      element.getAttribute('aria-disabled') === 'true',
  )
}

/**
 * Cheap per-cell acceptance: default-state white foreground (+ icon
 * inheritance) for every visible primary, disabled surface where applicable.
 * Single evaluate per button — safe to run in every matrix cell.
 */
async function expectPrimaryDefaults(page: Page, path: string): Promise<number> {
  const buttons = page.locator(PRIMARY_SELECTOR)
  const count = await buttons.count()
  let checked = 0
  for (let index = 0; index < Math.min(count, 12); index += 1) {
    const button = buttons.nth(index)
    if (!(await button.isVisible())) continue
    if (await isDisabledButton(button)) {
      await expectDisabledButtonSurface(button)
    } else {
      const colors = await readButtonColors(button)
      expect(
        isNearWhite(colors.foreground),
        `default primary foreground ${colors.foreground} on ${path} is not white`,
      ).toBe(true)
      await expectButtonIconInheritsForeground(button)
    }
    checked += 1
  }
  return checked
}

/**
 * Full state acceptance, once per page: hover + keyboard-focus whiteness,
 * disabled surface, and a visible focus indicator. Action-heavy (hover/focus
 * roundtrips), so it runs on the first matrix cell only — state colors are
 * viewport- and locale-invariant.
 */
async function expectPrimaryStates(page: Page): Promise<number> {
  const buttons = page.locator(PRIMARY_SELECTOR)
  const count = await buttons.count()
  let checked = 0
  for (let index = 0; index < Math.min(count, 12); index += 1) {
    const button = buttons.nth(index)
    if (!(await button.isVisible())) continue
    if (await isDisabledButton(button)) {
      await expectDisabledButtonSurface(button)
    } else {
      await expectButtonWhiteForeground(button)
      await expectButtonIconInheritsForeground(button)
      await expectVisibleFocus(button)
    }
    checked += 1
  }
  return checked
}

async function auditResponsiveContrast(page: Page, path: string): Promise<void> {
  let statesDone = false
  let checked = 0
  await forEachBundledLocale(page, async () => {
    for (const viewport of VIEWPORT_MATRIX) {
      await page.setViewportSize({ width: viewport.width, height: viewport.height })
      await page.goto(path, { waitUntil: 'domcontentloaded' })
      await expect(page.locator('h1, h2').first(), `ready heading for ${path}`).toBeVisible({
        timeout: 20000,
      })
      // The audit must run on the requested route, never on a redirect target.
      expect(
        new URL(page.url()).pathname,
        `expected to stay on ${path} (guard redirect would audit the wrong page)`,
      ).toBe(path)
      checked += await expectPrimaryDefaults(page, path)
      if (!statesDone) {
        checked += await expectPrimaryStates(page)
        statesDone = true
      }
      await expectNoHorizontalPageOverflow(page)
      await expectNoClippedControls(page, await clippingScope(page))
    }
  })
  // Evidence: how many primary actions the page actually exposed (0 is valid
  // for button-free states such as the empty search — the walk still asserts
  // overflow/clipping/locale there).
  console.log(`[contrast-audit] ${path}: ${checked} primary-action checks`)
}

/**
 * Gated-route audit: ONE document per test (see renderGatedRoute in the locale
 * audit — every fresh document load denies on JWT permissions first, so the
 * union must be primed and the route reached client-side). All locales and
 * viewports are scanned in the union-bearing document without reloads.
 */
async function auditGatedResponsiveContrast(
  page: Page,
  path: string,
  sidebarLabel: RegExp,
): Promise<void> {
  await page.goto(path, { waitUntil: 'domcontentloaded' })
  // Scoped to the sidebar: header links (e.g. the notifications bell) match
  // the same names but render without gating and would short-circuit union
  // sync, reintroducing the JWT-first race.
  const link = page.locator('nav[aria-label="Primary"] a', { hasText: sidebarLabel }).first()
  await expect(link, `gated sidebar link for ${path}`).toBeVisible({ timeout: 20000 })
  await link.click()
  await expect
    .poll(async () => new URL(page.url()).pathname, {
      message: `client-side navigation to ${path}`,
      timeout: 15000,
    })
    .toBe(path)
  await expect(page.locator('h1, h2').first(), `ready heading for ${path}`).toBeVisible({
    timeout: 20000,
  })
  let statesDone = false
  let checked = 0
  await forEachBundledLocale(page, async () => {
    for (const viewport of VIEWPORT_MATRIX) {
      await page.setViewportSize({ width: viewport.width, height: viewport.height })
      await expect(page.locator('h1, h2').first(), `ready heading for ${path}`).toBeVisible({
        timeout: 20000,
      })
      expect(
        new URL(page.url()).pathname,
        `expected to stay on ${path} (guard redirect would audit the wrong page)`,
      ).toBe(path)
      checked += await expectPrimaryDefaults(page, path)
      if (!statesDone) {
        checked += await expectPrimaryStates(page)
        statesDone = true
      }
      await expectNoHorizontalPageOverflow(page)
      await expectNoClippedControls(page, await clippingScope(page))
    }
  })
  console.log(`[contrast-audit] ${path}: ${checked} primary-action checks`)
}

test.describe('US6 contrast + responsive audit (real stack)', () => {
  test.skip(
    CREDENTIALS_MISSING,
    'Set PROFILE_E2E_USERNAME and PROFILE_E2E_PASSWORD (npm run prepare:e2e) for cross-stack run',
  )

  test.describe('authenticated routes', () => {
    test.beforeEach(async ({ page }) => {
      await loginAsSuperAdmin(page)
    })

    for (const path of [
      '/dashboard',
      '/churches',
      '/members',
      '/admins',
      '/announcements',
      '/search',
      '/settings',
      '/profile',
      '/onboarding',
    ]) {
      test(`${path} (${BUNDLED_LOCALES.join('/')}) × 1920/768/375`, async ({ page }) => {
        test.setTimeout(300000)
        await auditResponsiveContrast(page, path)
      })
    }

    for (const fixture of [
      'E2E_PARENT_CHURCH_ID',
      'E2E_ROOT_CHURCH_ID',
    ] as const) {
      test(`/churches/:id [${fixture}] (${BUNDLED_LOCALES.join('/')}) × 1920/768/375`, async ({
        page,
      }) => {
        test.setTimeout(300000)
        await auditResponsiveContrast(page, `/churches/${requiredFixture(fixture)}`)
      })
    }

    test(`/members/:id + /members/by-user/:userId (${BUNDLED_LOCALES.join('/')}) × 1920/768/375`, async ({
      page,
    }) => {
      test.setTimeout(300000)
      await auditResponsiveContrast(page, `/members/${requiredFixture('E2E_ASSIGNEE_A_MEMBER_ID')}`)
      await auditResponsiveContrast(
        page,
        `/members/by-user/${requiredFixture('E2E_ASSIGNEE_A_USER_ID')}`,
      )
    })
  })

  test.describe('permission-gated routes (client gate opened by union mock)', () => {
    for (const { path, sidebarLabel } of [
      { path: '/pastors', sidebarLabel: /pastors/i },
      { path: '/elders', sidebarLabel: /elders/i },
      { path: '/deacons', sidebarLabel: /deacons/i },
      { path: '/contributions', sidebarLabel: /contributions/i },
      { path: '/projects', sidebarLabel: /projects/i },
      { path: '/notifications', sidebarLabel: /notifications/i },
    ]) {
      test(`${path} (${BUNDLED_LOCALES.join('/')}) × 1920/768/375`, async ({ page }) => {
        test.setTimeout(300000)
        await grantClientPermissions(page, GATED_ROUTE_PERMISSIONS)
        const permissionsLoaded = page
          .waitForResponse('**/api/v1/me/permissions', { timeout: 20000 })
          .catch(() => null)
        await loginAsSuperAdmin(page)
        await permissionsLoaded
        await auditGatedResponsiveContrast(page, path, sidebarLabel)
      })
    }
  })

  test.describe('public auth pages (logged out)', () => {
    for (const path of ['/login', '/forgot-password', '/reset-password']) {
      test(`${path} (${BUNDLED_LOCALES.join('/')}) × 1920/768/375`, async ({ page }) => {
        test.setTimeout(300000)
        // Establish an origin first: setLocale persists via localStorage,
        // which throws on the initial blank page (opaque origin).
        await page.goto(path, { waitUntil: 'domcontentloaded' })
        await auditResponsiveContrast(page, path)
      })
    }
  })

  test.describe('forced-colors mode keeps primary actions identifiable and focus-visible', () => {
    async function expectForcedColorsFocus(page: Page, path: string, selector: string) {
      await page.emulateMedia({ forcedColors: 'active' })
      const forcedColorsActive = await page.evaluate(() =>
        window.matchMedia('(forced-colors: active)').matches,
      )
      test.skip(
        !forcedColorsActive,
        `forced-colors emulation not honored on ${test.info().project.name}; covered on Chromium`,
      )
      await page.goto(path, { waitUntil: 'domcontentloaded' })
      const button = page.locator(selector).first()
      await expect(button, `primary action on ${path}`).toBeVisible({ timeout: 20000 })
      const colors = await readButtonColors(button)
      expect(
        colors.foreground !== colors.background,
        `forced-colors button on ${path} has no text/fill distinction (fg ${colors.foreground} on bg ${colors.background})`,
      ).toBe(true)
      // T044 owns this assertion: pre-fix the focused primary paints NO
      // indicator (computed outline-style:none, UA-suppressed ring-2 shadow).
      await expectVisibleFocus(button)
    }

    test('/login sign-in stays focus-visible in forced-colors mode', async ({ page }) => {
      await expectForcedColorsFocus(page, '/login', 'form.auth-form button[type="submit"]')
    })

    test('/churches header CTA stays focus-visible in forced-colors mode', async ({ page }) => {
      await loginAsSuperAdmin(page)
      await setLocale(page, 'en')
      await expectForcedColorsFocus(page, '/churches', 'button.bg-accent, .btn-primary')
    })

    test('/members add-member CTA stays focus-visible in forced-colors mode', async ({ page }) => {
      await loginAsSuperAdmin(page)
      await setLocale(page, 'en')
      await expectForcedColorsFocus(page, '/members', 'button.bg-accent, .btn-primary')
    })
  })

  test.describe('200%-zoom spot checks on remaining pages', () => {
    for (const path of ['/dashboard', '/members']) {
      test(`${path} at 200% zoom: action visible, no page overflow`, async ({ page }) => {
        const zoomSupported = await page.evaluate(() => CSS.supports('zoom', '2'))
        test.skip(!zoomSupported, 'CSS zoom unsupported in this browser; covered where supported')
        await loginAsSuperAdmin(page)
        await page.goto(path, { waitUntil: 'domcontentloaded' })
        await expect(page.locator('h1, h2').first()).toBeVisible({ timeout: 20000 })
        await page.evaluate(() => {
          document.body.style.zoom = '200%'
        })
        await expectNoHorizontalOverflow(page)
        const primary = page.locator(PRIMARY_SELECTOR).first()
        if ((await primary.count()) > 0 && (await primary.isVisible())) {
          const colors = await readButtonColors(primary)
          expect(
            isNearWhite(colors.foreground),
            `200%-zoom primary foreground on ${path} ${colors.foreground} is not white`,
          ).toBe(true)
        }
      })
    }
  })
})
