import fs from 'node:fs'
import path from 'node:path'
import { expect, test } from '@playwright/test'
import { loginAsSuperAdmin } from '../tests/helpers/auth'
import { VIEWPORT_MATRIX } from './helpers/viewport-matrix'

/**
 * T031 — locate-member spot-check script (US4 evidence).
 *
 * Script: open /members, read the first visible member name, clear the
 * search, type the first 3 characters of that name, and time how long until
 * the matching row is the visible result. Repeated once per matrix viewport
 * (1920/768/375). Results are written to
 * `test-results/locate-member-timings.json` and asserted under 15 s.
 */

interface SpotCheckTrial {
  viewport: string
  width: number
  rowsBeforeSearch: number
  probe: string
  durationMs: number
}

test.describe('members locate-member spot-check (US4)', () => {
  test('timed locate-member trials across the viewport matrix', async ({ page }) => {
    await loginAsSuperAdmin(page)
    await page.goto('/members')
    await expect(page.getByRole('heading', { name: /member/i }).first()).toBeVisible()

    const firstName = page.locator('.members-name').first()
    await expect(firstName).toBeVisible({ timeout: 15000 })
    const fullName = ((await firstName.innerText()) ?? '').trim()
    expect(fullName.length, 'seeded directory has at least one named member').toBeGreaterThan(0)
    const probe = fullName.slice(0, 3)
    const rowsBeforeSearch = await page.locator('.members-name').count()

    const search = page.getByPlaceholder('Search by name, email or phone')
    const trials: SpotCheckTrial[] = []
    for (const viewport of VIEWPORT_MATRIX) {
      await page.setViewportSize({ width: viewport.width, height: viewport.height })
      await search.fill('')
      await search.fill(probe)
      const startedAt = Date.now()
      await expect(page.locator('.members-name', { hasText: fullName }).first()).toBeVisible({
        timeout: 15000,
      })
      trials.push({
        viewport: viewport.name,
        width: viewport.width,
        rowsBeforeSearch,
        probe,
        durationMs: Date.now() - startedAt,
      })
    }

    const report = { generatedAt: new Date().toISOString(), probe, trials }
    const outPath = path.resolve(process.cwd(), 'test-results', 'locate-member-timings.json')
    fs.mkdirSync(path.dirname(outPath), { recursive: true })
    fs.writeFileSync(outPath, JSON.stringify(report, null, 2))
    console.log(`locate-member trials: ${JSON.stringify(trials)}`)

    for (const trial of trials) {
      expect(
        trial.durationMs,
        `locate-member at ${trial.viewport} took ${trial.durationMs} ms`,
      ).toBeLessThan(15000)
    }
  })
})
