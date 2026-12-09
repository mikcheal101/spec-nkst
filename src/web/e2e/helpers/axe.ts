import AxeBuilder from '@axe-core/playwright'
import { expect, type Locator, type Page } from '@playwright/test'

/**
 * T116 - shared accessibility assertions for the in-scope release surfaces.
 *
 * The helper deliberately fails on every critical/serious WCAG 2.1 AA finding
 * and on every colour-contrast finding, while still reporting the complete rule
 * set for the scanned subtree. Scans are scoped to the feature surfaces so that
 * unrelated, pre-existing pages do not mask a regression here.
 */

const WCAG_21_AA = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']
const BLOCKING_IMPACTS = new Set(['critical', 'serious'])

export interface A11yOptions {
  /** CSS selectors whose union defines the scanned subtree. */
  include?: string[]
  /** CSS selectors to exclude from the scan (documented waivers only). */
  exclude?: string[]
  /** Rule ids to ignore, each with a written justification in the spec. */
  allowRules?: string[]
}

function formatViolations(violations: Awaited<ReturnType<AxeBuilder['analyze']>>['violations']) {
  return violations.map((violation) => ({
    id: violation.id,
    impact: violation.impact,
    help: violation.help,
    nodes: violation.nodes.map((node) => node.target.join(' ')),
  }))
}

export async function expectNoA11yViolations(page: Page, options: A11yOptions = {}) {
  if (options.allowRules?.includes('scrollable-region-focusable')) {
    throw new Error(
      'scrollable-region-focusable must never be waived: scrollable tier surfaces stay keyboard-focusable (T095).',
    )
  }
  let builder = new AxeBuilder({ page }).withTags(WCAG_21_AA)
  for (const selector of options.include ?? []) builder = builder.include(selector)
  for (const selector of options.exclude ?? []) builder = builder.exclude(selector)
  for (const rule of options.allowRules ?? []) builder = builder.disableRules(rule)

  const results = await builder.analyze()
  const blocking = results.violations.filter(
    (violation) =>
      BLOCKING_IMPACTS.has(violation.impact ?? '') || violation.id === 'color-contrast',
  )

  expect(formatViolations(blocking), 'WCAG 2.1 AA violations').toEqual([])
  return results
}

/** Fails when the document can scroll horizontally at the current viewport. */
export async function expectNoHorizontalOverflow(page: Page) {
  const overflow = await page.evaluate(() => {
    const root = document.documentElement
    return {
      scrollWidth: root.scrollWidth,
      clientWidth: root.clientWidth,
      bodyScrollWidth: document.body.scrollWidth,
    }
  })

  expect(
    overflow.scrollWidth,
    `document scrollWidth ${overflow.scrollWidth} exceeds clientWidth ${overflow.clientWidth}`,
  ).toBeLessThanOrEqual(overflow.clientWidth + 1)
  expect(overflow.bodyScrollWidth).toBeLessThanOrEqual(overflow.clientWidth + 1)
}

/**
 * Focuses the control and asserts a rendered, non-zero focus indicator. The
 * application ships a global focus outline for both `:focus-visible` and
 * programme/pointer focus (see src/styles/base.css), so this is deterministic
 * even when Playwright focuses programmatically.
 */
export async function expectVisibleFocus(control: Locator) {
  await control.focus()
  const indicator = await control.evaluate((element) => {
    const style = window.getComputedStyle(element)
    const outlineWidth = Number.parseFloat(style.outlineWidth || '0')
    const hasOutline = style.outlineStyle !== 'none' && outlineWidth >= 2
    const hasShadow = style.boxShadow !== 'none' && style.boxShadow.trim() !== ''
    return {
      hasOutline,
      hasShadow,
      outline: `${style.outlineStyle} ${style.outlineWidth}`,
      identity: `${element.tagName.toLowerCase()}#${element.id || '-'}.${String(element.className).split(/\s+/).slice(0, 2).join('.')}`,
    }
  })

  expect(
    indicator.hasOutline || indicator.hasShadow,
    `focused control has no visible focus indicator (${indicator.outline}) on ${indicator.identity}`,
  ).toBe(true)
}

/** Asserts every visible, enabled control inside the scope keeps a focus ring. */
export async function expectEveryControlHasFocusIndicator(page: Page, scope: string) {
  const controls = page.locator(
    `${scope} a[href], ${scope} button:not([disabled]), ${scope} input:not([disabled]), ` +
      `${scope} select:not([disabled]), ${scope} textarea:not([disabled]), ` +
      `${scope} [tabindex]:not([tabindex='-1'])`,
  )
  const count = await controls.count()

  for (let index = 0; index < count; index += 1) {
    const control = controls.nth(index)
    if (!(await control.isVisible())) continue
    await expectVisibleFocus(control)
  }

  return count
}

/**
 * T095 — asserts every scrollable region inside the scope is keyboard-focusable
 * with an accessible name (covers axe-core `scrollable-region-focusable` at the
 * DOM level, so the rule must never appear in an `allowRules` waiver).
 */
export async function expectScrollableRegionsFocusable(page: Page, scope = '.page') {
  const regions = await page.locator(`${scope} .overflow-x-auto, ${scope} .overflow-y-auto`).all()
  expect(regions.length, 'expected at least one scrollable region in scope').toBeGreaterThan(0)

  for (const region of regions) {
    if (!(await region.isVisible())) continue
    const tabIndex = await region.getAttribute('tabindex')
    expect(tabIndex, 'scrollable region must be keyboard-focusable (tabindex="0")').toBe('0')
    expect(await region.getAttribute('role'), 'scrollable region must expose role="region"').toBe('region')
    const label =
      (await region.getAttribute('aria-label')) ?? (await region.getAttribute('aria-labelledby'))
    expect(label, 'scrollable region must have an accessible name').toBeTruthy()
  }

  return regions.length
}
