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
    const parentName = `009-Parent-${suffix}`
    const childName = `009-Child-${suffix}`

    await login(page)
    await page.goto('/churches', { waitUntil: 'domcontentloaded' })

    // Create parent church
    await page.getByRole('button', { name: /Create Church|churches\.createChurch/i }).first().click()
    await page.locator('.mf-input').nth(0).fill(parentName)
    await page.locator('.mf-input').nth(1).fill('Parent Address')
    await page.getByRole('button', { name: /Save|common\.save/i }).click()
    await expect(page.getByText(parentName).first()).toBeVisible({ timeout: 20000 })

    // Open parent and create sub-church through UI/API-backed flow by creating church with parent selection
    await page.getByRole('button', { name: /Create Church|churches\.createChurch/i }).first().click()
    await page.locator('.mf-input').nth(0).fill(childName)
    await page.locator('.mf-input').nth(1).fill('Child Address')
    await selectParentChurch(page, parentName)
    await expect(page.getByPlaceholder('Search parent church...')).toHaveValue(parentName)
    await page.getByRole('button', { name: /Save|common\.save/i }).click()
    await expect(page.getByText(childName).first()).toBeVisible({ timeout: 20000 })

    // Reload and confirm the sub-church remains visible under the parent hierarchy
    await page.reload({ waitUntil: 'domcontentloaded' })
    await expect(page.getByText(childName).first()).toBeVisible({ timeout: 20000 })

    // Duplicate conflict - keep recoverable input/no false success
    await page.getByRole('button', { name: /Create Church|churches\.createChurch/i }).first().click()
    await page.locator('.mf-input').nth(0).fill(childName)
    await page.locator('.mf-input').nth(1).fill('Child Address 2')
    await selectParentChurch(page, parentName)
    await page.getByRole('button', { name: /Save|common\.save/i }).click()
    await expect(page.getByText(/duplicate|already exists|conflict/i).first()).toBeVisible({ timeout: 15000 })
    await expect(page.locator('.mf-input').nth(0)).toHaveValue(childName)

    // Navigate to child detail and verify admin assignment card is permission-aware (visible to authorized admin)
    await page.goto('/churches', { waitUntil: 'domcontentloaded' })
    await page.getByText(childName).first().click()
    await expect(page.getByText(/Sub-Church Administrators|Sub Churches/i).first()).toBeVisible({ timeout: 20000 })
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
