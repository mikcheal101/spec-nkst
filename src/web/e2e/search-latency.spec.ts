import fs from 'node:fs'
import path from 'node:path'
import { expect, test, type Page } from '@playwright/test'
import { loginAsSuperAdmin } from '../tests/helpers/auth'

/**
 * T118 - user-visible SC-003 latency evidence.
 *
 * Every corpus query is submitted through the real top-of-page combobox and
 * observed until suggestions (or an explicit no-results/error panel) render,
 * then submitted to `/search` and observed again until results or an explicit
 * no-results state render. Silent no-ops are failures. The first two queries
 * are documented warm-up runs and excluded from the denominator.
 */

const SEARCH_LABEL = /search churches and people/i
const SLA_MS = 2000
const WARM_UP_QUERIES = 2

type CorpusKind =
  | 'matching'
  | 'no-results'
  | 'multi-type'
  | 'multi-page'
  | 'unicode'
  | 'punctuation'

interface CorpusQuery {
  q: string
  kind: CorpusKind
}

const CORPUS: CorpusQuery[] = [
  // warm-up (excluded from the denominator)
  { q: 'church', kind: 'multi-page' },
  { q: 'grace', kind: 'matching' },

  { q: 'hope', kind: 'matching' },
  { q: 'centre', kind: 'matching' },
  { q: 'st', kind: 'matching' },
  { q: 'admin', kind: 'matching' },
  { q: 'member', kind: 'matching' },
  { q: 'pastor', kind: 'matching' },
  { q: 'deacon', kind: 'matching' },
  { q: 'elder', kind: 'matching' },
  { q: 'announcement', kind: 'matching' },

  { q: 'ch', kind: 'multi-type' },
  { q: 'ma', kind: 'multi-type' },
  { q: 'jo', kind: 'multi-type' },
  { q: 'te', kind: 'multi-type' },
  { q: 'pr', kind: 'multi-type' },
  { q: 'an', kind: 'multi-type' },
  { q: 'church', kind: 'multi-page' },

  { q: 'zzz-no-such-1', kind: 'no-results' },
  { q: 'qqqzzz', kind: 'no-results' },
  { q: 'not-a-real-church-xyz', kind: 'no-results' },
  { q: '~~~', kind: 'no-results' },
  { q: '0000000000', kind: 'no-results' },
  { q: 'nonexistentplace', kind: 'no-results' },

  { q: 'café', kind: 'unicode' },
  { q: 'naïve', kind: 'unicode' },
  { q: 'ΩΩ', kind: 'unicode' },
  { q: '東京', kind: 'unicode' },
  { q: '🙂🙂', kind: 'unicode' },
  { q: 'münchen', kind: 'unicode' },

  { q: "o'brien", kind: 'punctuation' },
  { q: 'st. mary', kind: 'punctuation' },
  { q: 'a-b', kind: 'punctuation' },
  { q: '50%', kind: 'punctuation' },
  { q: '"quoted"', kind: 'punctuation' },
  { q: 'a&b', kind: 'punctuation' },
  { q: '(paren)', kind: 'punctuation' },
]

type SuggestionOutcome = 'suggestions' | 'no-results' | 'error' | 'none'
type ResultOutcome = 'results' | 'no-results' | 'error' | 'none'

interface QueryMeasurement {
  query: string
  kind: CorpusKind
  warmUp: boolean
  suggestionMs: number
  suggestionOutcome: SuggestionOutcome
  resultMs: number
  resultOutcome: ResultOutcome
  paginationMs?: number
  paginationAvailable?: boolean
  error?: string
}

function percentile(values: number[], fraction: number): number {
  if (values.length === 0) return 0
  const sorted = [...values].sort((a, b) => a - b)
  return sorted[Math.min(sorted.length - 1, Math.ceil(fraction * sorted.length) - 1)]
}

async function waitForSuggestion(page: Page) {
  // The listbox only owns option/group children (axe requirement), so the
  // no-results text renders in the surrounding panel, not inside the listbox.
  const panel = page.locator('.global-search-panel').first()
  const option = page.getByRole('listbox', { name: SEARCH_LABEL }).getByRole('option').first()
  const noResults = panel.getByText(/No results for/i).first()
  const error = panel.getByRole('alert').first()

  await expect
    .poll(
      async () =>
        (await option.isVisible()) || (await noResults.isVisible()) || (await error.isVisible()),
      { timeout: 5000, message: 'search suggestions never rendered a result or no-results state' },
    )
    .toBe(true)

  if (await error.isVisible()) return 'error' as const
  if (await option.isVisible()) return 'suggestions' as const
  if (await noResults.isVisible()) return 'no-results' as const
  return 'none' as const
}

async function waitForResults(page: Page) {
  const surface = page.locator('.page')
  const result = surface.getByRole('button', { name: /^open /i }).first()
  const noResults = surface.getByText(/No results for/i).first()
  const error = surface.getByRole('alert').first()

  await expect
    .poll(
      async () =>
        (await result.isVisible()) || (await noResults.isVisible()) || (await error.isVisible()),
      { timeout: 5000, message: 'search results page never rendered a result or no-results state' },
    )
    .toBe(true)

  if (await error.isVisible()) return 'error' as const
  if (await result.isVisible()) return 'results' as const
  if (await noResults.isVisible()) return 'no-results' as const
  return 'none' as const
}

test('SC-003: 95% of corpus queries render suggestions and results within 2 seconds', async ({ page }, testInfo) => {
  test.setTimeout(240_000)
  await loginAsSuperAdmin(page)

  const measurements: QueryMeasurement[] = []

  for (let index = 0; index < CORPUS.length; index += 1) {
    const item = CORPUS[index]
    const warmUp = index < WARM_UP_QUERIES
    const measurement: QueryMeasurement = {
      query: item.q,
      kind: item.kind,
      warmUp,
      suggestionMs: 0,
      suggestionOutcome: 'none',
      resultMs: 0,
      resultOutcome: 'none',
    }

    try {
      await page.goto('/dashboard')
      const combobox = page.getByRole('combobox', { name: SEARCH_LABEL }).first()
      await expect(combobox).toBeVisible()
      await combobox.fill('')

      const suggestionStart = Date.now()
      await combobox.fill(item.q)
      measurement.suggestionOutcome = await waitForSuggestion(page)
      measurement.suggestionMs = Date.now() - suggestionStart

      const resultStart = Date.now()
      await combobox.press('Enter')
      await page.waitForURL(
        (url) => url.pathname === '/search' && url.searchParams.get('q') === item.q,
        { timeout: 5000 },
      )
      measurement.resultOutcome = await waitForResults(page)
      measurement.resultMs = Date.now() - resultStart

      if (item.kind === 'multi-page') {
        const next = page.locator('.pagination button').last()
        const available = (await next.count()) > 0 && (await next.isEnabled())
        measurement.paginationAvailable = available
        if (available) {
          const paginationStart = Date.now()
          await next.click()
          await expect
            .poll(async () => page.locator('.pagination span').first().textContent(), { timeout: 5000 })
            .toBe('2')
          measurement.paginationMs = Date.now() - paginationStart
        }
      }
    } catch (error) {
      measurement.error = error instanceof Error ? error.message : String(error)
    }

    measurements.push(measurement)
  }

  const measured = measurements.filter((entry) => !entry.warmUp)
  const suggestionPasses = measured.filter(
    (entry) =>
      (entry.suggestionOutcome === 'suggestions' || entry.suggestionOutcome === 'no-results') &&
      entry.suggestionMs <= SLA_MS,
  )
  const resultPasses = measured.filter(
    (entry) =>
      (entry.resultOutcome === 'results' || entry.resultOutcome === 'no-results') &&
      entry.resultMs <= SLA_MS,
  )

  const suggestionRate = measured.length === 0 ? 1 : suggestionPasses.length / measured.length
  const resultRate = measured.length === 0 ? 1 : resultPasses.length / measured.length
  const silentNoOps = measured.filter(
    (entry) =>
      entry.suggestionOutcome === 'none' ||
      entry.resultOutcome === 'none' ||
      entry.suggestionOutcome === 'error' ||
      entry.resultOutcome === 'error',
  )

  const summary = {
    browser: testInfo.project.name,
    generatedAt: new Date().toISOString(),
    slaMs: SLA_MS,
    corpusSize: CORPUS.length,
    measuredQueries: measured.length,
    warmUpQueries: WARM_UP_QUERIES,
    suggestion: {
      passRate: suggestionRate,
      p50Ms: percentile(measured.map((entry) => entry.suggestionMs), 0.5),
      p95Ms: percentile(measured.map((entry) => entry.suggestionMs), 0.95),
    },
    result: {
      passRate: resultRate,
      p50Ms: percentile(measured.map((entry) => entry.resultMs), 0.5),
      p95Ms: percentile(measured.map((entry) => entry.resultMs), 0.95),
    },
    pagination: measured
      .filter((entry) => entry.kind === 'multi-page')
      .map((entry) => ({
        query: entry.query,
        available: entry.paginationAvailable ?? false,
        ms: entry.paginationMs,
      })),
    silentNoOps: silentNoOps.map((entry) => entry.query),
    failures: measured.filter(
      (entry) =>
        entry.suggestionMs > SLA_MS ||
        entry.resultMs > SLA_MS ||
        entry.error !== undefined ||
        entry.suggestionOutcome === 'none' ||
        entry.resultOutcome === 'none' ||
        entry.suggestionOutcome === 'error' ||
        entry.resultOutcome === 'error',
    ),
    queries: measurements,
  }

  const evidenceDir = path.resolve(process.cwd(), 'e2e/evidence')
  fs.mkdirSync(evidenceDir, { recursive: true })
  fs.writeFileSync(
    path.join(evidenceDir, `search-latency-${testInfo.project.name}.json`),
    JSON.stringify(summary, null, 2),
  )
  await testInfo.attach('search-latency-summary', {
    body: JSON.stringify(summary, null, 2),
    contentType: 'application/json',
  })

  expect(silentNoOps, 'queries that never produced a result or explicit no-results state').toEqual([])
  expect(suggestionRate, 'suggestion queries within the 2s SLA').toBeGreaterThanOrEqual(0.95)
  expect(resultRate, 'result queries within the 2s SLA').toBeGreaterThanOrEqual(0.95)
})
