import { expect, test } from '@playwright/test'
import { loginAsSuperAdmin } from '../tests/helpers/auth'
import {
  contrastRatioOfColors,
  parseCssColor,
  readButtonColors,
  WCAG_AA_NORMAL_TEXT_RATIO,
} from './helpers/button-contrast'
import {
  VIEWPORT_MATRIX,
  expectNoClippedControls,
  expectNoHorizontalPageOverflow,
} from './helpers/viewport-matrix'

/**
 * T028 — US4 Playwright spec (contracts/screen-layout.md §3).
 *
 * /members is calm and scannable: generous padding, clear name hierarchy,
 * structured filter/action toolbar, balanced columns; table on ≥768px and
 * stacked cards below 768px with zero horizontal overflow at 1920/768/375px.
 */

test.describe('members directory polish (US4)', () => {
  test.beforeEach(async ({ page }) => {
    await loginAsSuperAdmin(page)
    await page.goto('/members')
    await expect(page).toHaveURL(/\/members/)
    await expect(page.getByRole('heading', { name: /member/i }).first()).toBeVisible()
  })

  test('table on tablet/desktop, stacked cards on mobile, zero overflow at every width', async ({
    page,
  }) => {
    for (const viewport of VIEWPORT_MATRIX) {
      await page.setViewportSize({ width: viewport.width, height: viewport.height })
      // Let the members query settle before asserting the layout adaptation.
      await page.waitForLoadState('networkidle')

      const tableWrap = page.locator('.members-table-wrap')
      const cards = page.locator('.members-cards')
      // The directory renders exactly one region: stacked cards below 768px,
      // the table on tablet/desktop. An empty directory shows neither.
      const hasRows = (await page.locator('.members-name').count()) > 0
      if (viewport.width < 768) {
        await expect(tableWrap, `table absent at ${viewport.width}px`).toBeHidden()
        if (hasRows) await expect(cards, `stacked cards visible at ${viewport.width}px`).toBeVisible()
      } else {
        await expect(cards, `cards absent at ${viewport.width}px`).toBeHidden()
        if (hasRows) {
          await expect(tableWrap, `table visible at ${viewport.width}px`).toBeVisible()
        }
      }

      await expectNoHorizontalPageOverflow(page)
      await expectNoClippedControls(page, '.members-page')
    }
  })

  test('toolbar is structured and rows keep hierarchy across empty and populated states', async ({
    page,
  }) => {
    const toolbar = page.getByRole('toolbar', { name: /member filters and actions/i })
    await expect(toolbar).toBeVisible()
    await expect(toolbar.locator('.members-filter-group')).toBeVisible()
    await expect(toolbar.locator('.members-sort-group')).toBeVisible()

    // Forced-empty state: an impossible search must keep the toolbar framed
    // with an in-frame empty status and no overflow at mobile width.
    await page.setViewportSize({ width: 375, height: 667 })
    await page.getByPlaceholder('Search by name, email or phone').fill('zzz-no-such-member')
    await expect(page.getByRole('status').first()).toBeVisible()
    await expectNoHorizontalPageOverflow(page)

    // Populated state: restore rows and confirm name/secondary hierarchy.
    await page.getByPlaceholder('Search by name, email or phone').fill('')
    const name = page.locator('.members-name').first()
    if ((await name.count()) > 0) {
      await expect(name).toBeVisible()
      const nameSize = await name.evaluate(
        (element) => parseFloat(getComputedStyle(element).fontSize),
      )
      const meta = page.locator('.members-meta').first()
      if ((await meta.count()) > 0) {
        const metaSize = await meta.evaluate(
          (element) => parseFloat(getComputedStyle(element).fontSize),
        )
        expect(nameSize).toBeGreaterThan(metaSize)
      }
    }
    await expectNoHorizontalPageOverflow(page)
  })

  test('active pagination button resolves to the accent token (T014)', async ({ page }) => {
    await expect(page.locator('.members-name').first()).toBeVisible()
    await expect(page.locator('.pagination')).toBeVisible()
    const active = page.locator('.pagination .btn-primary').first()
    if ((await active.count()) === 0) test.skip(true, 'directory has no active pager')
    await expect(active).toBeVisible()

    // T014: the legacy `.btn-primary` path must resolve to the identical accent
    // token the verified Pastors/Elders/Deacons pagers use (bg-accent fill +
    // on-accent foreground). The token's absolute color value is US1's
    // jurisdiction (T012/T019); here we assert token alignment + AA contrast.
    const tokens = await page.evaluate(() => {
      const root = getComputedStyle(document.documentElement)
      return {
        accent: root.getPropertyValue('--color-accent').trim(),
        onAccent: root.getPropertyValue('--color-on-accent').trim(),
      }
    })
    const colors = await readButtonColors(active)
    const background = parseCssColor(colors.background)
    const expectedBackground = parseCssColor(tokens.accent)
    expect(
      [background.r, background.g, background.b],
      `active pager background ${colors.background} does not resolve to the accent token ${tokens.accent}`,
    ).toEqual([expectedBackground.r, expectedBackground.g, expectedBackground.b])
    const foreground = parseCssColor(colors.foreground)
    const expectedForeground = parseCssColor(tokens.onAccent)
    expect(
      [foreground.r, foreground.g, foreground.b],
      `active pager foreground ${colors.foreground} does not resolve to the on-accent token ${tokens.onAccent}`,
    ).toEqual([expectedForeground.r, expectedForeground.g, expectedForeground.b])
    const ratio = contrastRatioOfColors(colors.foreground, colors.background)
    expect(
      ratio,
      `active pager contrast ${ratio.toFixed(2)}:1 is below WCAG AA ${WCAG_AA_NORMAL_TEXT_RATIO}:1`,
    ).toBeGreaterThanOrEqual(WCAG_AA_NORMAL_TEXT_RATIO)
  })
})
