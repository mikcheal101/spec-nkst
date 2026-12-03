import { execFileSync } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import { expect, test, type Page } from '@playwright/test'
import { loginAsSuperAdmin } from '../tests/helpers/auth'

/**
 * T142 / SC-001 + SC-002 — the authorization-scoped church selector at the
 * declared 25-church scale, exercised through the real add-member dialog.
 *
 * The fixture is seeded through the public API (idempotently) so this spec can
 * run against the compose stack after `npm run prepare:e2e`. Every fixture name
 * contains `SCALE`, which produces 25 matches at the selector's 20-item page
 * size. `SCALE REGION TWO` sorts last, so it is only reachable after advancing
 * exactly one page.
 */

const SEARCH_TERM = 'scale'
const TARGET_CHURCH = 'SCALE REGION TWO'
const MAX_INTERACTIONS = 3
const MAX_SELECTION_MS = 10_000
const REPORT_PATH = path.resolve(process.cwd(), 'test-results', 'church-selector-timing.json')

interface SelectorTimingReport {
  generatedAt: string
  searchTerm: string
  targetChurch: string
  totalElements: number
  pageSize: number
  interactions: number
  durationMs: number
  thresholds: { maxInteractions: number; maxDurationMs: number }
  passed: boolean
}

function writeReport(report: SelectorTimingReport) {
  fs.mkdirSync(path.dirname(REPORT_PATH), { recursive: true })
  fs.writeFileSync(REPORT_PATH, `${JSON.stringify(report, null, 2)}\n`)
}

async function openAddMemberDialog(page: Page) {
  await page.goto('/members')
  const addMember = page.getByRole('button', { name: /add member/i })
  await expect(addMember).toBeVisible()
  await addMember.click()
  const dialog = page.getByRole('dialog', { name: /add member/i })
  await expect(dialog).toBeVisible()
  return dialog
}

function parseAuthorizedTotal(text: string | null): number {
  const match = (text ?? '').match(/(\d+)\s+authorized churches/i)
  return match ? Number(match[1]) : 0
}

test.describe('T142 church selector at 25-church scale', () => {
  test.setTimeout(180_000)

  test.beforeAll(() => {
    // Idempotent: creates only the missing fixture rows and never rewrites an
    // existing hierarchy. Credentials/endpoints come from .env.e2e or the env.
    execFileSync(process.execPath, [path.resolve(process.cwd(), 'scripts', 'seed-churches-25.mjs')], {
      stdio: 'inherit',
      env: process.env,
    })
  })

  test('selects a church only reachable after paging in <=3 interactions and <10s', async ({ page }) => {
    await loginAsSuperAdmin(page)
    const dialog = await openAddMemberDialog(page)

    const churchInput = dialog.getByRole('combobox', { name: /church/i })
    await churchInput.focus()
    await expect(churchInput).toHaveAttribute('aria-expanded', 'true')

    // Keystrokes compose the search term and are not counted as interactions.
    // The scoped request only leaves after the debounce; waiting for that exact
    // response prevents the initial empty-search page from satisfying the
    // assertions below and then being replaced mid-test.
    const scopedSearch = page.waitForResponse((response) => {
      if (response.request().method() !== 'GET' || response.status() !== 200) return false
      const url = new URL(response.url())
      return (
        url.pathname.endsWith('/api/v1/churches') &&
        url.searchParams.get('search') === SEARCH_TERM &&
        url.searchParams.get('page') === '0'
      )
    })
    await churchInput.fill(SEARCH_TERM)

    // The 10s budget starts after typing and includes the debounce, the search
    // request, paging, and the selection.
    const startedAt = Date.now()
    let interactions = 0

    const listbox = dialog.getByRole('listbox', { name: /authorized church results/i })
    const options = listbox.getByRole('option')
    const targetOption = listbox.getByRole('option', { name: new RegExp(`^${TARGET_CHURCH}\\b`, 'i') })
    const loadMore = listbox.getByRole('button', { name: /load more churches/i })

    await scopedSearch

    const totalLabel = listbox.getByText(/\d+ authorized churches/i).first()
    await expect(totalLabel).toBeVisible()
    await expect
      .poll(
        async () => parseAuthorizedTotal(await totalLabel.textContent()),
        { timeout: 15_000, message: 'wait for the debounced scoped search to resolve' },
      )
      .toBeGreaterThan(20)
    const totalElements = parseAuthorizedTotal(await totalLabel.textContent())
    expect(totalElements, 'the fixture must span more than one 20-item page').toBeGreaterThan(20)
    expect(totalElements).toBeLessThanOrEqual(25)

    // First page is capped at the selector page size and does not contain the
    // alphabetically last fixture church.
    await expect.poll(() => options.count(), { timeout: 15_000 }).toBe(20)
    await expect(targetOption).toHaveCount(0)
    await expect(loadMore).toBeVisible()

    // Committed action 1: advance exactly one page.
    await loadMore.click()
    interactions += 1

    // The target must now be selectable without another page advance.
    await expect(targetOption).toBeVisible({ timeout: 10_000 })

    // Committed action 2: select the target church.
    await targetOption.click()
    interactions += 1

    // The selected church is rendered in a chip outside the result list, so the
    // repeated parent-name labels inside the list cannot satisfy this assertion.
    const selectedChip = dialog.getByLabel(/selected church/i)
    await expect(
      selectedChip,
      'the selected church must render outside the result list',
    ).toContainText(TARGET_CHURCH)

    const durationMs = Date.now() - startedAt
    const passed = interactions <= MAX_INTERACTIONS && durationMs < MAX_SELECTION_MS

    writeReport({
      generatedAt: new Date().toISOString(),
      searchTerm: SEARCH_TERM,
      targetChurch: TARGET_CHURCH,
      totalElements,
      pageSize: 20,
      interactions,
      durationMs,
      thresholds: { maxInteractions: MAX_INTERACTIONS, maxDurationMs: MAX_SELECTION_MS },
      passed,
    })

    expect(interactions, 'opening is implicit on typing; only page advance + selection are committed actions')
      .toBeLessThanOrEqual(MAX_INTERACTIONS)
    expect(durationMs, 'locate and select must complete in under 10 seconds').toBeLessThan(
      MAX_SELECTION_MS,
    )
    expect(passed).toBe(true)
  })
})
