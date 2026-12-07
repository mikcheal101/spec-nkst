import { expect, test, type Locator, type Page } from '@playwright/test'
import { loginAsSuperAdmin } from '../tests/helpers/auth'
import { expectNoA11yViolations, expectNoHorizontalOverflow } from './helpers/axe'
import {
  BUNDLED_LOCALES,
  LONG_STRING_EXPANSION_RATIO,
  LONG_STRING_LOCALE_MATRIX,
  applyLongStringExpansion,
  expandWithLongString,
  expectNoRawI18nKeys,
  forEachLongStringLocale,
  setLocale,
} from './helpers/locale-scan'
import {
  OVERFLOW_TOLERANCE_PX,
  SPOT_CHECK_VIEWPORTS,
  VIEWPORT_MATRIX,
  expectNoClippedControls,
  expectNoHorizontalPageOverflow,
} from './helpers/viewport-matrix'

/**
 * T027 — US5 long-text + 200% zoom suite (specs/018-multi-viewport-responsiveness).
 *
 * Story goal: long translated strings and 200% browser zoom never break
 * controls (FR-012, FR-015, SC-003, viewport-layout-contract § locale/zoom).
 *
 * - Long-string pass: every bundled locale (`en/es/fr/ha/ig/tiv/yo`) plus the
 *   T026 40% in-page text stress (`applyLongStringExpansion`, driven per
 *   locale by `forEachLongStringLocale`) at the 375 px phone width and the
 *   1280 px laptop width. Critical labels (navigation entries, button
 *   labels, table headers, form labels, error messages) must wrap first
 *   (never `nowrap` + hidden clipping without a disclosure), stay fully
 *   inside the viewport, and never overlap another control.
 * - Zoom pass: 200% browser zoom (CSS `zoom`, mirroring the T043/US6
 *   precedent) on the phone (375 px) and laptop (1280 px) tiers. Pages keep
 *   zero horizontal overflow, controls stay unclipped and non-overlapping,
 *   form labels stay readable, and the add-member dialog stays fully inside
 *   the viewport.
 *
 * Real-stack suite: needs PROFILE_E2E_USERNAME/PROFILE_E2E_PASSWORD
 * (`npm run prepare:e2e` from src/web). Skips with a clear message otherwise,
 * following the responsive-phone/tablet spec pattern.
 *
 * Run (fixtures from `npm run prepare:e2e`, loaded by playwright.config.ts):
 *   npx playwright test e2e/responsive-locale-zoom.spec.ts --project=chromium
 */

const CREDENTIALS_MISSING =
  !process.env.PROFILE_E2E_USERNAME || !process.env.PROFILE_E2E_PASSWORD

/** Phone representative (matrix) + laptop representative (spot-check). */
const PHONE_VIEWPORT = VIEWPORT_MATRIX.find((viewport) => viewport.width === 375)!
const LAPTOP_VIEWPORT = SPOT_CHECK_VIEWPORTS.find((viewport) => viewport.width === 1280)!
const LOCALE_ZOOM_VIEWPORTS = [PHONE_VIEWPORT, LAPTOP_VIEWPORT]

/** Surfaces covering navigation, tables, forms, and dialogs (US5 independent test). */
const LOCALE_ZOOM_ROUTES = ['/dashboard', '/members', '/admins', '/profile']

/** Critical labels per FR-012: nav entries, buttons, headers, form labels, errors. */
const CRITICAL_LABEL_SELECTOR =
  'nav a, button, th, label, [role="alert"], h1, h2'

/**
 * Seed-data dotted strings that are NOT i18n keys (same documented
 * exception-with-justification as the T042 locale audit): RFC 2606
 * `example.test` seed emails and the `sabo.admin` operator local-part
 * rendered in directory cells. Any other dotted string still fails.
 */
const SEED_DATA_LOOKALIKES = [/^example\.test$/, /^sabo\.admin$/]

/** Clipping scope: the app shell when present, the document otherwise. */
async function clippingScope(page: Page): Promise<string> {
  return (await page.locator('main').count()) > 0 ? 'main' : 'body'
}

async function expectRouteReady(page: Page, path: string, width: number): Promise<void> {
  await page.goto(path, { waitUntil: 'domcontentloaded' })
  await expect(page.locator('h1, h2').first(), `ready heading for ${path} at ${width}px`).toBeVisible({
    timeout: 20000,
  })
  // The audit must run on the requested route, never on a redirect target.
  expect(
    new URL(page.url()).pathname,
    `expected to stay on ${path} at ${width}px (guard redirect would audit the wrong page)`,
  ).toBe(path)
}

interface WrapOffender {
  identity: string
  reason: string
}

/**
 * Wrap-first gate (contract: "Long text MUST wrap first. Ellipsis with
 * disclosure applies only on failure"). Fails when a visible critical label
 * either (a) pins `white-space: nowrap` together with hidden/clip overflow
 * and offers no disclosure (`title`/`aria-label`), or (b) overflows its own
 * box (`scrollWidth > clientWidth`) without the sanctioned
 * ellipsis-with-disclosure fallback.
 */
async function expectWrapFirstBehavior(
  page: Page,
  scope: string,
  context: string,
): Promise<WrapOffender[]> {
  const offenders: WrapOffender[] = await page.evaluate(
    (options: { scope: string; selector: string; tolerance: number }) => {
      const root = document.querySelector(options.scope) ?? document.body
      const bad: WrapOffender[] = []
      const identityOf = (element: Element): string => {
        const target = element as HTMLElement
        return `${target.tagName.toLowerCase()}#${target.id || '-'}`
      }
      for (const element of Array.from(root.querySelectorAll(options.selector))) {
        const target = element as HTMLElement
        const rect = target.getBoundingClientRect()
        if (rect.width === 0 && rect.height === 0) continue
        const style = window.getComputedStyle(target)
        if (style.visibility === 'hidden' || style.display === 'none') continue
        const hasDisclosure =
          target.hasAttribute('title') ||
          target.hasAttribute('aria-label') ||
          target.querySelector('[title], [aria-label]') !== null
        const clipsWithoutWrap =
          style.whiteSpace === 'nowrap' &&
          (style.overflowX === 'hidden' || style.overflowX === 'clip')
        if (clipsWithoutWrap && !hasDisclosure) {
          bad.push({ identity: identityOf(target), reason: 'nowrap+hidden without disclosure' })
          continue
        }
        const overflowsOwnBox = target.scrollWidth > target.clientWidth + options.tolerance
        if (overflowsOwnBox) {
          const sanctionedFallback =
            style.textOverflow === 'ellipsis' &&
            (style.overflowX === 'hidden' || style.overflowX === 'clip') &&
            hasDisclosure
          if (!sanctionedFallback) {
            bad.push({ identity: identityOf(target), reason: 'text overflows its own box instead of wrapping' })
          }
        }
      }
      return bad
    },
    { scope, selector: CRITICAL_LABEL_SELECTOR, tolerance: OVERFLOW_TOLERANCE_PX },
  )

  expect(offenders, `wrap-first violations in ${scope} (${context})`).toEqual([])
  return offenders
}

interface OverlapOffender {
  a: string
  b: string
}

/**
 * No-overlap gate (FR-012): no two visible primary controls may paint over
 * each other. Containment (a control inside another, e.g. an icon button in
 * a toolbar) is not overlap and is skipped; only non-containing pairs whose
 * bounding boxes intersect beyond the 1px rounding tolerance fail.
 * Scroll-clip aware: a pair whose intersection lies outside an
 * `overflow-y: auto|scroll` ancestor's visible clip box is skipped —
 * below-fold dialog fields vs in-flow footer are normal scrollable-dialog
 * UX, not overlaps.
 */
async function expectNoControlOverlap(
  page: Page,
  scope: string,
  context: string,
): Promise<void> {
  const overlaps: OverlapOffender[] = await page.evaluate(
    (options: { scope: string; tolerance: number }) => {
      const root = document.querySelector(options.scope) ?? document.body
      const identityOf = (element: Element): string => {
        const target = element as HTMLElement
        return `${target.tagName.toLowerCase()}#${target.id || '-'}`
      }
      const controls = Array.from(
        root.querySelectorAll('button, input, select, textarea, a[href], [role="button"]'),
      ).filter((element) => {
        const target = element as HTMLElement
        const rect = target.getBoundingClientRect()
        if (rect.width === 0 && rect.height === 0) return false
        const style = window.getComputedStyle(target)
        return style.visibility !== 'hidden' && style.display !== 'none'
      })
      const rects = controls.map((element) => (element as HTMLElement).getBoundingClientRect())
      const isIntersectionOutsideScrollableClip = (
        element: Element,
        intersection: { left: number; top: number; right: number; bottom: number },
        tolerance: number,
      ): boolean => {
        let ancestor = (element as HTMLElement).parentElement
        while (ancestor) {
          const ancestorStyle = window.getComputedStyle(ancestor)
          if (ancestorStyle.overflowY === 'auto' || ancestorStyle.overflowY === 'scroll') {
            const clip = ancestor.getBoundingClientRect()
            const clipXOverlap = Math.min(intersection.right, clip.right) - Math.max(intersection.left, clip.left)
            const clipYOverlap = Math.min(intersection.bottom, clip.bottom) - Math.max(intersection.top, clip.top)
            if (clipXOverlap <= tolerance || clipYOverlap <= tolerance) {
              return true
            }
          }
          ancestor = ancestor.parentElement
        }
        return false
      }
      const bad: OverlapOffender[] = []
      for (let index = 0; index < controls.length; index += 1) {
        for (let other = index + 1; other < controls.length; other += 1) {
          const first = controls[index]
          const second = controls[other]
          if (first.contains(second) || second.contains(first)) continue
          const a = rects[index]
          const b = rects[other]
          const xOverlap = Math.min(a.right, b.right) - Math.max(a.left, b.left)
          const yOverlap = Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top)
          if (xOverlap > options.tolerance && yOverlap > options.tolerance) {
            const intersection = {
              left: Math.max(a.left, b.left),
              top: Math.max(a.top, b.top),
              right: Math.min(a.right, b.right),
              bottom: Math.min(a.bottom, b.bottom),
            }
            if (
              isIntersectionOutsideScrollableClip(first, intersection, options.tolerance) ||
              isIntersectionOutsideScrollableClip(second, intersection, options.tolerance)
            ) {
              continue
            }
            bad.push({ a: identityOf(first), b: identityOf(second) })
          }
        }
      }
      return bad.slice(0, 20)
    },
    { scope, tolerance: OVERFLOW_TOLERANCE_PX },
  )
  expect(overlaps, `overlapping controls in ${scope} (${context})`).toEqual([])
}

/** Critical labels must sit fully inside the viewport (zero clipped labels).
 * Scroll-container aware (same sanctioned-horizontal-scroll skip as the
 * clipped-controls gate): labels inside an `overflow-x: auto|scroll`
 * ancestor that actually scrolls (`scrollWidth > clientWidth + tolerance`)
 * and whose own box sits within the viewport are reachable via sanctioned
 * horizontal scroll (e.g. members-table `overflow-x-auto` wrapper), not
 * viewport clipping, and are skipped. */
async function expectNoClippedCriticalLabels(
  page: Page,
  scope: string,
  context: string,
): Promise<void> {
  const clipped = await page.evaluate(
    (options: { scope: string; selector: string; tolerance: number }) => {
      const root = document.querySelector(options.scope) ?? document.body
      const offenders: { identity: string; x: number; width: number }[] = []
      const isInsideSanctionedHorizontalScroll = (element: HTMLElement): boolean => {
        let ancestor = element.parentElement
        while (ancestor) {
          const ancestorStyle = window.getComputedStyle(ancestor)
          if (ancestorStyle.overflowX === 'auto' || ancestorStyle.overflowX === 'scroll') {
            if (ancestor.scrollWidth > ancestor.clientWidth + options.tolerance) {
              const clip = ancestor.getBoundingClientRect()
              if (
                clip.x >= -options.tolerance &&
                clip.x + clip.width <= window.innerWidth + options.tolerance
              ) {
                return true
              }
            }
          }
          ancestor = ancestor.parentElement
        }
        return false
      }
      for (const element of Array.from(root.querySelectorAll(options.selector))) {
        const target = element as HTMLElement
        const rect = target.getBoundingClientRect()
        if (rect.width === 0 && rect.height === 0) continue
        const style = window.getComputedStyle(target)
        if (style.visibility === 'hidden' || style.display === 'none') continue
        if (isInsideSanctionedHorizontalScroll(target)) continue
        if (rect.x < -options.tolerance || rect.x + rect.width > window.innerWidth + options.tolerance) {
          offenders.push({ identity: `${target.tagName.toLowerCase()}#${target.id || '-'}`, x: rect.x, width: rect.width })
        }
      }
      return offenders
    },
    { scope, selector: CRITICAL_LABEL_SELECTOR, tolerance: OVERFLOW_TOLERANCE_PX },
  )
  expect(clipped, `clipped critical labels in ${scope} (${context})`).toEqual([])
}

/** 200% browser zoom via CSS `zoom` (T043/US6 precedent). */
async function applyZoom200Percent(page: Page): Promise<void> {
  const zoomSupported = await page.evaluate(() => CSS.supports('zoom', '2'))
  test.skip(!zoomSupported, 'CSS zoom unsupported in this browser; covered where supported')
  await page.evaluate(() => {
    document.body.style.zoom = '200%'
  })
}

async function openAddMemberDialog(page: Page): Promise<Locator> {
  await page.goto('/members', { waitUntil: 'domcontentloaded' })
  const addMember = page.getByRole('button', { name: /add member/i })
  await expect(addMember, 'add-member CTA is visible').toBeVisible({ timeout: 20000 })
  await addMember.click()
  const dialog = page.getByRole('dialog', { name: /add member/i })
  await expect(dialog, 'add-member dialog opens').toBeVisible({ timeout: 10000 })
  return dialog
}

async function expectDialogContained(page: Page, dialog: Locator, context: string): Promise<void> {
  const box = await dialog.boundingBox()
  expect(box, `dialog has a bounding box (${context})`).not.toBeNull()
  if (!box) return
  const viewport = page.viewportSize()
  expect(viewport, `viewport is set (${context})`).not.toBeNull()
  if (!viewport) return
  expect(box.x, `dialog left edge inside viewport (${context})`).toBeGreaterThanOrEqual(
    -OVERFLOW_TOLERANCE_PX,
  )
  expect(box.y, `dialog top edge inside viewport (${context})`).toBeGreaterThanOrEqual(
    -OVERFLOW_TOLERANCE_PX,
  )
  expect(
    box.x + box.width,
    `dialog right edge inside viewport (${context})`,
  ).toBeLessThanOrEqual(viewport.width + OVERFLOW_TOLERANCE_PX)
  expect(
    box.y + box.height,
    `dialog bottom edge inside viewport (${context})`,
  ).toBeLessThanOrEqual(viewport.height + OVERFLOW_TOLERANCE_PX)
}

test.describe('US5 long text and 200% zoom (real stack)', () => {
  test.skip(
    CREDENTIALS_MISSING,
    'Set PROFILE_E2E_USERNAME and PROFILE_E2E_PASSWORD (npm run prepare:e2e) for cross-stack run',
  )

  test.describe('authenticated routes', () => {
    test.beforeEach(async ({ page }) => {
      await loginAsSuperAdmin(page)
    })

    test('bundled locales with 40% expansion wrap without clipping or overlap (phone + laptop)', async ({
      page,
    }) => {
      test.setTimeout(300000)
      // T026 fixture contract: the long-string matrix covers every bundled
      // locale and the probe string reaches the 40% expansion target.
      expect(
        LONG_STRING_LOCALE_MATRIX.map((entry) => entry.locale),
        'long-string matrix covers every bundled locale',
      ).toEqual([...BUNDLED_LOCALES])
      const probeBase = 'Save changes'
      expect(
        expandWithLongString(probeBase).length,
        'long-string probe reaches the 40% expansion target',
      ).toBeGreaterThanOrEqual(Math.ceil(probeBase.length * (1 + LONG_STRING_EXPANSION_RATIO)))
      // Establish an origin first: setLocale persists via localStorage, which
      // throws on the initial blank page (opaque origin).
      await page.goto('/members', { waitUntil: 'domcontentloaded' })
      await forEachLongStringLocale(page, async (lng) => {
        for (const viewport of LOCALE_ZOOM_VIEWPORTS) {
          const context = `${lng} at ${viewport.width}px`
          await page.setViewportSize({ width: viewport.width, height: viewport.height })
          await expectRouteReady(page, '/members', viewport.width)
          // Navigation wipes in-place DOM expansion, so re-apply the T026
          // 40% stress after the final goto (identical end state).
          await applyLongStringExpansion(page, 'body')
          await expectNoRawI18nKeys(page, { ignore: SEED_DATA_LOOKALIKES })
          await expectWrapFirstBehavior(page, await clippingScope(page), context)
          await expectNoControlOverlap(page, await clippingScope(page), context)
          // Both overflow helpers agree: viewport-matrix.js is the contract
          // gate and axe.ts is the accessibility gate.
          await expectNoHorizontalPageOverflow(page)
          await expectNoHorizontalOverflow(page)
          await expectNoClippedControls(page, await clippingScope(page))
          await expectNoClippedCriticalLabels(page, await clippingScope(page), context)
        }
      })
    })

    test('40% expansion on navigation, tables, and forms at 375 px', async ({ page }) => {
      test.setTimeout(300000)
      await setLocale(page, 'en')
      await page.setViewportSize({ width: PHONE_VIEWPORT.width, height: PHONE_VIEWPORT.height })
      for (const path of LOCALE_ZOOM_ROUTES) {
        const context = `${path} expanded at 375px`
        await expectRouteReady(page, path, PHONE_VIEWPORT.width)
        await applyLongStringExpansion(page, 'body')

        // Navigation stays reachable and wraps: either the inline sidebar
        // link or the off-canvas sidebar behind the hamburger menu.
        const menuButton = page.getByRole('button', { name: /menu/i })
        if (await menuButton.isVisible()) {
          await menuButton.click()
        }
        const primaryNav = page.locator('nav[aria-label="Primary"]')
        if ((await primaryNav.count()) > 0 && (await primaryNav.first().isVisible())) {
          await expectWrapFirstBehavior(page, 'nav[aria-label="Primary"]', context)
        }

        await expectWrapFirstBehavior(page, await clippingScope(page), context)
        await expectNoControlOverlap(page, await clippingScope(page), context)
        await expectNoHorizontalPageOverflow(page)
        await expectNoHorizontalOverflow(page)
        await expectNoClippedControls(page, await clippingScope(page))
        await expectNoClippedCriticalLabels(page, await clippingScope(page), context)
      }
    })

    test('200% zoom keeps labels readable with zero clipping or overlap (phone + laptop)', async ({
      page,
    }) => {
      test.setTimeout(300000)
      await setLocale(page, 'en')
      for (const viewport of LOCALE_ZOOM_VIEWPORTS) {
        await page.setViewportSize({ width: viewport.width, height: viewport.height })
        for (const path of LOCALE_ZOOM_ROUTES) {
          const context = `${path} at 200% zoom on ${viewport.width}px tier`
          await expectRouteReady(page, path, viewport.width)
          await applyZoom200Percent(page)
          await expectWrapFirstBehavior(page, await clippingScope(page), context)
          await expectNoControlOverlap(page, await clippingScope(page), context)
          await expectNoHorizontalPageOverflow(page)
          await expectNoHorizontalOverflow(page)
          await expectNoClippedControls(page, await clippingScope(page))
          await expectNoClippedCriticalLabels(page, await clippingScope(page), context)
          // Form labels stay readable: visible labels expose non-empty text.
          const labels = page.locator(`${await clippingScope(page)} label`)
          if ((await labels.count()) > 0) {
            const firstLabel = labels.first()
            if (await firstLabel.isVisible()) {
              expect(((await firstLabel.textContent()) ?? '').trim(), `form label readable (${context})`).not.toBe('')
            }
          }
          // Reset zoom so the next route starts from a clean document state.
          await page.evaluate(() => {
            document.body.style.zoom = ''
          })
        }
      }
    })

    test('add-member dialog stays contained at 200% zoom with expanded text (phone + laptop)', async ({
      page,
    }) => {
      test.setTimeout(300000)
      await setLocale(page, 'en')
      for (const viewport of LOCALE_ZOOM_VIEWPORTS) {
        const context = `add-member dialog at 200% zoom on ${viewport.width}px tier`
        await page.setViewportSize({ width: viewport.width, height: viewport.height })
        const dialog = await openAddMemberDialog(page)
        await applyLongStringExpansion(page, 'body')
        await applyZoom200Percent(page)
        await expect(dialog, `dialog stays open (${context})`).toBeVisible()
        await expectDialogContained(page, dialog, context)
        await expectNoControlOverlap(page, '.mf-dialog', context)
        await expectNoHorizontalPageOverflow(page)
        await expectNoHorizontalOverflow(page)
        await expectNoClippedControls(page, '.mf-dialog')
        await expectNoClippedCriticalLabels(page, '.mf-dialog', context)
        await expectNoA11yViolations(page, { include: ['.mf-dialog'] })
        // Close the dialog so the next tier starts from the directory.
        await page.keyboard.press('Escape')
        await expect(dialog, `dialog closes (${context})`).toBeHidden({ timeout: 10000 })
        await page.evaluate(() => {
          document.body.style.zoom = ''
        })
      }
    })
  })

  test.describe('public auth surface (logged out)', () => {
    test('login keeps zero overflow with 40% expansion at 200% zoom (phone + laptop)', async ({
      page,
    }) => {
      test.setTimeout(180000)
      await page.goto('/login', { waitUntil: 'domcontentloaded' })
      await setLocale(page, 'en')
      for (const viewport of LOCALE_ZOOM_VIEWPORTS) {
        const context = `/login expanded at 200% zoom on ${viewport.width}px tier`
        await page.setViewportSize({ width: viewport.width, height: viewport.height })
        await expectRouteReady(page, '/login', viewport.width)
        await applyLongStringExpansion(page, 'body')
        await applyZoom200Percent(page)
        await expect(page.getByLabel('Username'), `username readable (${context})`).toBeVisible()
        await expect(page.getByLabel('Password'), `password readable (${context})`).toBeVisible()
        await expect(
          page.getByRole('button', { name: 'Sign In' }),
          `submit reachable (${context})`,
        ).toBeVisible()
        await expectWrapFirstBehavior(page, 'body', context)
        await expectNoControlOverlap(page, 'body', context)
        await expectNoHorizontalPageOverflow(page)
        await expectNoHorizontalOverflow(page)
        await expectNoClippedControls(page, 'body')
        await expectNoClippedCriticalLabels(page, 'body', context)
        await page.evaluate(() => {
          document.body.style.zoom = ''
        })
      }
    })
  })
})
