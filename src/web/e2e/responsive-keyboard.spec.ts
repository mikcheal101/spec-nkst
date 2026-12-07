import { expect, test, type Locator, type Page } from '@playwright/test'
import { loginAsSuperAdmin } from '../tests/helpers/auth'
import {
  expectEveryControlHasFocusIndicator,
  expectNoHorizontalOverflow,
  expectVisibleFocus,
} from './helpers/axe'
import { SPOT_CHECK_VIEWPORTS } from './helpers/viewport-matrix'

/**
 * T031 — US3 keyboard-only suite (specs/018-multi-viewport-responsiveness).
 *
 * Laptop (1024–1439 px) and desktop (1440–1919 px) users work dense data
 * grids with Tab only. At the 1280 px laptop and 1440 px desktop
 * representative widths this suite completes filter, sort, and row actions
 * without a pointer, asserts the focus order stays logical, and asserts a
 * rendered focus indicator at every Tab stop (axe.ts helpers).
 *
 * Run (fixtures from `npm run prepare:e2e`, loaded by playwright.config.ts):
 *   npx playwright test e2e/responsive-keyboard.spec.ts --project=chromium
 */

const CREDENTIALS_MISSING =
  !process.env.PROFILE_E2E_USERNAME || !process.env.PROFILE_E2E_PASSWORD

/** Laptop representative + desktop-tier lower edge (spec US3, FR-001 tiers). */
const KEYBOARD_VIEWPORTS = [
  SPOT_CHECK_VIEWPORTS.find((viewport) => viewport.width === 1280)!,
  SPOT_CHECK_VIEWPORTS.find((viewport) => viewport.width === 1440)!,
]

const SEARCH_PLACEHOLDER = 'Search by name, email or phone'
const MAX_TAB_STOPS = 60

interface TabStop {
  label: string
  hasIndicator: boolean
}

async function focusedLabel(page: Page): Promise<string> {
  return page.evaluate(() => {
    const active = document.activeElement as HTMLElement | null
    if (!active || active === document.body) return '(body)'
    return (
      active.getAttribute('aria-label') ||
      active.getAttribute('placeholder') ||
      (active.textContent ?? '').trim().slice(0, 40) ||
      `${active.tagName.toLowerCase()}#${active.id || '-'}`
    )
  })
}

async function focusedHasIndicator(page: Page): Promise<boolean> {
  return page.evaluate(() => {
    const active = document.activeElement as HTMLElement | null
    if (!active || active === document.body) return false
    const style = window.getComputedStyle(active)
    const outlineWidth = Number.parseFloat(style.outlineWidth || '0')
    const hasOutline = style.outlineStyle !== 'none' && outlineWidth >= 2
    const hasShadow = style.boxShadow !== 'none' && style.boxShadow.trim() !== ''
    return hasOutline || hasShadow
  })
}

/**
 * Press Tab until `target` owns focus. Every intermediate stop must keep a
 * rendered focus indicator; a stop without one fails the walk immediately.
 */
async function tabTo(page: Page, target: Locator, what: string): Promise<number> {
  let stops = 0
  for (let index = 0; index < MAX_TAB_STOPS; index += 1) {
    if (await target.evaluate((element) => element === document.activeElement)) {
      return stops
    }
    await page.keyboard.press('Tab')
    stops += 1
    const label = await focusedLabel(page)
    expect(label, `Tab walk to ${what} left the page on stop ${stops}`).not.toBe('(body)')
    expect(
      await focusedHasIndicator(page),
      `Tab stop ${stops} ("${label}") on the way to ${what} shows no visible focus`,
    ).toBe(true)
  }
  const reached = await target.evaluate((element) => element === document.activeElement)
  expect(reached, `${what} not reached within ${MAX_TAB_STOPS} Tab stops`).toBe(true)
  return stops
}

/** Collect Tab stops from the current focus until `target` owns focus. */
async function collectTabStops(page: Page, target: Locator, what: string): Promise<TabStop[]> {
  const stops: TabStop[] = []
  for (let index = 0; index < MAX_TAB_STOPS; index += 1) {
    if (await target.evaluate((element) => element === document.activeElement)) {
      return stops
    }
    await page.keyboard.press('Tab')
    const label = await focusedLabel(page)
    expect(label, `Tab walk to ${what} left the page`).not.toBe('(body)')
    const hasIndicator = await focusedHasIndicator(page)
    expect(hasIndicator, `Tab stop ("${label}") on the way to ${what} shows no visible focus`).toBe(
      true,
    )
    stops.push({ label, hasIndicator })
  }
  expect(
    await target.evaluate((element) => element === document.activeElement),
    `${what} not reached within ${MAX_TAB_STOPS} Tab stops`,
  ).toBe(true)
  return stops
}

function indexOfStop(stops: TabStop[], pattern: RegExp): number {
  return stops.findIndex((stop) => pattern.test(stop.label))
}

async function openMembers(page: Page, width: number, height: number) {
  await page.setViewportSize({ width, height })
  await page.goto('/members', { waitUntil: 'domcontentloaded' })
  await expect(page.locator('h1, h2').first(), `members heading renders at ${width}px`).toBeVisible(
    { timeout: 20000 },
  )
  await page.waitForLoadState('networkidle')
}

test.describe('US3 keyboard-only operation on laptop and desktop (real stack)', () => {
  test.skip(
    CREDENTIALS_MISSING,
    'Set PROFILE_E2E_USERNAME and PROFILE_E2E_PASSWORD (npm run prepare:e2e) for cross-stack run',
  )

  test.beforeEach(async ({ page }) => {
    await loginAsSuperAdmin(page)
  })

  for (const viewport of KEYBOARD_VIEWPORTS) {
    test(`toolbar Tab order is logical with visible focus at ${viewport.width}px (${viewport.name})`, async ({
      page,
    }) => {
      await openMembers(page, viewport.width, viewport.height)

      const search = page.getByPlaceholder(SEARCH_PLACEHOLDER)
      await expect(search, 'member search is rendered').toBeVisible()
      const sort = page.getByLabel('Sort', { exact: true })
      await expect(sort, 'sort select is rendered').toBeVisible()

      // Walk the full page from the top: sidebar and header stops precede the
      // toolbar, and the toolbar itself must run search → position → gender →
      // status → sort in DOM order.
      const stops = await collectTabStops(page, sort, 'sort select')

      const searchIndex = indexOfStop(stops, /search by name/i)
      expect(searchIndex, 'search precedes sort in Tab order').toBeGreaterThanOrEqual(0)
      const positionIndex = indexOfStop(stops, /^position$/i)
      const genderIndex = indexOfStop(stops, /^gender$/i)
      const statusIndex = indexOfStop(stops, /^status$/i)
      for (const [name, index] of [
        ['Position filter', positionIndex],
        ['Gender filter', genderIndex],
        ['Status filter', statusIndex],
      ] as const) {
        expect(index, `${name} is Tab-reachable before sort`).toBeGreaterThanOrEqual(0)
      }
      expect(positionIndex, 'position follows search').toBeGreaterThan(searchIndex)
      expect(genderIndex, 'gender follows position').toBeGreaterThan(positionIndex)
      expect(statusIndex, 'status follows gender').toBeGreaterThan(genderIndex)

      // The reached sort control keeps the shipped focus ring, and every
      // toolbar control keeps one: Tab-only users never lose their place.
      await expectVisibleFocus(sort)
      await expectEveryControlHasFocusIndicator(page, '.members-toolbar')
      await expectNoHorizontalOverflow(page)
    })

    test(`filter operates keyboard-only at ${viewport.width}px (${viewport.name})`, async ({
      page,
    }) => {
      await openMembers(page, viewport.width, viewport.height)

      const search = page.getByPlaceholder(SEARCH_PLACEHOLDER)
      await expect(search).toBeVisible()
      const gender = page.getByLabel('Gender', { exact: true })
      await expect(gender).toBeVisible()

      await tabTo(page, gender, 'Gender filter')
      await expectVisibleFocus(gender)

      // Native select: ArrowDown moves Gender → Male and commits the filter.
      await page.keyboard.press('ArrowDown')
      await expect(gender, 'keyboard selects Male').toHaveValue('Male', { timeout: 10000 })
      await expect(page, 'gender filter is reflected in the URL').toHaveURL(/gender=Male/, {
        timeout: 10000,
      })
      expect(await focusedHasIndicator(page), 'focus stays visible after filtering').toBe(true)

      // Home returns the select to All and clears the filter, Tab-only.
      await page.keyboard.press('Home')
      await expect(gender, 'keyboard clears the gender filter').toHaveValue('', {
        timeout: 10000,
      })
      await expect(page, 'cleared filter leaves the URL').not.toHaveURL(/gender=Male/, {
        timeout: 10000,
      })
      expect(await focusedHasIndicator(page), 'focus stays visible after clearing').toBe(true)
      await expectNoHorizontalOverflow(page)
    })

    test(`sort operates keyboard-only at ${viewport.width}px (${viewport.name})`, async ({
      page,
    }) => {
      await openMembers(page, viewport.width, viewport.height)

      const sort = page.getByLabel('Sort', { exact: true })
      await expect(sort).toBeVisible()

      await tabTo(page, sort, 'Sort select')
      await expectVisibleFocus(sort)

      // Native select: ArrowDown moves Default → Name A–Z and commits the sort.
      await page.keyboard.press('ArrowDown')
      await expect(sort, 'keyboard selects Name A–Z').toHaveValue('firstName,asc', {
        timeout: 10000,
      })
      await expect(page, 'sort is reflected in the URL').toHaveURL(/sort=firstName/, {
        timeout: 10000,
      })
      expect(await focusedHasIndicator(page), 'focus stays visible after sorting').toBe(true)
      await expectNoHorizontalOverflow(page)
    })

    test(`row actions are Tab-reachable and operable at ${viewport.width}px (${viewport.name})`, async ({
      page,
    }) => {
      await openMembers(page, viewport.width, viewport.height)

      if ((await page.locator('.members-name').count()) === 0) {
        test.skip(true, 'directory has no rows, so no row actions exist to operate')
      }

      // Toolbar first, rows after: the sort select must precede the first row
      // action in Tab order, and the first View action must follow it.
      const firstView = page.getByRole('button', { name: 'View' }).first()
      await expect(firstView, 'first row View action is rendered').toBeVisible()

      const stops = await collectTabStops(page, firstView, 'first row View action')
      const sortIndex = indexOfStop(stops, /^sort$/i)
      expect(sortIndex, 'sort precedes the first row action in Tab order').toBeGreaterThanOrEqual(0)
      await expectVisibleFocus(firstView)

      // Enter activates the focused row action with no pointer involved.
      await page.keyboard.press('Enter')
      await expect(page, 'keyboard opens the member detail').toHaveURL(/\/members\/\d+/, {
        timeout: 15000,
      })
      await expect(page.locator('h1, h2').first(), 'detail heading renders').toBeVisible({
        timeout: 20000,
      })
      await expectNoHorizontalOverflow(page)
    })
  }
})
