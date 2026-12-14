import { expect, test } from '@playwright/test'
import {
  expectNoA11yViolations,
  expectNoHorizontalOverflow,
  expectVisibleFocus,
} from './helpers/axe'
import {
  VIEWPORTS,
  authenticate,
  baptismToggle,
  expectNoClippedBaptismText,
  expectSingleToggle,
  mockBackend,
  openAddMemberDialog,
} from './helpers/baptism-helpers'

// T050 [US5] — Playwright Baptism control journey at 375px width.
// Spec refs: US5 (Baptism section shows exactly one toggle switch with clean
// alignment, 44px touch target, zero clipping, AA contrast, zero raw emojis
// at 375px and above). Independent test: open the add-member form at
// 375px/768px/desktop (expect one toggle, clean alignment); operate by
// pointer, touch, keyboard (expect reliable toggling, no clipped text);
// measure target and contrast (expect 44px minimum, AA pass, zero emojis).
// Auth and data are deterministic mocks via addInitScript + route
// interception (pattern from portal-denial.spec.ts and
// member-onboarding-hardening.spec.ts), so no seeded users are needed. The
// toggle is located by its accessible name (getByLabel) so the assertions
// stay role-agnostic across the T051 single-switch consolidation.
// Requires a dev server to execute; until T062 wires the CI matrix, verify
// with `npx playwright test e2e/member-baptism.spec.ts --list` plus
// `npx tsc --noEmit`.

for (const viewport of VIEWPORTS) {
  test.describe(`Baptism single toggle at ${viewport.name}`, () => {
    test.use({ viewport: { width: viewport.width, height: viewport.height } })

    test('add-member form shows exactly one toggle with clean alignment', async ({ page }) => {
      await authenticate(page)
      await mockBackend(page)
      const dialog = await openAddMemberDialog(page)

      await expectSingleToggle(dialog)

      const dialogBox = await dialog.boundingBox()
      expect(dialogBox).not.toBeNull()
      const toggle = baptismToggle(dialog)
      const toggleBox = await toggle.boundingBox()
      expect(toggleBox).not.toBeNull()
      // The toggle row sits fully inside the dialog with no bleed.
      expect(toggleBox!.x).toBeGreaterThanOrEqual(dialogBox!.x - 1)
      expect(toggleBox!.x + toggleBox!.width).toBeLessThanOrEqual(dialogBox!.x + dialogBox!.width + 1)

      await expectNoClippedBaptismText(dialog)
      await expectNoHorizontalOverflow(page)
    })
  })
}

test.describe('Baptism control operation at 375px', () => {
  test.use({ viewport: { width: 375, height: 812 } })

  test('pointer click toggles reliably with no clipped text', async ({ page }) => {
    await authenticate(page)
    await mockBackend(page)
    const dialog = await openAddMemberDialog(page)
    await expectSingleToggle(dialog)

    const toggle = baptismToggle(dialog)
    await expect(toggle).not.toBeChecked()
    await expect(dialog.getByText('Baptism Details')).toHaveCount(0)

    // Pointer operation on the switch itself: locator click issues real mouse
    // events at the button center (auto-scrolling the dialog body into view).
    // Raw row-center coordinates sit below the 375px viewport, so they never
    // reach the label and the switch stays unchecked.
    await toggle.click()
    await expect(toggle).toBeChecked()
    await expect(dialog.getByText('Baptism Details')).toBeVisible()

    await toggle.click()
    await expect(toggle).not.toBeChecked()
    await expect(dialog.getByText('Baptism Details')).toHaveCount(0)

    await expectSingleToggle(dialog)
    await expectNoClippedBaptismText(dialog)
    await expectNoHorizontalOverflow(page)
  })

  test('keyboard toggles reliably and keeps a visible focus indicator', async ({ page }) => {
    await authenticate(page)
    await mockBackend(page)
    const dialog = await openAddMemberDialog(page)
    await expectSingleToggle(dialog)

    const toggle = baptismToggle(dialog)
    await toggle.focus()
    await expectVisibleFocus(toggle)

    await page.keyboard.press('Space')
    await expect(toggle).toBeChecked()
    await expect(dialog.getByText('Baptism Details')).toBeVisible()

    await page.keyboard.press('Space')
    await expect(toggle).not.toBeChecked()
    await expect(dialog.getByText('Baptism Details')).toHaveCount(0)

    await expectSingleToggle(dialog)
    await expectNoClippedBaptismText(dialog)
    await expectNoHorizontalOverflow(page)
  })

  test('touch target is 44px minimum with AA contrast and zero emojis', async ({ page }) => {
    await authenticate(page)
    await mockBackend(page)
    const dialog = await openAddMemberDialog(page)
    await expectSingleToggle(dialog)

    // The tap target is the full toggle row, which carries the 44px minimum height.
    const row = baptismToggle(dialog).locator('xpath=ancestor::label[1]')
    const rowBox = await row.boundingBox()
    expect(rowBox).not.toBeNull()
    expect(rowBox!.width).toBeGreaterThanOrEqual(44)
    expect(rowBox!.height).toBeGreaterThanOrEqual(44)

    // Every visible dialog control keeps an accessible-size hit area.
    const undersized = await dialog.evaluate((root) => {
      const controls = Array.from(
        root.querySelectorAll('button, input, select, textarea, a[href]'),
      ).filter((element) => {
        const style = window.getComputedStyle(element as HTMLElement)
        if (style.display === 'none' || style.visibility === 'hidden') return false
        const rect = (element as HTMLElement).getBoundingClientRect()
        return rect.width > 0 && rect.height > 0
      })
      return controls
        .map((element) => {
          const rect = (element as HTMLElement).getBoundingClientRect()
          return {
            label: (element.textContent ?? element.getAttribute('aria-label') ?? '').trim().slice(0, 60),
            width: Math.round(rect.width),
            height: Math.round(rect.height),
          }
        })
        .filter((entry) => entry.width < 24 || entry.height < 24)
    })
    expect(undersized).toEqual([])

    await expectNoA11yViolations(page, { include: ['.mf-dialog'] })

    // Baptism copy uses approved icon primitives: no raw Unicode emoji.
    const dialogText = (await dialog.innerText()) ?? ''
    expect(dialogText).not.toMatch(/[\u{1F300}-\u{1FAFF}\u{2600}-\u{27BF}\u{2B00}-\u{2BFF}]/u)
    expect(dialogText).not.toContain('️')

    await expectNoHorizontalOverflow(page)
  })
})

test.describe('Baptism touch operation at 375px', () => {
  test.use({ viewport: { width: 375, height: 812 }, hasTouch: true })

  test('touch tap toggles reliably with no clipped text', async ({ page }) => {
    await authenticate(page)
    await mockBackend(page)
    const dialog = await openAddMemberDialog(page)
    await expectSingleToggle(dialog)

    const toggle = baptismToggle(dialog)
    await expect(toggle).not.toBeChecked()

    // Touch tap on the switch itself: locator tap dispatches real touch
    // events at the button center (auto-scrolling the dialog body into view).
    // Raw row-center coordinates sit below the 375px viewport, so they never
    // reach the label and the switch stays unchecked.
    await toggle.tap()
    await expect(toggle).toBeChecked()
    await expect(dialog.getByText('Baptism Details')).toBeVisible()

    await toggle.tap()
    await expect(toggle).not.toBeChecked()
    await expect(dialog.getByText('Baptism Details')).toHaveCount(0)

    await expectSingleToggle(dialog)
    await expectNoClippedBaptismText(dialog)
    await expectNoHorizontalOverflow(page)
  })
})
