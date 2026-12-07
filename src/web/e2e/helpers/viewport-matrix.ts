import { expect, type Page } from '@playwright/test'

/**
 * T007 — responsive viewport matrix helper (contracts/screen-layout.md).
 *
 * Runs a spec callback across the 1920/768/375 matrix and asserts, at every
 * width, zero horizontal page overflow
 * (`document.documentElement.scrollWidth <= clientWidth + 1px`, the extra
 * pixel tolerating sub-pixel rounding) and zero clipped primary controls
 * (every visible button/input/select/textarea/link bounding box fits within
 * the viewport width). Takes the Playwright `page` and a scope selector, and
 * never hardcodes app URLs.
 */

export interface MatrixViewport {
  name: string
  width: number
  height: number
}

/** Desktop/tablet/mobile widths from contracts/screen-layout.md. */
export const VIEWPORT_MATRIX: readonly MatrixViewport[] = [
  { name: 'desktop', width: 1920, height: 1080 },
  { name: 'tablet', width: 768, height: 1024 },
  { name: 'mobile', width: 375, height: 667 },
]

/**
 * Spot-check widths from `contracts/viewport-layout-contract.md`: 320 px covers
 * the phone-tier lower edge, 1280 px the laptop tier, 1440 px the desktop tier,
 * and 3840 px the large/TV tier upper edge. Kept separate from
 * {@link VIEWPORT_MATRIX} so existing suites keep their 1920/768/375 coverage.
 */
export const SPOT_CHECK_VIEWPORTS: readonly MatrixViewport[] = [
  { name: 'phone-small', width: 320, height: 568 },
  { name: 'laptop', width: 1280, height: 800 },
  { name: 'desktop-small', width: 1440, height: 900 },
  { name: 'tv-4k', width: 3840, height: 2160 },
]

/**
 * Full contract coverage (320, 375, 768, 1280, 1440, 1920, 3840 px), sorted
 * ascending by width for deterministic runs.
 */
export const EXTENDED_VIEWPORT_MATRIX: readonly MatrixViewport[] = [
  { name: 'phone-small', width: 320, height: 568 },
  { name: 'mobile', width: 375, height: 667 },
  { name: 'tablet', width: 768, height: 1024 },
  { name: 'laptop', width: 1280, height: 800 },
  { name: 'desktop-small', width: 1440, height: 900 },
  { name: 'desktop', width: 1920, height: 1080 },
  { name: 'tv-4k', width: 3840, height: 2160 },
]

/**
 * 1px tolerance for sub-pixel rounding: a `scrollWidth` exactly one pixel over
 * `clientWidth` is a rounding artifact, not a real horizontal scrollbar.
 */
export const OVERFLOW_TOLERANCE_PX = 1

export interface ViewportMatrixOptions {
  /** Viewports to cover; defaults to the full 1920/768/375 matrix. */
  viewports?: readonly MatrixViewport[]
  /** Override the primary-controls selector used for the clipping check. */
  controlsSelector?: string
  /** Defaults to true. */
  checkOverflow?: boolean
  /** Defaults to true. */
  checkClipping?: boolean
}

/** Fail when the document can scroll horizontally at the current viewport. */
export async function expectNoHorizontalPageOverflow(page: Page): Promise<void> {
  const overflow = await page.evaluate(() => ({
    scrollWidth: document.documentElement.scrollWidth,
    clientWidth: document.documentElement.clientWidth,
    bodyScrollWidth: document.body?.scrollWidth ?? 0,
  }))

  expect(
    overflow.scrollWidth,
    `horizontal page overflow: scrollWidth ${overflow.scrollWidth} exceeds ` +
      `clientWidth ${overflow.clientWidth}`,
  ).toBeLessThanOrEqual(overflow.clientWidth + OVERFLOW_TOLERANCE_PX)
  expect(
    overflow.bodyScrollWidth,
    `body horizontal overflow: ${overflow.bodyScrollWidth} exceeds clientWidth ${overflow.clientWidth}`,
  ).toBeLessThanOrEqual(overflow.clientWidth + OVERFLOW_TOLERANCE_PX)
}

export interface ClippedControl {
  identity: string
  x: number
  width: number
}

/**
 * Fail when any visible primary control inside `scope` is clipped by the
 * viewport: its bounding box must start at/after the left edge and end
 * at/before the right edge (within the 1px rounding tolerance).
 */
export async function expectNoClippedControls(
  page: Page,
  scope: string,
  controlsSelector?: string,
): Promise<ClippedControl[]> {
  const selector =
    controlsSelector ??
    `${scope} button, ${scope} input, ${scope} select, ${scope} textarea, ${scope} a[href]`
  const clipped: ClippedControl[] = await page.locator(selector).evaluateAll(
    (controls, tolerance) => {
      const offenders: ClippedControl[] = []
      const isInsideSanctionedHorizontalScroll = (element: HTMLElement, slack: number): boolean => {
        let ancestor = element.parentElement
        while (ancestor) {
          const ancestorStyle = window.getComputedStyle(ancestor)
          if (ancestorStyle.overflowX === 'auto' || ancestorStyle.overflowX === 'scroll') {
            if (ancestor.scrollWidth > ancestor.clientWidth + slack) {
              const clip = ancestor.getBoundingClientRect()
              if (clip.x >= -slack && clip.x + clip.width <= window.innerWidth + slack) {
                return true
              }
            }
          }
          ancestor = ancestor.parentElement
        }
        return false
      }
      for (const element of controls) {
        const target = element as HTMLElement
        const rect = target.getBoundingClientRect()
        if (rect.width === 0 && rect.height === 0) continue
        const style = window.getComputedStyle(target)
        if (style.visibility === 'hidden' || style.display === 'none') continue
        if (isInsideSanctionedHorizontalScroll(target, tolerance)) continue
        if (rect.x < -tolerance || rect.x + rect.width > window.innerWidth + tolerance) {
          const classes = String(target.className)
            .split(/\s+/)
            .slice(0, 2)
            .join('.')
          offenders.push({
            identity: `${target.tagName.toLowerCase()}${target.id ? `#${target.id}` : ''}.${classes}`,
            x: rect.x,
            width: rect.width,
          })
        }
      }
      return offenders
    },
    OVERFLOW_TOLERANCE_PX,
  )

  const viewportWidth = page.viewportSize()?.width ?? 0
  expect(clipped, `clipped primary controls within ${scope} at ${viewportWidth}px viewport`).toEqual(
    [],
  )
  return clipped
}

/**
 * Set each matrix viewport, run `callback` for the current viewport, then
 * assert zero overflow and zero clipped controls inside `scope`. The viewport
 * is per-test context state in Playwright, so resizing here cannot leak into
 * other tests.
 */
export async function runViewportMatrix(
  page: Page,
  scope: string,
  callback: (viewport: MatrixViewport) => Promise<unknown>,
  options: ViewportMatrixOptions = {},
): Promise<void> {
  const viewports = options.viewports ?? VIEWPORT_MATRIX
  const checkOverflow = options.checkOverflow ?? true
  const checkClipping = options.checkClipping ?? true

  for (const viewport of viewports) {
    await page.setViewportSize({ width: viewport.width, height: viewport.height })
    await callback(viewport)
    if (checkOverflow) await expectNoHorizontalPageOverflow(page)
    if (checkClipping) await expectNoClippedControls(page, scope, options.controlsSelector)
  }
}
