import { expect, test } from '@playwright/test'
import { loginAsSuperAdmin } from '../tests/helpers/auth'

test.describe('Manage Users usability (US5)', () => {
  test('helper text explains role, status, and credential control purpose', async ({ page }) => {
    await loginAsSuperAdmin(page)
    await page.goto('/settings')
    const usersTab = page.getByRole('button', { name: /Manage Users|settings\.manageUsers/i })
    await usersTab.click()
    await expect(page.locator('body')).toContainText(/manage user roles, account status, and credential resets/i)
  })

  test('role dropdown opens, saves, and shows feedback', async ({ page }) => {
    await loginAsSuperAdmin(page)
    await page.goto('/settings')
    await page.getByRole('button', { name: /Manage Users|settings\.manageUsers/i }).click()
    const assignee = process.env.E2E_ASSIGNEE_A_USERNAME || '090000000002'
    const row = page.locator('tr', { hasText: assignee })
    const assign = row.getByLabel(/assign role to/i)
    await expect(assign).toBeVisible()
    await expect(assign).toBeEnabled()
    await assign.selectOption('PASTOR')
    await expect(page.locator('body')).toContainText(/role assigned/i)
  })

  test('disable and enable use confirm and show feedback', async ({ page }) => {
    await loginAsSuperAdmin(page)
    await page.goto('/settings')
    await page.getByRole('button', { name: /Manage Users|settings\.manageUsers/i }).click()
    const assignee = process.env.E2E_ASSIGNEE_A_USERNAME || '090000000002'
    const row = page.locator('tr', { hasText: assignee })
    const toggle = row.getByRole('button', { name: /^disable$|^enable$/i })
    await expect(toggle).toBeVisible()
    const firstLabel = (await toggle.innerText()).trim().toLowerCase()
    page.once('dialog', (dialog) => dialog.accept())
    await toggle.click()
    await expect(page.locator('body')).toContainText(firstLabel === 'disable' ? /user disabled/i : /user active/i)
    const toggleBack = row.getByRole('button', { name: firstLabel === 'disable' ? /^enable$/i : /^disable$/i })
    page.once('dialog', (dialog) => dialog.accept())
    await toggleBack.click()
    await expect(page.locator('body')).toContainText(firstLabel === 'disable' ? /user active/i : /user disabled/i)
  })

  test('reset credentials uses confirm and shows feedback', async ({ page }) => {
    await loginAsSuperAdmin(page)
    await page.goto('/settings')
    await page.getByRole('button', { name: /Manage Users|settings\.manageUsers/i }).click()
    const assignee = process.env.E2E_ASSIGNEE_A_USERNAME || '090000000002'
    const row = page.locator('tr', { hasText: assignee })
    const reset = row.getByRole('button', { name: /reset credential/i })
    await expect(reset).toBeVisible()
    await expect(reset).toBeEnabled()
    page.once('dialog', (dialog) => dialog.accept())
    await reset.click()
    await expect(page.locator('body')).toContainText(/credential reset/i)
  })

  test('zero Direct Permissions controls show on the row', async ({ page }) => {
    await loginAsSuperAdmin(page)
    await page.goto('/settings')
    await page.getByRole('button', { name: /Manage Users|settings\.manageUsers/i }).click()
    await expect(page.getByRole('button', { name: /direct permissions/i })).toHaveCount(0)
    await expect(page.locator('body')).not.toContainText(/direct permissions/i)
  })
})
