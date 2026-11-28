import { expect, test, type Page } from '@playwright/test'

/**
 * T075 - Cross-stack E2E for 009 sub-church creation and admin assignment lifecycle.
 * Representative integrated environment, no network-boundary mocking.
 *
 * Run:
 *   PLAYWRIGHT_BASE_URL=http://127.0.0.1:3000 \
 *   PROFILE_E2E_USERNAME=<admin> PROFILE_E2E_PASSWORD=<pass> \
 *   npx playwright test e2e/church-hierarchy-admin.spec.ts --project=chromium --reporter=line
 */

const username = process.env.PROFILE_E2E_USERNAME || 'super-admin'
const password = process.env.PROFILE_E2E_PASSWORD || 'super-admin'

async function selectParentChurch(page: Page, name: string) {
  const input = page.getByPlaceholder('Search parent church...')
  await input.click()
  await input.fill(name)
  await page.locator('.searchable-select-option', { hasText: name }).first().click()
}

async function login(page: Page) {
  for (let attempt = 0; attempt < 3; attempt++) {
    await page.context().clearCookies()
    await page.goto('/login', { waitUntil: 'domcontentloaded' })
    await page.evaluate(() => { localStorage.clear(); sessionStorage.clear() })
    await page.goto('/login', { waitUntil: 'domcontentloaded' })
    await page.getByLabel('Username').fill(username)
    await page.getByLabel('Password').fill(password)
    const signIn = page.getByRole('button', { name: 'Sign In' })
    await expect(signIn).toBeEnabled({ timeout: 10000 })
    const respPromise = page.waitForResponse(r => r.url().includes('/api/v1/auth/sign-in') && r.request().method() === 'POST', { timeout: 20000 }).catch(() => null)
    await signIn.click()
    await respPromise
    try {
      await expect(page).toHaveURL(/\/dashboard/, { timeout: 25000 })
      return
    } catch (e) {
      if (attempt === 2) throw e
      await page.waitForTimeout(1500)
    }
  }
}

test.describe('009 sub-church admin management (cross-stack)', () => {
  test.skip(!process.env.PROFILE_E2E_USERNAME || !process.env.PROFILE_E2E_PASSWORD, 'Set PROFILE_E2E_USERNAME and PROFILE_E2E_PASSWORD for cross-stack run')

  test('happy path: create sub-church, duplicate conflict recoverable, assignment lifecycle visible', async ({ page }) => {
    test.setTimeout(180000)
    const suffix = Date.now().toString().slice(-6)
    // ChurchServiceImpl canonicalizes names to uppercase on create/update.
    const parentName = `009-PARENT-${suffix}`
    const childName = `009-CHILD-${suffix}`

    await login(page)
    await page.goto('/churches', { waitUntil: 'domcontentloaded' })

    // Create parent church; capture the id from the real API response so the
    // test does not depend on accumulated pagination data.
    await page.getByRole('button', { name: /Create Church|churches\.createChurch/i }).first().click()
    await page.locator('.mf-input').nth(0).fill(parentName)
    await page.locator('.mf-input').nth(1).fill('Parent Address')
    const parentCreate = page.waitForResponse(r => r.url().includes('/api/v1/churches') && r.request().method() === 'POST')
    await page.getByRole('button', { name: /Save|common\.save/i }).click()
    const parentResponse = await parentCreate
    expect(parentResponse.status()).toBe(201)
    const parentId = (await parentResponse.json()).id as number

    await page.goto(`/churches/${parentId}`, { waitUntil: 'domcontentloaded' })
    await expect(page.getByText(parentName).first()).toBeVisible({ timeout: 20000 })

    // Create the sub-church through the UI with the parent church selected.
    await page.goto('/churches', { waitUntil: 'domcontentloaded' })
    await page.getByRole('button', { name: /Create Church|churches\.createChurch/i }).first().click()
    await page.locator('.mf-input').nth(0).fill(childName)
    await page.locator('.mf-input').nth(1).fill('Child Address')
    await selectParentChurch(page, parentName)
    await expect(page.getByPlaceholder('Search parent church...')).toHaveValue(parentName)
    const childCreate = page.waitForResponse(r => r.url().includes('/api/v1/churches') && r.request().method() === 'POST')
    await page.getByRole('button', { name: /Save|common\.save/i }).click()
    const childResponse = await childCreate
    expect(childResponse.status()).toBe(201)
    const childId = (await childResponse.json()).id as number

    // Reload and confirm the sub-church persists with its parent hierarchy.
    await page.goto(`/churches/${childId}`, { waitUntil: 'domcontentloaded' })
    await expect(page.getByText(childName).first()).toBeVisible({ timeout: 20000 })
    await page.reload({ waitUntil: 'domcontentloaded' })
    await expect(page.getByText(childName).first()).toBeVisible({ timeout: 20000 })

    // Duplicate conflict - keep recoverable input/no false success
    await page.goto('/churches', { waitUntil: 'domcontentloaded' })
    await page.getByRole('button', { name: /Create Church|churches\.createChurch/i }).first().click()
    await page.locator('.mf-input').nth(0).fill(childName)
    await page.locator('.mf-input').nth(1).fill('Child Address 2')
    await selectParentChurch(page, parentName)
    await page.getByRole('button', { name: /Save|common\.save/i }).click()
    await expect(page.getByText(/duplicate|already exists|conflict/i).first()).toBeVisible({ timeout: 15000 })
    await expect(page.locator('.mf-input').nth(0)).toHaveValue(childName)

    // Navigate to child detail and verify admin assignment card is permission-aware (visible to authorized admin)
    await page.goto(`/churches/${childId}`, { waitUntil: 'domcontentloaded' })
    await expect(page.getByText(/Sub-Church Administrators/i).first()).toBeVisible({ timeout: 20000 })

    // Assign an eligible linked member as sub-church administrator (real API write, audited live)
    await page.getByRole('button', { name: /Sub-Church Administrators/i }).click()
    await page.getByRole('button', { name: 'Assign Admin' }).click()
    const modal = page.locator('.dialog', { hasText: 'Assign Sub-Church Administrator' })
    await modal.getByPlaceholder('Filter by name').fill('SuperAdmin')
    await modal.getByRole('button', { name: 'Search' }).click()
    await modal.locator('tr', { hasText: 'SuperAdmin E2E' }).getByRole('button', { name: 'Assign' }).click()

    const assignmentsTable = page.locator('table.st-grid').filter({ has: page.getByRole('columnheader', { name: 'Assignee User ID' }) })
    await expect(assignmentsTable.locator('tbody tr').first()).toContainText('2', { timeout: 20000 })

    // Persisted assignment remains after reload, with linked userId 2 from the API
    await page.reload({ waitUntil: 'domcontentloaded' })
    await page.getByRole('button', { name: /Sub-Church Administrators/i }).click()
    await expect(assignmentsTable.locator('tbody tr').first()).toContainText('2', { timeout: 20000 })

    // Change assignment to the other linked member (REASSIGN audit row)
    await assignmentsTable.locator('tbody tr').first().getByRole('button', { name: 'Change' }).click()
    const changeModal = page.locator('.dialog', { hasText: 'Change Assignment' })
    await changeModal.getByPlaceholder('Filter by name').fill('Super')
    await changeModal.getByRole('button', { name: 'Search' }).click()
    await changeModal.locator('tr', { hasText: 'Super Admin' }).getByRole('button', { name: 'Assign' }).click()
    await expect(assignmentsTable.locator('tbody tr').first()).toContainText('1', { timeout: 20000 })

    // Remove the assignment (REMOVE audit row)
    await assignmentsTable.locator('tbody tr').first().getByRole('button', { name: 'Remove' }).click()
    const confirm = page.locator('.dialog', { hasText: 'Remove Administrator Assignment' })
    await confirm.getByRole('button', { name: 'Remove' }).click()
    await expect(assignmentsTable.locator('tbody tr').first()).toContainText('REMOVED', { timeout: 20000 })
  })

  test('authorization: cleared token redirects protected church management to login', async ({ page }) => {
    await login(page)
    await page.goto('/churches', { waitUntil: 'domcontentloaded' })
    await expect(page.getByText(/churches|Churches/i).first()).toBeVisible({ timeout: 20000 })
    await page.evaluate(() => { localStorage.removeItem('accessToken'); localStorage.removeItem('refreshToken') })
    await page.goto('/churches', { waitUntil: 'domcontentloaded' })
    await expect(page).toHaveURL(/\/login/, { timeout: 20000 })
  })
})
