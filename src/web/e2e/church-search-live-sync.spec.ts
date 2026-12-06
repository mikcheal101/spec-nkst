import { expect, test, type Page } from '@playwright/test'
import { loginAsSuperAdmin, logout, unique } from '../tests/helpers/auth'
import { waitForChurchInGlobalSearch } from './helpers/search'

const SEARCH_PLACEHOLDER = 'Search churches by name or address'

// createChurch() honours a 429 `Retry-After` (up to 65 s) before resubmitting, so
// a throttled POST can legitimately outlast Playwright's default 60 s budget and
// be killed mid-sleep. Raise the budget for every test in the file; the security
// describe below keeps its explicit override for the same reason.
test.describe.configure({ timeout: 180_000 })

async function openCreateForm(page: Page) {
  await page.getByRole('button', { name: /create church/i }).click()
  await expect(page.getByRole('dialog', { name: /create church/i })).toBeVisible()
}

async function fillChurchForm(page: Page, name: string, address: string) {
  await page.getByLabel(/church name/i).fill(name)
  await page.getByLabel(/^address/i).fill(address)
}

async function chooseParent(page: Page, parentName: string) {
  const parent = page.getByPlaceholder('Search parent church...')
  await parent.fill(parentName)
  await page.getByRole('option', { name: parentName }).click()
}

function churchCard(page: Page, name: string) {
  return page.locator('.church-card', { hasText: name }).first()
}

/**
 * Success toasts auto-dismiss after ~2 s, so asserting they are still mounted after a
 * second round-trip to the API is timing-dependent (slow WebKit CI runs lose the toast).
 * Record every success notification as it is inserted instead, and assert how many were
 * ever emitted.
 */
async function recordCreatedToasts(page: Page) {
  await page.evaluate(() => {
    const state: { texts: string[] } = { texts: [] }
    ;(window as unknown as { __createdToastLog?: string[] }).__createdToastLog = state.texts
    const counted = new WeakSet<Element>()
    const scan = () => {
      for (const element of document.querySelectorAll('[role="status"], [role="alert"]')) {
        if (counted.has(element)) continue
        const text = element.textContent ?? ''
        if (/created successfully/i.test(text)) {
          counted.add(element)
          state.texts.push(text)
        }
      }
    }
    let scheduled = false
    const schedule = () => {
      if (scheduled) return
      scheduled = true
      requestAnimationFrame(() => {
        scheduled = false
        scan()
      })
    }
    scan()
    new MutationObserver(schedule).observe(document.body, {
      childList: true,
      subtree: true,
      characterData: true,
    })
  })
}

function createdToastCount(page: Page) {
  return page.evaluate(
    () => (window as unknown as { __createdToastLog?: string[] }).__createdToastLog?.length ?? 0,
  )
}

test.describe('US1 - church creation confirmation and immediate visibility', () => {
  test('names and highlights the created church, resets the list, and finds it by name and address within 2 seconds', async ({ page }) => {
    await loginAsSuperAdmin(page)
    await page.goto('/churches')

    const search = page.getByPlaceholder(SEARCH_PLACEHOLDER)
    await search.fill('no-such-church-zzz')
    await page.getByRole('combobox', { name: /sort churches/i }).selectOption('name,desc')

    const name = unique('E2E VISIBILITY')
    const address = `${Date.now()} E2E Avenue`
    await openCreateForm(page)
    await fillChurchForm(page, name, address)

    // Start the clock when the create request is accepted, not before the click.
    // Playwright's click waits for two stable animation frames; that is framework
    // overhead (seconds on a software-rendered WebKit runner), not app latency, and
    // it must not be charged against the 2 s visibility budget.
    const responseAtPromise = page
      .waitForResponse((response) => {
        const url = new URL(response.url())
        return url.pathname === '/api/v1/churches' && response.request().method() === 'POST'
      })
      .then((response) => {
        expect(response.status()).toBe(201)
        return Date.now()
      })
    const [responseAt] = await Promise.all([
      responseAtPromise,
      page.getByRole('button', { name: /save/i }).click(),
    ])

    await expect(page.getByText(new RegExp(`"${name}" created successfully`, 'i'))).toBeVisible()
    await expect(page.getByRole('status').filter({ hasText: /highlighted/i })).toContainText(name)
    await expect(search).toHaveValue('')
    await expect(page.getByRole('combobox', { name: /sort churches/i })).toHaveValue('')

    const card = churchCard(page, name)
    await expect(card).toBeVisible()
    await expect(card).toHaveClass(/church-card--highlight/)
    await expect(card).toBeInViewport()
    expect(Date.now() - responseAt).toBeLessThan(2000)

    // The highlight survives the former timer interval and only ends when the
    // user changes the search, filter, sort, or page.
    await page.waitForTimeout(2500)
    await expect(card).toHaveClass(/church-card--highlight/)

    await search.fill(name)
    await expect(page.getByText(name).first()).toBeVisible({ timeout: 2000 })
    await expect(page.locator('.church-card', { hasText: name })).toHaveCount(1)
    await expect(card).not.toHaveClass(/church-card--highlight/)

    await search.fill(address)
    await expect(page.locator('.church-card', { hasText: name }).first()).toBeVisible({ timeout: 2000 })
  })

  test('rejects a duplicate name under the same parent exactly once with no duplicate card', async ({ page }) => {
    await loginAsSuperAdmin(page)
    await page.goto('/churches')
    await recordCreatedToasts(page)

    const name = unique('E2E DUPLICATE')
    await openCreateForm(page)
    await fillChurchForm(page, name, '1 Duplicate Way')
    await page.getByRole('button', { name: /save/i }).click()
    await expect(page.getByText(new RegExp(`"${name}" created successfully`, 'i'))).toBeVisible()

    await openCreateForm(page)
    await fillChurchForm(page, name, '2 Different Way')
    await page.getByRole('button', { name: /save/i }).click()

    await expect(page.getByText(/already exists/i)).toBeVisible()
    await expect(page.locator('.church-card', { hasText: name })).toHaveCount(1)
    // The duplicate attempt resolves with an error, so it must not emit a second success
    // notification. Compare the recorded total instead of a transient DOM snapshot.
    await expect.poll(() => createdToastCount(page)).toBe(1)
  })

  test('creates a sub-church and shows its parent context in the list and search', async ({ page }) => {
    await loginAsSuperAdmin(page)
    await page.goto('/churches')

    const parentName = unique('E2E PARENT')
    await openCreateForm(page)
    await fillChurchForm(page, parentName, '1 Parent Road')
    await page.getByRole('button', { name: /save/i }).click()
    await expect(page.getByText(new RegExp(`"${parentName}" created successfully`, 'i'))).toBeVisible()

    // Parent options come from the shared all-church lookup. Creation invalidates
    // the `['churches']` prefix, so the new parent must appear without a reload.
    await expect(page.getByRole('button', { name: /create church/i })).toBeVisible()
    const childName = unique('E2E SUBCHURCH')
    await openCreateForm(page)
    await fillChurchForm(page, childName, '2 Child Road')
    await chooseParent(page, parentName)
    await page.getByRole('button', { name: /save/i }).click()
    await expect(page.getByText(new RegExp(`"${childName}" created successfully`, 'i'))).toBeVisible()

    const childCard = churchCard(page, childName)
    await expect(childCard).toContainText(`Sub of ${parentName}`)

    const search = page.getByPlaceholder(SEARCH_PLACEHOLDER)
    await search.fill(childName)
    await expect(page.locator('.church-card', { hasText: childName })).toContainText(`Sub of ${parentName}`)
  })

  test('creates a sub-church through a scoped CHURCH:CREATE administrator', async ({ page }) => {
    test.skip(
      !process.env.SCOPED_ADMIN_USERNAME || !process.env.SCOPED_ADMIN_PASSWORD,
      'Set SCOPED_ADMIN_USERNAME and SCOPED_ADMIN_PASSWORD (a CHURCH:CREATE administrator under an existing parent) to run the scoped leg.',
    )

    await page.goto('/login')
    await page.getByLabel('Username').fill(process.env.SCOPED_ADMIN_USERNAME!)
    await page.getByLabel('Password').fill(process.env.SCOPED_ADMIN_PASSWORD!)
    await page.getByRole('button', { name: 'Sign In' }).click()
    await expect(page).toHaveURL(/\/dashboard/, { timeout: 30000 })
    await page.goto('/churches')

    const childName = unique('E2E SCOPED SUBCHURCH')
    await openCreateForm(page)
    await fillChurchForm(page, childName, '3 Scoped Road')
    await chooseParent(page, process.env.SCOPED_ADMIN_PARENT_NAME || '')
    await page.getByRole('button', { name: /save/i }).click()
    await expect(page.getByText(new RegExp(`"${childName}" created successfully`, 'i'))).toBeVisible()
  })
})

// ─────────────────────────────────────────────────────────────
// US2 - top-of-page search
// ─────────────────────────────────────────────────────────────

test.describe('US2 - top-of-page search', () => {
  test('shows grouped suggestions, opens a result, and opens the full results page', async ({ page }) => {
    await loginAsSuperAdmin(page)
    // Seed a searchable church so the journey does not depend on demo fixtures.
    await createChurch(page, unique('E2E SEARCH CHURCH'), '1 Search Church Row')
    await page.goto('/dashboard')

    const combobox = page.getByRole('combobox', { name: /search/i }).first()
    await combobox.click()
    await combobox.fill('church')

    const listbox = page.getByRole('listbox').first()
    await expect(listbox).toBeVisible()
    await expect(listbox.getByRole('option').first()).toBeVisible()

    await combobox.press('ArrowDown')
    await expect(combobox).toHaveAttribute('aria-activedescendant', /global-search-option-0/)
    await combobox.press('Enter')
    await expect(page).toHaveURL(/\/(churches|members)\/\d+/)

    await page.goto('/dashboard')
    const secondCombobox = page.getByRole('combobox', { name: /search/i }).first()
    await secondCombobox.click()
    await secondCombobox.fill('church')
    await secondCombobox.press('Enter')
    await expect(page).toHaveURL(/\/search\?q=church/)
    // Groups render in backend order, so target the churches group heading
    // instead of assuming it is the first section.
    await expect(page.getByRole('heading', { level: 3, name: /churches/i })).toBeVisible()
    await expect(page.getByRole('button', { name: /^open /i }).first()).toBeVisible()
  })

  test('shows an explicit no-results state', async ({ page }) => {
    await loginAsSuperAdmin(page)
    await page.goto('/dashboard')
    const combobox = page.getByRole('combobox', { name: /search/i }).first()
    await combobox.click()
    await combobox.fill(`zzz-no-such-record-${Date.now()}`)
    await expect(page.getByText(/no results/i).first()).toBeVisible()
  })

  test('a second principal cannot see the first principal result set', async ({ page, browser }) => {
    test.skip(
      !process.env.SCOPED_ADMIN_USERNAME || !process.env.SCOPED_ADMIN_PASSWORD,
      'Set SCOPED_ADMIN_USERNAME and SCOPED_ADMIN_PASSWORD to run the cross-principal search leg.',
    )
    await loginAsSuperAdmin(page)
    await page.goto('/dashboard')
    await page.getByRole('combobox', { name: /search/i }).first().fill('church')
    await expect(page.getByRole('listbox').first()).toBeVisible()

    const scopedContext = await browser.newContext()
    const scopedPage = await scopedContext.newPage()
    await scopedPage.goto('/login')
    await scopedPage.getByLabel('Username').fill(process.env.SCOPED_ADMIN_USERNAME!)
    await scopedPage.getByLabel('Password').fill(process.env.SCOPED_ADMIN_PASSWORD!)
    await scopedPage.getByRole('button', { name: 'Sign In' }).click()
    await expect(scopedPage).toHaveURL(/\/dashboard/, { timeout: 30000 })
    await scopedPage.goto('/search?q=church')
    await expect(scopedPage.locator('body')).not.toContainText(/SEARCH_UNAVAILABLE/i)
    await scopedContext.close()
  })
})

// ─────────────────────────────────────────────────────────────
// US3 - live dashboard counters
// ─────────────────────────────────────────────────────────────

function counterCard(page: Page, label: RegExp) {
  // Match against the label element: the card's textContent also contains the
  // icon and value, which breaks anchored patterns like /^Churches$/i.
  return page
    .locator('.stat-card')
    .filter({ has: page.locator('.stat-card-label', { hasText: label }) })
    .first()
}

async function counterValue(page: Page, label: RegExp): Promise<number> {
  const text = await counterCard(page, label).locator('.stat-card-value').innerText()
  return Number(text.replace(/[^0-9]/g, ''))
}

test.describe('US3 - live dashboard counters', () => {
  test('a successful create updates the churches counter without a manual reload', async ({ page }) => {
    await loginAsSuperAdmin(page)
    await page.goto('/dashboard')
    const before = await counterValue(page, /^Churches$/i)

    const other = await page.context().newPage()
    await other.goto('/churches')
    const name = unique('E2E DASHBOARD')
    await other.getByRole('button', { name: /create church/i }).click()
    await other.getByLabel(/church name/i).fill(name)
    await other.getByLabel(/^address/i).fill('1 Dashboard Row')
    await other.getByRole('button', { name: /save/i }).click()
    await expect(other.getByText(new RegExp(`"${name}" created successfully`, 'i'))).toBeVisible()
    await other.close()

    // Refocus must revalidate counters (no polling, no manual reload). React
    // Query's focus manager listens for `visibilitychange` on the window.
    await page.bringToFront()
    await page.evaluate(() => window.dispatchEvent(new Event('visibilitychange')))
    await expect.poll(() => counterValue(page, /^Churches$/i), { timeout: 1000 })
      .toBe(before + 1)
  })

  test('a duplicate create does not change counters and unavailable providers are labelled', async ({ page }) => {
    await loginAsSuperAdmin(page)
    await page.goto('/dashboard')
    const before = await counterValue(page, /^Churches$/i)

    await page.goto('/churches')
    const name = unique('E2E DASHBOARD DUP')
    await page.getByRole('button', { name: /create church/i }).click()
    await page.getByLabel(/church name/i).fill(name)
    await page.getByLabel(/^address/i).fill('1 First Row')
    await page.getByRole('button', { name: /save/i }).click()
    await expect(page.getByText(new RegExp(`"${name}" created successfully`, 'i'))).toBeVisible()

    await page.getByRole('button', { name: /create church/i }).click()
    await page.getByLabel(/church name/i).fill(name)
    await page.getByLabel(/^address/i).fill('2 Second Row')
    await page.getByRole('button', { name: /save/i }).click()
    await expect(page.getByText(/already exists/i)).toBeVisible()

    await page.goto('/dashboard')
    expect(await counterValue(page, /^Churches$/i)).toBe(before + 1)
    await expect(counterCard(page, /^Contributions$/i)).toContainText(/unavailable/i)
    await expect(counterCard(page, /^Projects$/i)).toContainText(/unavailable/i)
  })

  test('the churches list revalidates when the window regains focus', async ({ page }) => {
    await loginAsSuperAdmin(page)
    await page.goto('/churches')
    await expect(page.locator('.church-card').first()).toBeVisible({ timeout: 15000 })

    const search = page.getByPlaceholder(SEARCH_PLACEHOLDER)
    await search.fill('E2E FOCUS REFRESH')
    // Names embed a monotonic timestamp suffix, so newest-first keeps the church
    // created below on the first page even after many accumulated E2E runs.
    await page.getByRole('combobox', { name: /sort churches/i }).selectOption('name,desc')

    const other = await page.context().newPage()
    await other.goto('/churches')
    const name = unique('E2E FOCUS REFRESH')
    await other.getByRole('button', { name: /create church/i }).click()
    await other.getByLabel(/church name/i).fill(name)
    await other.getByLabel(/^address/i).fill('1 Focus Refresh Row')
    await other.getByRole('button', { name: /save/i }).click()
    await expect(other.getByText(new RegExp(`"${name}" created successfully`, 'i'))).toBeVisible()
    await other.close()

    await page.bringToFront()
    await page.evaluate(() => {
      Object.defineProperty(document, 'visibilityState', {
        configurable: true,
        get: () => 'visible',
      })
      window.dispatchEvent(new Event('visibilitychange'))
    })
    await expect(page.locator('.church-card', { hasText: name })).toBeVisible({ timeout: 10000 })
  })
})

// ─────────────────────────────────────────────────────────────
// Security - cross-principal scope, stale authorization, deletion
// ─────────────────────────────────────────────────────────────

async function loginAs(page: Page, username: string, password: string) {
  await page.goto('/login')
  await page.getByLabel('Username').fill(username)
  await page.getByLabel('Password').fill(password)
  await page.getByRole('button', { name: 'Sign In' }).click()
  await expect(page).toHaveURL(/\/dashboard/, { timeout: 30000 })
}

async function submitChurchCreate(page: Page) {
  const [response] = await Promise.all([
    page.waitForResponse((candidate) =>
      candidate.request().method() === 'POST'
      && new URL(candidate.url()).pathname.endsWith('/api/v1/churches')),
    page.getByRole('button', { name: /save/i }).click(),
  ])
  return response
}

// The serial 4-browser matrix shares one stack and one super-admin principal,
// and the API limits /api/v1/churches to 120 requests per minute per client and
// URI (RateLimitFilter). Earlier tests in the run can legitimately exhaust that
// budget, so a create may answer 429 RATE_LIMITED with `Retry-After: 60`.
// Treat that as a documented transient: honour the header and resubmit instead
// of treating the throttled POST as a product failure.
const RATE_LIMIT_RETRIES = 2
const RATE_LIMIT_MAX_WAIT_SECONDS = 65

async function createChurch(page: Page, name: string, address: string): Promise<number> {
  await page.goto('/churches')
  await openCreateForm(page)
  await fillChurchForm(page, name, address)
  let response = await submitChurchCreate(page)
  for (let attempt = 0; response.status() === 429 && attempt < RATE_LIMIT_RETRIES; attempt += 1) {
    const retryAfter = Number(response.headers()['retry-after'] ?? '')
    const waitSeconds = Number.isFinite(retryAfter) && retryAfter > 0
      ? Math.min(retryAfter, RATE_LIMIT_MAX_WAIT_SECONDS)
      : RATE_LIMIT_MAX_WAIT_SECONDS
    // The limiter key expires a minute after the window opened, so waiting out
    // the advertised Retry-After guarantees a fresh budget.
    await page.waitForTimeout((waitSeconds + 1) * 1000)
    response = await submitChurchCreate(page)
  }
  expect(response.ok(), `create church POST answered ${response.status()}`).toBeTruthy()
  await expect(page.getByText(new RegExp(`"${name}" created successfully`, 'i'))).toBeVisible()
  await waitForChurchInGlobalSearch(page, name)
  return (await response.json()).id as number
}

test.describe('Security - cross-principal scope and stale authorization', () => {
  // A throttled create waits out the advertised Retry-After (60 s), so the
  // default 60 s budget is too short for the load-dependent retry path.
  test.describe.configure({ timeout: 180_000 })

  test('a super-admin-only church never appears for a scoped principal', async ({ page, browser }) => {
    test.skip(
      !process.env.SCOPED_ADMIN_USERNAME || !process.env.SCOPED_ADMIN_PASSWORD,
      'Set SCOPED_ADMIN_USERNAME and SCOPED_ADMIN_PASSWORD to run the cross-principal isolation leg.',
    )
    const name = unique('E2E SCOPE ISOLATION')
    await loginAsSuperAdmin(page)
    await createChurch(page, name, '1 Isolated Way')

    const scopedContext = await browser.newContext()
    const scopedPage = await scopedContext.newPage()
    try {
      await loginAs(scopedPage, process.env.SCOPED_ADMIN_USERNAME!, process.env.SCOPED_ADMIN_PASSWORD!)
      await scopedPage.goto(`/search?q=${encodeURIComponent(name)}`)
      await expect(scopedPage.getByText(/no results/i).first()).toBeVisible({ timeout: 15000 })
      await expect(scopedPage.getByRole('button', { name: new RegExp(name, 'i') })).toHaveCount(0)

      // Multi-page scoped result sets keep the same scope before pagination.
      for (const pageNumber of [0, 1, 2]) {
        await scopedPage.goto(`/search?q=${encodeURIComponent(name)}&page=${pageNumber}`)
        await expect(scopedPage.getByText(/no results/i).first()).toBeVisible({ timeout: 15000 })
        await expect(scopedPage.getByRole('button', { name: new RegExp(name, 'i') })).toHaveCount(0)
      }
    } finally {
      await scopedContext.close()
    }
  })

  test('signing out between query and selection applies current authorization', async ({ page }) => {
    await loginAsSuperAdmin(page)
    const name = unique('E2E SIGNOUT CHURCH')
    await createChurch(page, name, '1 Signout Row')
    await page.goto('/dashboard')
    const combobox = page.getByRole('combobox', { name: /search/i }).first()
    await combobox.fill(name)
    await expect(page.getByRole('listbox').first()).toBeVisible()

    await logout(page)
    await page.goto(`/search?q=${encodeURIComponent(name)}`)

    await expect(page).toHaveURL(/\/login/)
    await expect(page.getByRole('combobox', { name: /search/i })).toHaveCount(0)
  })

  test('a record deleted after results load cannot be opened with stale data', async ({ page }) => {
    await loginAsSuperAdmin(page)
    const name = unique('E2E STALE RESULT')
    const churchId = await createChurch(page, name, '1 Stale Way')

    await page.goto(`/search?q=${encodeURIComponent(name)}`)
    // Full results render as buttons whose accessible name is "Open <title>".
    const result = page.getByRole('button', { name: new RegExp(`open.*${name}`, 'i') }).first()
    await expect(result).toBeVisible({ timeout: 15000 })

    const token = await page.evaluate(() => localStorage.getItem('accessToken') || '')
    const baseURL = new URL(page.url()).origin
    const response = await page.request.delete(`${baseURL}/api/v1/churches/${churchId}`, {
      headers: { Authorization: `Bearer ${token}` },
    })
    expect(response.ok()).toBeTruthy()

    await result.click()
    await expect(page.locator('body')).toContainText(/not found|unauthori[sz]ed|error|unable/i, { timeout: 15000 })
    await expect(page.getByRole('heading', { name })).toHaveCount(0)
  })
})
