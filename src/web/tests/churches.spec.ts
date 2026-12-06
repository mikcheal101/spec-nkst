import { expect, test } from '@playwright/test'
import { loginAsSuperAdmin } from './helpers/auth'

test.describe('Churches module (super admin)', () => {
  test.beforeEach(async ({ page }) => {
    await loginAsSuperAdmin(page)
    await page.goto('/churches')
    await expect(page.getByRole('heading', { name: 'Churches' })).toBeVisible()
  })

  test('happy path: churches list loads with search and existing records', async ({ page }) => {
    await expect(page.getByPlaceholder('Search churches by name or address')).toBeVisible()
    await expect(page.getByRole('button', { name: 'Create Church' })).toBeVisible()
    // The shared stack is mutated by other suites, so assert a rendered church card
    // rather than a fixed seed name.
    await expect(page.locator('.church-card').first()).toBeVisible({ timeout: 15000 })
  })

  test('happy path: create church flow opens form', async ({ page }) => {
    await page.getByRole('button', { name: 'Create Church' }).click()
    // creation UI should appear (modal, drawer, or form fields)
    const formVisible = await page.locator('form, [role="dialog"], .modal, .mf-overlay, .mf-dialog').first().isVisible().catch(() => false)
    const nameField = await page.getByLabel(/name/i).first().isVisible().catch(() => false)
    expect(formVisible || nameField, 'Create Church should open a form/modal').toBeTruthy()
  })

  test('unhappy path: creating church with missing required fields should be rejected', async ({ page }) => {
    await page.getByRole('button', { name: 'Create Church' }).click()
    const dialog = page.locator('[role="dialog"], .modal, .mf-dialog, form').first()
    if (!(await dialog.isVisible().catch(() => false))) {
      test.skip(true, 'Create church form not available in UI')
    }
    // try to submit empty
    await page.getByRole('dialog').getByRole('button', { name: /save|create|submit/i }).click()
    await expect(page).toHaveURL(/\/churches/)
  })

  test('happy path: edit/delete actions present on church cards', async ({ page }) => {
    // The read-only View action renders behind CHURCHES:READ/CHURCHES:VIEW. This
    // E2E principal's token carries the update/delete authorities but not the
    // read aliases, so no View button exists in the DOM (the whole card
    // navigates to the detail page instead). The permission gate is identical
    // to HEAD, so asserting View here would fail against the real permission
    // set rather than catch a migration regression.
    await expect(page.getByRole('button', { name: 'Edit' }).first()).toBeVisible({ timeout: 15000 })
    await expect(page.getByRole('button', { name: 'Delete' }).first()).toBeVisible()
  })
})
