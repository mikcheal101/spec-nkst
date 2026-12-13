import { expect, test, type Page } from '@playwright/test'
import { loginAsSuperAdmin } from '../tests/helpers/auth'
import { runViewportMatrix, type MatrixViewport } from './helpers/viewport-matrix'

/**
 * T033 — US3 church-detail polish spec (contracts/screen-layout.md §2).
 *
 * Covers /churches/:id with and without a parent across the 1920/768/375
 * viewport matrix: parent/identity metadata renders as distinct label-value
 * units with flex/grid gap separation (name and code never concatenate),
 * detail tables span the full container width with balanced columns and
 * aligned headers/cells, and empty/loading states render in-frame.
 * Pagination/action hooks (.st-page-btn, aria labels) stay intact.
 *
 * Run (fixtures are written by `npm run prepare:e2e` into the gitignored
 * src/web/.env.e2e and loaded by playwright.config.ts):
 *   npx playwright test e2e/ui-polish-church-detail.spec.ts --project=chromium
 */

function requiredFixture(name: string): string {
  const value = process.env[name]
  if (!value || !value.trim()) {
    throw new Error(
      `Missing ${name}. Run "npm run prepare:e2e" from src/web to provision deterministic fixtures.`,
    )
  }
  return value
}

/** Church WITH a parent (metadata-separation case) and WITHOUT (placeholder case). */
const WITH_PARENT_ID = () => requiredFixture('E2E_PARENT_CHURCH_ID')
const WITHOUT_PARENT_ID = () => requiredFixture('E2E_ROOT_CHURCH_ID')

async function assertMetadataSeparation(pageText: string, viewport: MatrixViewport, page: Page): Promise<void> {
  void pageText
  const items = page.locator('.cd-page .cd-hero-meta-item')
  await expect(items.first()).toBeVisible()
  const count = await items.count()
  expect(count).toBeGreaterThan(0)
  for (let i = 0; i < count; i++) {
    const item = items.nth(i)
    const label = item.locator(':scope > .cd-hero-meta-label')
    const value = item.locator(':scope > .cd-hero-meta-value')
    await expect(label).toHaveCount(1)
    await expect(value).toHaveCount(1)
    // Label and value must be distinct units: the value never contains the label text.
    const labelText = (await label.textContent())?.trim() ?? ''
    const valueText = (await value.textContent())?.trim() ?? ''
    expect(valueText, `metadata value concatenates its label at ${viewport.width}px`).not.toContain(labelText)
    // Flex/grid gap separation between label and value (never margin-only stacking).
    const gap = await item.evaluate((el) => {
      const style = window.getComputedStyle(el)
      if (style.display !== 'flex' && style.display !== 'grid') return 0
      return Math.max(Number.parseFloat(style.rowGap || '0'), Number.parseFloat(style.gap || '0'))
    })
    expect(gap, `metadata item "${labelText}" has no gap separation at ${viewport.width}px`).toBeGreaterThan(0)
  }
}

async function assertFullWidthTables(page: Page, viewport: MatrixViewport): Promise<void> {
  const tables = page.locator('.cd-page table.st-grid')
  const count = await tables.count()
  expect(count).toBeGreaterThan(0)
  for (let i = 0; i < count; i++) {
    const table = tables.nth(i)
    const box = await table.evaluate((el: HTMLElement) => {
      const style = window.getComputedStyle(el)
      const parent = el.parentElement!
      const parentStyle = window.getComputedStyle(parent)
      const padLeft = Number.parseFloat(parentStyle.paddingLeft || '0')
      const padRight = Number.parseFloat(parentStyle.paddingRight || '0')
      return {
        width: (el as HTMLElement).getBoundingClientRect().width,
        parentContentWidth: parent.clientWidth - padLeft - padRight,
        tableLayout: style.tableLayout,
        overflowX: style.overflowX,
      }
    })
    expect(box.tableLayout, `detail table ${i} columns are not balanced at ${viewport.width}px`).toBe('fixed')
    expect(
      Math.abs(box.width - box.parentContentWidth),
      `detail table ${i} does not span full container width at ${viewport.width}px`,
    ).toBeLessThanOrEqual(2)
  }
  // Headers stay aligned with cells in every table.
  const misaligned = await page.locator('.cd-page table.st-grid').evaluateAll((grids: Element[]) => {
    const bad: string[] = []
    grids.forEach((grid, gi) => {
      const headers = Array.from(grid.querySelectorAll('thead th'))
      const firstRow = grid.querySelector('tbody tr')
      const cells = firstRow ? Array.from(firstRow.querySelectorAll('td, th')) : []
      if (cells.length === headers.length && headers.length > 0) {
        headers.forEach((th, ci) => {
          const thAlign = window.getComputedStyle(th as HTMLElement).textAlign
          const tdAlign = window.getComputedStyle(cells[ci] as HTMLElement).textAlign
          if (thAlign !== tdAlign) bad.push(`table ${gi} column ${ci}: th=${thAlign} td=${tdAlign}`)
        })
      }
    })
    return bad
  })
  expect(misaligned, `misaligned header/cell columns at ${viewport.width}px`).toEqual([])
}

async function assertFramesIntact(page: Page, viewport: MatrixViewport): Promise<void> {
  // Empty/loading states render inside their card frame: every card body that
  // shows an empty message or a status keeps headers/tables in-frame.
  const cards = page.locator('.cd-page .cd-card')
  await expect(cards.first()).toBeVisible()
  const cardCount = await cards.count()
  for (let i = 0; i < cardCount; i++) {
    const overflow = await cards.nth(i).evaluate((el: HTMLElement) => ({
      scrollWidth: el.scrollWidth,
      clientWidth: el.clientWidth,
    }))
    expect(
      overflow.scrollWidth,
      `detail card ${i} overflows its frame at ${viewport.width}px`,
    ).toBeLessThanOrEqual(overflow.clientWidth + 1)
  }
  // Pagination/action hooks survive the polish pass.
  await expect(page.locator('.cd-page .st-page-btn').first()).toBeAttached()
}

for (const variant of [
  { name: 'with-parent', id: WITH_PARENT_ID },
  { name: 'without-parent', id: WITHOUT_PARENT_ID },
] as const) {
  test(`church detail ${variant.name} metadata gaps + full-width tables @matrix`, async ({ page }) => {
    await loginAsSuperAdmin(page)
    await page.goto(`/churches/${variant.id()}`)
    await expect(page.locator('.cd-page')).toBeVisible({ timeout: 15000 })
    await runViewportMatrix(page, '.cd-page', async (viewport) => {
      await assertMetadataSeparation(variant.name, viewport, page)
      await assertFullWidthTables(page, viewport)
      await assertFramesIntact(page, viewport)
    })
  })
}

async function assertAdminWidthMatch(page: Page, viewport: MatrixViewport): Promise<void> {
  // Contract: admin card width equals summary content width within 1 px.
  const widths = await page.locator('.cd-page').evaluate((root) => {
    const summary = root.querySelector('.cd-summary') as HTMLElement | null
    const admin = root.querySelector('.cd-admin-card') as HTMLElement | null
    if (!summary || !admin) return null
    return { summary: summary.getBoundingClientRect().width, admin: admin.getBoundingClientRect().width }
  })
  expect(widths, `admin card or summary block is missing at ${viewport.width}px`).not.toBeNull()
  expect(
    Math.abs(widths!.admin - widths!.summary),
    `admin card width differs from summary content width at ${viewport.width}px`,
  ).toBeLessThanOrEqual(1)
}

async function assertAdminScrollsAtMobile(page: Page, viewport: MatrixViewport): Promise<void> {
  if (viewport.width > 600) return
  const wrap = page.locator('.cd-admin-card .cd-admin-scroll')
  await expect(wrap).toBeAttached()
  const state = await wrap.evaluate((el) => ({
    overflowX: window.getComputedStyle(el).overflowX,
  }))
  expect(
    state.overflowX === 'auto' || state.overflowX === 'scroll',
    `admin table wrapper does not scroll at ${viewport.width}px`,
  ).toBe(true)
}

test('church detail sidebar glow plus admin width match @matrix', async ({ page }) => {
  await loginAsSuperAdmin(page)
  await page.goto(`/churches/${WITH_PARENT_ID()}`)
  await expect(page.locator('.cd-page')).toBeVisible({ timeout: 15000 })
  await runViewportMatrix(page, '.cd-page', async (viewport) => {
    await assertAdminWidthMatch(page, viewport)
    await assertAdminScrollsAtMobile(page, viewport)
    await assertFramesIntact(page, viewport)
  })
  // Sidebar links carry the glow treatment with no underline.
  const links = page.locator('#app-sidebar a.sidebar-item')
  expect(await links.count()).toBeGreaterThan(0)
  const glow = await links.evaluateAll((items) =>
    items.map((item) => ({
      glow: item.classList.contains('sidebar-glow'),
      plain: item.classList.contains('no-underline'),
      deco: window.getComputedStyle(item as HTMLElement).textDecorationLine,
    })),
  )
  for (const entry of glow) {
    expect(entry.glow, 'sidebar link misses the glow class').toBe(true)
    expect(entry.plain, 'sidebar link misses the no-underline class').toBe(true)
    expect(entry.deco, 'sidebar link shows an underline').not.toContain('underline')
  }
  // Desktop shows the sidebar; the phone tier shows the bottom bar.
  await page.setViewportSize({ width: 1920, height: 1080 })
  await expect(page.locator('#app-sidebar')).toBeVisible()
  await page.setViewportSize({ width: 375, height: 667 })
  await expect(page.locator('[data-testid="bottom-bar"]')).toBeVisible()
})
