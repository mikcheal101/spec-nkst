import { expect, test, type Page } from '@playwright/test'
import { loginAsSuperAdmin, unique } from '../tests/helpers/auth'
import { waitForChurchInGlobalSearch } from './helpers/search'
import {
  expectEveryControlHasFocusIndicator,
  expectNoA11yViolations,
  expectNoHorizontalOverflow,
  expectVisibleFocus,
} from './helpers/axe'

/**
 * T116 - responsive accessibility evidence for the three in-scope surfaces:
 * church create confirmation, top-of-page search, and live dashboard counters.
 *
 * Runs at the three constitution viewports (1920x1080, 768x1024, 375x812)
 * using axe-core WCAG 2.1 AA plus explicit overflow and focus checks.
 */

const VIEWPORTS = [
  { name: 'desktop-1920x1080', width: 1920, height: 1080 },
  { name: 'tablet-768x1024', width: 768, height: 1024 },
  { name: 'mobile-375x812', width: 375, height: 812 },
] as const

const SEARCH_LABEL = /search churches and people/i

// The serial 4-browser matrix shares one stack and one super-admin principal,
// and the API limits /api/v1/churches to 120 requests per minute per principal.
// Earlier tests in the run can legitimately exhaust that budget, so a create
// may answer 429 RATE_LIMITED with `Retry-After: 60`. Treat that as a
// documented transient: honour the header and resubmit instead of failing.
const RATE_LIMIT_RETRIES = 2
const RATE_LIMIT_MAX_WAIT_SECONDS = 65

async function submitChurchCreate(page: Page) {
  const [response] = await Promise.all([
    page.waitForResponse((candidate) =>
      candidate.request().method() === 'POST'
      && new URL(candidate.url()).pathname.endsWith('/api/v1/churches')),
    page.getByRole('button', { name: /save/i }).click(),
  ])
  return response
}

async function createChurch(page: Page) {
  const name = unique('E2E A11Y CHURCH')
  const address = `${Date.now()} Accessibility Avenue`

  await page.getByRole('button', { name: /create church/i }).click()
  await expect(page.getByRole('dialog', { name: /create church/i })).toBeVisible()

  await page.getByLabel(/church name/i).fill(name)
  await page.getByLabel(/^address/i).fill(address)

  let response = await submitChurchCreate(page)
  for (let attempt = 0; response.status() === 429 && attempt < RATE_LIMIT_RETRIES; attempt += 1) {
    const retryAfter = Number(response.headers()['retry-after'] ?? '')
    const waitSeconds = Number.isFinite(retryAfter) && retryAfter > 0
      ? Math.min(retryAfter, RATE_LIMIT_MAX_WAIT_SECONDS)
      : RATE_LIMIT_MAX_WAIT_SECONDS
    // The rate-limit key expires a minute after the window opened, so waiting
    // out the advertised Retry-After guarantees a fresh budget.
    await page.waitForTimeout((waitSeconds + 1) * 1000)
    response = await submitChurchCreate(page)
  }

  expect(response.ok(), `create church POST answered ${response.status()}`).toBeTruthy()

  return { name, address }
}

for (const viewport of VIEWPORTS) {
  test.describe(`Accessibility ${viewport.name}`, () => {
    test.use({ viewport: { width: viewport.width, height: viewport.height } })

    test('church create confirmation, search surfaces, and dashboard are accessible', async ({ page }) => {
      // A throttled create waits out the advertised Retry-After, so the default
      // 60s budget is too short for the load-dependent retry path.
      test.setTimeout(180_000)
      await loginAsSuperAdmin(page)
      await page.goto('/churches')
      await expect(page.getByRole('heading', { name: /churches/i }).first()).toBeVisible()
      await expectNoHorizontalOverflow(page)

      // US1 - confirmation toast plus the persistent created-church highlight.
      // Two live regions announce the same church (the toast and the persistent
      // highlight banner), so scope the assertion to the highlight status.
      const { name } = await createChurch(page)
      await expect(page.getByRole('status').filter({ hasText: /highlighted/i })).toContainText(name)
      await expect(page.getByText(new RegExp(`"${name}" created successfully`, 'i'))).toBeVisible()

      const createdCard = page.locator('.church-card', { hasText: name }).first()
      await expect(createdCard).toBeVisible()
      await expect(createdCard).toHaveClass(/church-card--highlight/)
      await expectNoA11yViolations(page, { include: ['.page', '.church-card--highlight'] })
      await expectEveryControlHasFocusIndicator(page, '.page-header')
      await expectNoHorizontalOverflow(page)

      // US2 - top-of-page suggestions expose combobox/listbox/option semantics.
      const combobox = page.getByRole('combobox', { name: SEARCH_LABEL }).first()
      await expect(combobox).toBeVisible()
      await expect(combobox).toHaveAttribute('aria-autocomplete', 'list')
      await expectVisibleFocus(combobox)

      // Indexing is asynchronous; wait for the created church before searching it.
      await waitForChurchInGlobalSearch(page, name)
      await combobox.fill(name)
      await expect(combobox).toHaveAttribute('aria-expanded', 'true')

      const panel = page.getByRole('listbox', { name: SEARCH_LABEL })
      await expect(panel).toBeVisible()
      // The panel inherits the width of the search container (`left-0 right-0`),
      // so a header that squeezes the search to a sliver leaves a technically
      // "visible" but unusable panel. Assert a real box at every viewport.
      const panelBox = await panel.boundingBox()
      expect(panelBox?.width ?? 0, 'search panel must keep a usable width').toBeGreaterThan(96)
      await expectNoA11yViolations(page, { include: ['.global-search'] })

      const options = panel.getByRole('option')
      if ((await options.count()) > 0) {
        await combobox.press('ArrowDown')
        await expect(combobox).toHaveAttribute('aria-activedescendant', /global-search-option-0/)
        await expect(options.first()).toHaveAttribute('aria-selected', 'true')
        await expectVisibleFocus(combobox)
      }

      // Enter submits the typed query to the full results page.
      await combobox.press('Escape')
      await combobox.press('Enter')
      await expect(page).toHaveURL(new RegExp(`/search\\?q=${encodeURIComponent(name)}`))
      await expect(page.getByRole('heading', { name: /view all results/i })).toBeVisible()

      const resultButtons = page.getByRole('button', { name: /^open /i })
      const noResults = page.getByText(/no results for/i)
      // Results load asynchronously; wait for either terminal state before
      // asserting the page is not a silent no-op.
      await expect(resultButtons.first().or(noResults.first())).toBeVisible()
      expect((await resultButtons.count()) + (await noResults.count())).toBeGreaterThan(0)

      await expectNoA11yViolations(page, { include: ['.page'] })
      await expectEveryControlHasFocusIndicator(page, '.page')
      await expectNoHorizontalOverflow(page)

      // US3 - counters are readable and unavailable counters never read as 0.
      await page.goto('/dashboard')
      await expect(page.getByRole('heading', { name: /welcome,/i })).toBeVisible()
      await expectNoHorizontalOverflow(page)

      const values = page.locator('.stat-card-value')
      await expect(values).toHaveCount(5)
      for (let index = 0; index < (await values.count()); index += 1) {
        await expect(values.nth(index)).not.toBeEmpty()
      }

      const unavailable = page.locator('.stat-card-unavailable')
      for (let index = 0; index < (await unavailable.count()); index += 1) {
        const marker = unavailable.nth(index)
        await expect(marker).not.toHaveText(/^\s*0\s*$/)
        await expect(marker).toHaveAttribute('data-status', /^(UNAVAILABLE|TIMEOUT|ERROR|DEGRADED)$/)
      }

      await expectNoA11yViolations(page, { include: ['.stats-row'] })
      await expectNoHorizontalOverflow(page)
    })
  })
}
