import { expect, test, type Page } from '@playwright/test'
import { loginAsSuperAdmin } from '../tests/helpers/auth'
import {
  expectEveryControlHasFocusIndicator,
  expectNoA11yViolations,
  expectNoHorizontalOverflow,
  expectVisibleFocus,
} from './helpers/axe'
import {
  OVERFLOW_TOLERANCE_PX,
  expectNoClippedControls,
  expectNoHorizontalPageOverflow,
} from './helpers/viewport-matrix'

/**
 * T035 — US4 large-screen and TV suite (specs/018-multi-viewport-responsiveness).
 *
 * Large/TV tier is 1920 px and above (FR-001). At the 1920, 2560, and 3840 px
 * representative widths this suite asserts the viewport-layout contract:
 * - Content column caps at 1280 px (`tier-cap`, 80rem at the 16 px root) and
 *   stays centered (FR-004, SC-007).
 * - Body text line length stays between 60 and 90 characters per line, via the
 *   `--measure-tv-*` tokens and the `tier-measure` (66ch) enforcement hook.
 * - Critical content controls stay clear of the 5% TV safe-area on the left
 *   and right edges (`--safe-area-tv`, `tier-safe`); vertical overscan stays
 *   with the sticky chrome, so only horizontal bands are gated here.
 * - TV distance type scale tokens (`--text-tv-*`) exist with the specified
 *   steps in strictly increasing order, and rendered type keeps its hierarchy.
 * - Directional (Tab/arrow) navigation follows a predictable order: every Tab
 *   stop keeps a visible focus indicator, regions stay contiguous, and content
 *   stops run in visual row order; native selects still operate by arrow keys.
 *
 * Real-stack suite: needs PROFILE_E2E_USERNAME/PROFILE_E2E_PASSWORD
 * (`npm run prepare:e2e` from src/web). Skips with a clear message otherwise,
 * following the responsive-phone/tablet/keyboard spec pattern.
 *
 * Run (fixtures from `npm run prepare:e2e`, loaded by playwright.config.ts):
 *   npx playwright test e2e/responsive-tv.spec.ts --project=chromium
 */

const CREDENTIALS_MISSING =
  !process.env.PROFILE_E2E_USERNAME || !process.env.PROFILE_E2E_PASSWORD

/** Large/TV representative widths (FR-001 tier, FR-002 boundaries). */
const TV_VIEWPORTS = [
  { name: 'tv-1920', width: 1920, height: 1080 },
  { name: 'tv-2560', width: 2560, height: 1440 },
  { name: 'tv-4k', width: 3840, height: 2160 },
] as const

/** 1280 px content cap: 80rem at the fixed 16 px document root. */
const CONTENT_CAP_PX = 1280
/** Left/right gaps of a centered column may differ by rounding only. */
const CENTER_TOLERANCE_PX = 4
/** Readable line length bounds from the viewport-layout contract. */
const MEASURE_MIN_CH = 60
const MEASURE_MAX_CH = 90
/** TV overscan safe area kept clear of critical controls on each edge. */
const SAFE_AREA_RATIO = 0.05
/** Row tolerance when comparing visual Tab-stop positions. */
const ROW_TOLERANCE_PX = 24
const MAX_TAB_STOPS = 40

const SEARCH_PLACEHOLDER = 'Search by name, email or phone'

interface ContentGeometry {
  columnWidth: number
  columnLeft: number
  mainLeft: number
  mainWidth: number
  maxWidthCss: string
}

interface SafeAreaProbe {
  paddingLeft: number
  paddingRight: number
  expected: number
}

interface LineLengthProbe {
  maxCharsPerLine: number
  lines: number
}

interface TypeScale {
  body: string
  title: string
  hero: string
  display: string
  measureMin: string
  measureMax: string
  safeArea: string
  bodyFontPx: number
  headingFontPx: number
}

interface TabStop {
  label: string
  region: string
  x: number
  y: number
  hasIndicator: boolean
}

async function openDashboard(page: Page, width: number, height: number): Promise<void> {
  await page.setViewportSize({ width, height })
  await page.goto('/dashboard', { waitUntil: 'domcontentloaded' })
  await expect(page.locator('h1, h2').first(), `dashboard heading renders at ${width}px`).toBeVisible({
    timeout: 20000,
  })
  expect(
    new URL(page.url()).pathname,
    `expected to stay on /dashboard at ${width}px (guard redirect would audit the wrong page)`,
  ).toBe('/dashboard')
}

/** Geometry of the capped content column (`main .tier-cap`, T033). */
async function contentGeometry(page: Page): Promise<ContentGeometry> {
  return page.evaluate(() => {
      const main = document.querySelector('main')
      if (!main) throw new Error('main element is missing')
      const column = main.querySelector('.tier-cap, .tier-container-tv') ?? main
      const columnRect = column.getBoundingClientRect()
      const mainRect = main.getBoundingClientRect()
      return {
        columnWidth: columnRect.width,
        columnLeft: columnRect.left,
        mainLeft: mainRect.left,
        mainWidth: mainRect.width,
        maxWidthCss: window.getComputedStyle(column).maxWidth,
      }
    })
}

/** Critical content controls (inside `main`) that touch the 5% side bands. */
async function safeAreaOffenders(page: Page): Promise<string[]> {
  return page.evaluate(
    (options: { ratio: number; tolerance: number }) => {
      const main = document.querySelector('main') ?? document.body
      const leftBand = window.innerWidth * options.ratio
      const rightBand = window.innerWidth * (1 - options.ratio)
      const bad: string[] = []
      const controls = Array.from(
        main.querySelectorAll('button, input, select, textarea, a[href], [role="button"]'),
      )
      for (const element of controls) {
        const target = element as HTMLElement
        const rect = target.getBoundingClientRect()
        if (rect.width === 0 && rect.height === 0) continue
        const style = window.getComputedStyle(target)
        if (style.visibility === 'hidden' || style.display === 'none') continue
        if (rect.left < leftBand - options.tolerance || rect.right > rightBand + options.tolerance) {
          bad.push(
            `${target.tagName.toLowerCase()}#${target.id || '-'} ` +
              `x=${Math.round(rect.left)}..${Math.round(rect.right)} band=${Math.round(leftBand)}..${Math.round(rightBand)}`,
          )
        }
      }
      return bad
    },
    { ratio: SAFE_AREA_RATIO, tolerance: OVERFLOW_TOLERANCE_PX },
  )
}

/** Resolved `tier-safe` inline padding against its 5% expectation. */
async function safeAreaPadding(page: Page): Promise<SafeAreaProbe> {
  return page.evaluate((ratio: number) => {
    const host = document.querySelector('main .tier-cap') ?? document.body
    const probe = document.createElement('div')
    probe.className = 'tier-safe'
    probe.style.width = '100%'
    host.appendChild(probe)
    const style = window.getComputedStyle(probe)
    const hostWidth = (probe.parentElement as HTMLElement).getBoundingClientRect().width
    const result = {
      paddingLeft: Number.parseFloat(style.paddingLeft || '0'),
      paddingRight: Number.parseFloat(style.paddingRight || '0'),
      expected: hostWidth * ratio,
    }
    probe.remove()
    return result
  }, SAFE_AREA_RATIO)
}

/**
 * Longest rendered line of a `tier-measure` probe paragraph, in characters.
 * The probe carries one text node, so per-character Range rects group cleanly
 * into line boxes by their vertical position.
 */
async function tierMeasureLineLength(page: Page): Promise<LineLengthProbe> {
  return page.evaluate(() => {
    const host = document.querySelector('main .tier-cap') ?? document.body
    const probe = document.createElement('p')
    probe.className = 'tier-measure'
    probe.textContent =
      'Television viewers read at distance so the measure keeps each line readable without ' +
      'horizontal eye strain across the room while the content column stays capped and centered. '.repeat(4)
    host.appendChild(probe)
    const text = probe.firstChild
    let maxCharsPerLine = 0
    let lines = 0
    if (text) {
      const range = document.createRange()
      let current = 0
      let lastTop: number | null = null
      const length = text.textContent?.length ?? 0
      for (let index = 0; index < length; index += 1) {
        range.setStart(text, index)
        range.setEnd(text, index + 1)
        const rect = range.getClientRects()[0]
        if (!rect) continue
        if (lastTop === null || Math.abs(rect.top - lastTop) > 2) {
          maxCharsPerLine = Math.max(maxCharsPerLine, current)
          current = 1
          lastTop = rect.top
          lines += 1
        } else {
          current += 1
        }
      }
      maxCharsPerLine = Math.max(maxCharsPerLine, current)
    }
    probe.remove()
    return { maxCharsPerLine, lines }
  })
}

async function tvTypeScale(page: Page): Promise<TypeScale> {
  return page.evaluate(() => {
    const root = window.getComputedStyle(document.documentElement)
    const pick = (name: string): string => root.getPropertyValue(name).trim()
    const bodyFontPx = Number.parseFloat(window.getComputedStyle(document.body).fontSize || '0')
    const heading = document.querySelector('main h1, main h2')
    const headingFontPx = heading
      ? Number.parseFloat(window.getComputedStyle(heading).fontSize || '0')
      : 0
    return {
      body: pick('--text-tv-body'),
      title: pick('--text-tv-title'),
      hero: pick('--text-tv-hero'),
      display: pick('--text-tv-display'),
      measureMin: pick('--measure-tv-min'),
      measureMax: pick('--measure-tv-max'),
      safeArea: pick('--safe-area-tv'),
      bodyFontPx,
      headingFontPx,
    }
  })
}

function remToPx(value: string): number {
  const match = value.match(/^([\d.]+)rem$/)
  return match ? Number.parseFloat(match[1]) * 16 : Number.NaN
}

async function collectTabStops(page: Page): Promise<TabStop[]> {
  await page.evaluate(() => {
    const active = document.activeElement as HTMLElement | null
    if (active && active !== document.body) active.blur()
  })
  const stops: TabStop[] = []
  for (let index = 0; index < MAX_TAB_STOPS; index += 1) {
    await page.keyboard.press('Tab')
    const stop = await page.evaluate((tolerance: number) => {
      void tolerance
      const active = document.activeElement as HTMLElement | null
      if (!active || active === document.body) return null
      const rect = active.getBoundingClientRect()
      const style = window.getComputedStyle(active)
      const outlineWidth = Number.parseFloat(style.outlineWidth || '0')
      const hasOutline = style.outlineStyle !== 'none' && outlineWidth >= 2
      const hasShadow = style.boxShadow !== 'none' && style.boxShadow.trim() !== ''
      const regionTarget = active.closest('aside.sidebar, header, main')
      let region = 'other'
      if (regionTarget) {
        if (regionTarget.tagName.toLowerCase() === 'aside') region = 'sidebar'
        else if (regionTarget.tagName.toLowerCase() === 'header') region = 'header'
        else region = 'main'
      }
      return {
        label:
          active.getAttribute('aria-label') ||
          active.getAttribute('placeholder') ||
          (active.textContent ?? '').trim().slice(0, 40) ||
          `${active.tagName.toLowerCase()}#${active.id || '-'}`,
        region,
        x: rect.left + rect.width / 2,
        y: rect.top + rect.height / 2,
        hasIndicator: hasOutline || hasShadow,
      }
    }, OVERFLOW_TOLERANCE_PX)
    if (stop === null) break
    expect(
      stop.hasIndicator,
      `Tab stop ${stops.length + 1} ("${stop.label}", ${stop.region}) shows no visible focus`,
    ).toBe(true)
    stops.push(stop)
  }
  return stops
}

test.describe('US4 large-screen and TV readability (real stack)', () => {
  test.skip(
    CREDENTIALS_MISSING,
    'Set PROFILE_E2E_USERNAME and PROFILE_E2E_PASSWORD (npm run prepare:e2e) for cross-stack run',
  )

  test.beforeEach(async ({ page }) => {
    await loginAsSuperAdmin(page)
  })

  for (const viewport of TV_VIEWPORTS) {
    test(`content column caps at 1280px and centers at ${viewport.width}px (${viewport.name})`, async ({
      page,
    }) => {
      await openDashboard(page, viewport.width, viewport.height)

      const geometry = await contentGeometry(page)
      expect(
        geometry.maxWidthCss,
        `capped column max-width resolves to 1280px at ${viewport.width}px (got ${geometry.maxWidthCss})`,
      ).toBe('1280px')
      expect(
        geometry.columnWidth,
        `content column exceeds the 1280px cap at ${viewport.width}px`,
      ).toBeLessThanOrEqual(CONTENT_CAP_PX + OVERFLOW_TOLERANCE_PX)

      // Centered inside `main`: the gutters on each side match.
      const leftGap = geometry.columnLeft - geometry.mainLeft
      const columnRight = geometry.columnLeft + geometry.columnWidth
      const rightGap = geometry.mainLeft + geometry.mainWidth - columnRight
      expect(
        Math.abs(leftGap - rightGap),
        `content column is not centered at ${viewport.width}px (left ${Math.round(leftGap)} vs right ${Math.round(rightGap)})`,
      ).toBeLessThanOrEqual(CENTER_TOLERANCE_PX)

      // The capped column itself clears the 5% side bands.
      const band = viewport.width * SAFE_AREA_RATIO
      expect(geometry.columnLeft, `column enters the left safe-area at ${viewport.width}px`).toBeGreaterThanOrEqual(
        band - OVERFLOW_TOLERANCE_PX,
      )
      expect(columnRight, `column enters the right safe-area at ${viewport.width}px`).toBeLessThanOrEqual(
        viewport.width - band + OVERFLOW_TOLERANCE_PX,
      )

      // Both overflow helpers agree: viewport-matrix is the contract gate and
      // axe.ts is the accessibility gate; either failing is a TV regression.
      await expectNoHorizontalPageOverflow(page)
      await expectNoHorizontalOverflow(page)
      await expectNoClippedControls(page, 'main')
      await expectNoA11yViolations(page, { include: ['main'] })
    })

    test(`body text stays within 60 to 90 characters per line at ${viewport.width}px (${viewport.name})`, async ({
      page,
    }) => {
      await openDashboard(page, viewport.width, viewport.height)
      const scale = await tvTypeScale(page)

      // Token contract first: the readable-measure bounds are exact.
      expect(scale.measureMin, 'measure minimum token').toBe('60ch')
      expect(scale.measureMax, 'measure maximum token').toBe('90ch')

      // Enforcement hook: a tier-measure paragraph renders inside the bounds.
      const probe = await tierMeasureLineLength(page)
      expect(probe.lines, `tier-measure probe wraps at ${viewport.width}px`).toBeGreaterThan(1)
      expect(
        probe.maxCharsPerLine,
        `longest tier-measure line is ${probe.maxCharsPerLine} chars at ${viewport.width}px (want 60-90)`,
      ).toBeGreaterThanOrEqual(MEASURE_MIN_CH)
      expect(
        probe.maxCharsPerLine,
        `longest tier-measure line is ${probe.maxCharsPerLine} chars at ${viewport.width}px (want 60-90)`,
      ).toBeLessThanOrEqual(MEASURE_MAX_CH)

      await expectNoHorizontalPageOverflow(page)
      await expectNoHorizontalOverflow(page)
    })

    test(`critical controls stay clear of the 5% safe-area at ${viewport.width}px (${viewport.name})`, async ({
      page,
    }) => {
      await openDashboard(page, viewport.width, viewport.height)
      const scale = await tvTypeScale(page)
      expect(scale.safeArea, 'safe-area token').toBe('5%')

      // The tier-safe hook resolves to exactly 5% of its containing block.
      const padding = await safeAreaPadding(page)
      expect(
        padding.paddingLeft,
        `tier-safe left padding is 5% at ${viewport.width}px (got ${padding.paddingLeft}px, want ${padding.expected}px)`,
      ).toBeLessThanOrEqual(padding.expected + OVERFLOW_TOLERANCE_PX)
      expect(
        padding.paddingLeft,
        `tier-safe left padding collapses the safe-area at ${viewport.width}px`,
      ).toBeGreaterThanOrEqual(padding.expected - OVERFLOW_TOLERANCE_PX)
      expect(
        padding.paddingRight,
        `tier-safe right padding is 5% at ${viewport.width}px (got ${padding.paddingRight}px, want ${padding.expected}px)`,
      ).toBeLessThanOrEqual(padding.expected + OVERFLOW_TOLERANCE_PX)
      expect(
        padding.paddingRight,
        `tier-safe right padding collapses the safe-area at ${viewport.width}px`,
      ).toBeGreaterThanOrEqual(padding.expected - OVERFLOW_TOLERANCE_PX)

      // No critical content control sits inside the side overscan bands.
      const offenders = await safeAreaOffenders(page)
      expect(offenders, `critical controls inside the 5% safe-area at ${viewport.width}px`).toEqual([])

      await expectNoHorizontalPageOverflow(page)
      await expectNoHorizontalOverflow(page)
      await expectNoClippedControls(page, 'main')
    })

    test(`TV distance type scale applies at ${viewport.width}px (${viewport.name})`, async ({
      page,
    }) => {
      await openDashboard(page, viewport.width, viewport.height)
      const scale = await tvTypeScale(page)

      // Exact distance-scale steps above --text-hero (2rem).
      expect(scale.body, 'TV body step').toBe('1.125rem')
      expect(scale.title, 'TV title step').toBe('1.75rem')
      expect(scale.hero, 'TV hero step').toBe('2.5rem')
      expect(scale.display, 'TV display step').toBe('3rem')

      // Steps strictly increase: display > hero > title > body.
      const steps = [scale.body, scale.title, scale.hero, scale.display].map(remToPx)
      expect(steps.every((step) => Number.isFinite(step)), `TV steps parse as rem (${steps.join(', ')})`).toBe(true)
      for (let index = 1; index < steps.length; index += 1) {
        expect(steps[index], `TV step ${index + 1} exceeds step ${index}`).toBeGreaterThan(steps[index - 1])
      }

      // Rendered type keeps its hierarchy at viewing distance: body never
      // shrinks below the 16 px document base and headings stay larger.
      expect(scale.bodyFontPx, `body type shrinks at ${viewport.width}px`).toBeGreaterThanOrEqual(16)
      expect(scale.headingFontPx, `dashboard heading is missing at ${viewport.width}px`).toBeGreaterThan(0)
      expect(
        scale.headingFontPx,
        `heading hierarchy collapses at ${viewport.width}px (heading ${scale.headingFontPx}px vs body ${scale.bodyFontPx}px)`,
      ).toBeGreaterThan(scale.bodyFontPx)

      await expectNoHorizontalPageOverflow(page)
      await expectNoHorizontalOverflow(page)
    })

    test(`directional navigation stays predictable at ${viewport.width}px (${viewport.name})`, async ({
      page,
    }) => {
      test.setTimeout(120000)
      await openDashboard(page, viewport.width, viewport.height)

      const stops = await collectTabStops(page)
      expect(stops.length, `too few Tab stops at ${viewport.width}px to judge order`).toBeGreaterThanOrEqual(3)

      // Regions stay contiguous: focus never bounces between sidebar, header,
      // and content, which is what makes directional movement predictable.
      const seen = new Map<string, { first: number; last: number }>()
      stops.forEach((stop, index) => {
        const entry = seen.get(stop.region)
        if (!entry) seen.set(stop.region, { first: index, last: index })
        else entry.last = index
      })
      for (const [region, entry] of seen) {
        for (let index = entry.first; index <= entry.last; index += 1) {
          expect(stops[index].region, `focus leaves ${region} and returns at ${viewport.width}px`).toBe(region)
        }
      }

      // Content stops run in visual row order: same-row stops move right,
      // never jump back up the page.
      const mainStops = stops.filter((stop) => stop.region === 'main')
      expect(mainStops.length, `no Tab stops inside content at ${viewport.width}px`).toBeGreaterThanOrEqual(1)
      for (let index = 1; index < mainStops.length; index += 1) {
        const previous = mainStops[index - 1]
        const current = mainStops[index]
        if (Math.abs(current.y - previous.y) <= ROW_TOLERANCE_PX) {
          expect(
            current.x,
            `content Tab stop "${current.label}" jumps left on its row at ${viewport.width}px`,
          ).toBeGreaterThanOrEqual(previous.x - ROW_TOLERANCE_PX)
        } else {
          expect(
            current.y,
            `content Tab stop "${current.label}" jumps above the previous row at ${viewport.width}px`,
          ).toBeGreaterThan(previous.y)
        }
      }

      // The first content stop keeps the shipped focus ring, and every content
      // control keeps one: TV focus is never invisible.
      const firstMain = page.locator('main a[href], main button, main input, main select, main textarea').first()
      if ((await firstMain.count()) > 0 && (await firstMain.isVisible())) {
        await expectVisibleFocus(firstMain)
      }
      await expectEveryControlHasFocusIndicator(page, 'main')
      await expectNoHorizontalPageOverflow(page)
      await expectNoHorizontalOverflow(page)
    })
  }

  test('members toolbar operates by arrow keys at TV widths (directional pad)', async ({ page }) => {
    test.setTimeout(180000)
    for (const viewport of TV_VIEWPORTS) {
      await page.setViewportSize({ width: viewport.width, height: viewport.height })
      await page.goto('/members', { waitUntil: 'domcontentloaded' })
      await expect(page.locator('h1, h2').first(), `members heading renders at ${viewport.width}px`).toBeVisible({
        timeout: 20000,
      })

      // Predictable order: search precedes the filter selects and sort.
      const search = page.getByPlaceholder(SEARCH_PLACEHOLDER)
      await expect(search, `member search is rendered at ${viewport.width}px`).toBeVisible()
      const sort = page.getByLabel('Sort', { exact: true })
      await expect(sort, `sort select is rendered at ${viewport.width}px`).toBeVisible()
      const searchBox = await search.boundingBox()
      const sortBox = await sort.boundingBox()
      expect(searchBox, `search has a box at ${viewport.width}px`).not.toBeNull()
      expect(sortBox, `sort has a box at ${viewport.width}px`).not.toBeNull()
      if (searchBox && sortBox) {
        expect(
          searchBox.y,
          `search sits below sort at ${viewport.width}px (toolbar order flips)`,
        ).toBeLessThanOrEqual(sortBox.y + ROW_TOLERANCE_PX)
      }

      // Arrow-key operation without a pointer: Gender → Male commits the
      // filter, Home clears it, all reflected in the URL.
      const gender = page.getByLabel('Gender', { exact: true })
      if ((await gender.count()) > 0 && (await gender.isVisible())) {
        await gender.focus()
        await expectVisibleFocus(gender)
        await page.keyboard.press('ArrowDown')
        await expect(gender, `keyboard selects Male at ${viewport.width}px`).toHaveValue('Male', {
          timeout: 10000,
        })
        await expect(page, `gender filter is reflected in the URL at ${viewport.width}px`).toHaveURL(
          /gender=Male/,
          { timeout: 10000 },
        )
        await page.keyboard.press('Home')
        await expect(gender, `keyboard clears the gender filter at ${viewport.width}px`).toHaveValue('', {
          timeout: 10000,
        })
      }

      await expectNoHorizontalPageOverflow(page)
      await expectNoHorizontalOverflow(page)
      await expectNoClippedControls(page, 'main')
    }
  })
})
