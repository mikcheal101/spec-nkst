import { expect, test, type Page, type Route } from '@playwright/test'

// T049 [US6] — Playwright layout sweep for portal polish (FR-004 to FR-013).
// Independent test: walk /profile, Create Church modal, /churches/:id, the
// Assign Sub-Church Administrator modal, tables, and the sidebar on desktop
// and 375px width. Each assertion below FAILS until its T050-T058 fix lands.
// Auth is a mocked JWT via addInitScript (pattern from
// e2e/admins-removal.spec.ts), so no seeded users are needed. Execute with
// `npx playwright test e2e/portal-ux-layout-polish.spec.ts`.

const PERMISSIONS = [
  'can_read_church',
  'can_view_church',
  'CHURCH:READ',
  'CHURCH:VIEW',
  'CHURCH:CREATE',
  'CHURCH:UPDATE',
  'can_read_members',
  'can_view_members',
  'MEMBERS:VIEW',
  'MEMBERS:READ',
  'can_read_pastor',
  'can_read_elders',
  'can_read_deacons',
  'can_read_notification',
  'CHURCHES:CREATE',
  'CHURCHES:UPDATE',
  'CHURCHES:READ',
  'CHURCHES:VIEW',
  'MEMBERS:CREATE',
]

function buildToken(): string {
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const payload = {
    sub: 'admin-user',
    username: 'admin-user',
    roles: ['SUPER_ADMIN'],
    permissions: PERMISSIONS,
    sec_state_v: 1,
    must_change_password: false,
    onboarding_required: false,
    onboarding_missing: [] as string[],
    cred_state: 'ACTIVE',
    cred_epoch: 1,
  }
  return `${encode({ alg: 'HS256', typ: 'JWT' })}.${encode(payload)}.sig`
}

async function authenticateAsAdmin(page: Page) {
  const token = buildToken()
  await page.addInitScript((accessToken) => {
    localStorage.setItem('accessToken', accessToken)
    localStorage.setItem('refreshToken', 'fake-refresh')
  }, token)
}

async function fulfillJson(route: Route, body: unknown, status = 200) {
  await route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) })
}

const CHURCH = {
  id: 1,
  name: 'ALAGOMEJI',
  address: '1 Chapel Road',
  parentChurch: null,
  parentChurchId: null,
  pastors: [],
  elders: [],
  deacons: [],
}

function pageOf<T>(content: T[]) {
  return {
    data: { content, totalPages: 1, totalElements: content.length, number: 0, size: 12, last: true, first: true, empty: content.length === 0 },
  }
}

async function mockApi(page: Page) {
  await page.route('**/api/**', async (route) => {
    const url = new URL(route.request().url())
    const path = url.pathname
    if (path === '/api/v1/me/permissions') return fulfillJson(route, { data: PERMISSIONS })
    if (path === '/api/v1/auth/onboarding/status') {
      return fulfillJson(route, { data: { onboardingRequired: false, passwordChangeRequired: false, profileRequired: false, missing: [] } })
    }
    if (path === '/api/v1/members/me/tier') {
      return fulfillJson(route, { data: { tier: 'COMMUNICANT', suspended: false, revoked: false, version: 1 } })
    }
    if (path === '/api/v1/profile') {
      return fulfillJson(route, { data: { username: 'admin-user', firstName: 'Ada', lastName: 'Admin', email: 'ada@example.com', phoneNumber: '+2348012345678' } })
    }
    if (path === '/api/v1/churches/1/admin-assignments') {
      return fulfillJson(route, {
        data: [{
          assignmentId: 7,
          assigneeUserId: 42,
          status: 'ACTIVE',
          scopeType: 'SUBCHURCH',
          scopeIncludesDescendants: true,
          createdAt: '2026-06-01T10:00:00Z',
        }],
      })
    }
    if (path === '/api/v1/churches/sub-churches/1') return fulfillJson(route, { data: [] })
    if (path === '/api/v1/churches/1') return fulfillJson(route, { data: CHURCH })
    if (path === '/api/v1/churches') return fulfillJson(route, pageOf([CHURCH]))
    if (path.startsWith('/api/v1/members')) return fulfillJson(route, pageOf([]))
    if (path === '/api/v1/dashboard/counters') return fulfillJson(route, { data: {} })
    return fulfillJson(route, { data: [] })
  })
}

test.describe('US6 portal layout sweep (FR-004 to FR-013)', () => {
  test('cards carry the no-ring guard and profile keeps a 24px tab gap', async ({ page }) => {
    await authenticateAsAdmin(page)
    await mockApi(page)
    await page.goto('/churches')
    await expect(page.getByRole('heading', { name: /churches/i }).first()).toBeVisible({ timeout: 15000 })
    const cards = page.locator('.church-card.card-no-ring')
    await expect(cards.first()).toBeVisible()
    await page.goto('/profile')
    const accountSection = page.getByTestId('account-profile-section')
    if (await accountSection.count()) {
      const gap = await accountSection.evaluate((el) => parseFloat(getComputedStyle(el).marginTop))
      expect(gap).toBeGreaterThanOrEqual(24)
    }
    const centeredClear = page.locator('.profile-clear-centered')
    await expect(centeredClear).toHaveCount(0)
  })

  test('profile pages show no centered clear links', async ({ page }) => {
    await authenticateAsAdmin(page)
    await mockApi(page)
    await page.goto('/profile')
    await expect(page.getByRole('heading', { name: /profile/i }).first()).toBeVisible({ timeout: 15000 })
    await expect(page.locator('.profile-clear-centered')).toHaveCount(0)
    await expect(page.locator('a').filter({ hasText: /^clear$/i })).toHaveCount(0)
  })

  test('create church modal uses a church icon inline with no brand icon', async ({ page }) => {
    await authenticateAsAdmin(page)
    await mockApi(page)
    await page.goto('/churches')
    await expect(page.getByRole('heading', { name: /churches/i }).first()).toBeVisible({ timeout: 15000 })
    await page.getByRole('button', { name: /create church/i }).click()
    const dialog = page.getByRole('dialog', { name: /create church/i })
    await expect(dialog).toBeVisible()
    await expect(dialog.locator('.mf-dialog-church-icon')).toBeVisible()
    await expect(dialog.locator('.mf-dialog-church-title')).toBeVisible()
    const inline = await dialog.locator('.mf-dialog-church-title').evaluate((el) => {
      const style = getComputedStyle(el)
      return style.display === 'flex' && style.alignItems === 'center'
    })
    expect(inline).toBe(true)
  })

  test('church combobox menu stays opaque above the modal footer', async ({ page }) => {
    await authenticateAsAdmin(page)
    await mockApi(page)
    await page.goto('/members')
    await expect(page.getByRole('button', { name: /add member/i })).toBeVisible({ timeout: 15000 })
    await page.getByRole('button', { name: /add member/i }).click()
    const dialog = page.getByRole('dialog')
    await expect(dialog).toBeVisible()
    const combo = dialog.getByPlaceholder(/search churches by name/i)
    await expect(combo).toBeVisible()
    await combo.click()
    const menu = dialog.locator('[role="listbox"].parent-church-menu')
    await expect(menu).toBeVisible()
    const opaque = await menu.evaluate((el) => {
      const style = getComputedStyle(el)
      return style.backgroundColor !== 'rgba(0, 0, 0, 0)' && style.opacity === '1'
    })
    expect(opaque).toBe(true)
    const fg = await menu.evaluate((el) => getComputedStyle(el).color)
    expect(fg).not.toBe('rgba(0, 0, 0, 0)')
    const aboveFooter = await menu.evaluate((el) => {
      const footer = el.closest('[role="dialog"]')?.querySelector('.mf-footer')
      if (!footer) return false
      const menuZ = parseInt(getComputedStyle(el).zIndex || '0', 10)
      const footerZ = parseInt(getComputedStyle(footer).zIndex || '0', 10)
      if (Number.isFinite(menuZ) && Number.isFinite(footerZ)) return menuZ >= 50 && menuZ > footerZ
      return el.getBoundingClientRect().bottom <= footer.getBoundingClientRect().top + 1
    })
    expect(aboveFooter).toBe(true)
  })

  test('church detail breadcrumb sits on one line with the search icon inside its input', async ({ page }) => {
    await authenticateAsAdmin(page)
    await mockApi(page)
    await page.goto('/churches/1')
    const crumb = page.getByRole('navigation', { name: /breadcrumb/i })
    await expect(crumb).toBeVisible({ timeout: 15000 })
    const delta = await crumb.evaluate((el) => {
      const items = Array.from(el.children).map((child) => child.getBoundingClientRect())
      const centers = items.map((box) => box.top + box.height / 2)
      return Math.max(...centers) - Math.min(...centers)
    })
    expect(delta).toBeLessThanOrEqual(2)
    const search = page.getByPlaceholder(/search assignments/i)
    await expect(search).toBeVisible()
    const inside = await search.evaluate((input) => {
      const wrapper = input.parentElement
      if (!wrapper) return false
      const icon = wrapper.querySelector('svg, [data-testid="search-icon"]')
      if (!icon) return false
      const inputBox = input.getBoundingClientRect()
      const iconBox = icon.getBoundingClientRect()
      const style = getComputedStyle(wrapper)
      return style.position === 'relative'
        && iconBox.left >= inputBox.left
        && iconBox.right <= inputBox.right
        && iconBox.top >= inputBox.top
        && iconBox.bottom <= inputBox.bottom
    })
    expect(inside).toBe(true)
  })

  test('assign admin modal is wide and action buttons sit under the ACTIONS header', async ({ page }) => {
    await authenticateAsAdmin(page)
    await mockApi(page)
    await page.goto('/churches/1')
    await expect(page.getByRole('button', { name: /assign admin/i }).first()).toBeVisible({ timeout: 15000 })
    await page.getByRole('button', { name: /assign admin/i }).first().click()
    const dialog = page.getByRole('dialog', { name: /assign sub-church administrator/i })
    await expect(dialog).toBeVisible()
    const width = await dialog.evaluate((el) => el.getBoundingClientRect().width)
    expect(width).toBeGreaterThanOrEqual(640)
    expect(width).toBeLessThanOrEqual(720)
    await page.keyboard.press('Escape')
    const header = page.locator('.cd-admin-card th').filter({ hasText: /actions/i })
    await expect(header).toBeVisible()
    const drift = await header.evaluate((th) => {
      const table = th.closest('table')
      const cell = table?.querySelector('tbody tr td:last-child .cd-row-actions')
      if (!table || !cell) return Number.POSITIVE_INFINITY
      const thBox = th.getBoundingClientRect()
      const cellBox = (cell as HTMLElement).getBoundingClientRect()
      return Math.abs(thBox.right - cellBox.right)
    })
    expect(drift).toBeLessThanOrEqual(2)
  })

  test('sidebar shows no admins entry and legacy routes redirect', async ({ page }) => {
    await authenticateAsAdmin(page)
    await mockApi(page)
    await page.goto('/dashboard')
    await expect(page.getByRole('navigation', { name: /primary/i })).toBeVisible({ timeout: 15000 })
    await expect(page.locator('a[href="/admins"]')).toHaveCount(0)
    await expect(page.getByRole('link', { name: /admins/i })).toHaveCount(0)
    await page.goto('/admins')
    await expect(page).not.toHaveURL(/\/admins/)
    await page.goto('/invite-admin')
    await expect(page).not.toHaveURL(/\/invite-admin/)
  })

  test('375px viewport keeps the layout sweep clean', async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 812 })
    await authenticateAsAdmin(page)
    await mockApi(page)
    await page.goto('/churches/1')
    await expect(page.getByRole('navigation', { name: /breadcrumb/i })).toBeVisible({ timeout: 15000 })
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)
    expect(overflow).toBeLessThanOrEqual(1)
    const search = page.getByPlaceholder(/search assignments/i)
    if (await search.count()) {
      const inside = await search.first().evaluate((input) => {
        const icon = input.parentElement?.querySelector('svg')
        if (!icon) return false
        const inputBox = input.getBoundingClientRect()
        const iconBox = icon.getBoundingClientRect()
        return iconBox.left >= inputBox.left && iconBox.right <= inputBox.right
      })
      expect(inside).toBe(true)
    }
  })
})
