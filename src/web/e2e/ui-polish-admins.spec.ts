import { expect, test, type Page, type Route } from '@playwright/test'
import { runViewportMatrix } from './helpers/viewport-matrix'

/**
 * US5 (T038) — /admins polish remediation spec.
 *
 * Covers contracts/screen-layout.md §4: members-standard spacing/hierarchy/
 * toolbar/responsive behavior, and the dedicated create/invite modal dialog
 * (title + subtitle + body stating what is created and who receives access +
 * explicit safe cancel, focus-trapped, ESC/backdrop cancel safe).
 *
 * The suite runs against deterministic mocked API responses (same pattern as
 * e2e/church-admin-member-scoping.spec.ts) so it needs no live Docker stack:
 * page.route intercepts every /api/** call before navigation.
 */

const ADMIN_MEMBERS = [
  {
    id: 1, userId: 'u1', firstName: 'Ada', lastName: 'Admin', middleName: '',
    emailAddress: 'ada@example.test', tel: '0800000001', gender: 'Female',
    baptised: true, admin: true, church: { id: 1, name: 'Grace Church' },
  },
  {
    id: 2, userId: null, firstName: 'Bola', lastName: 'Member', middleName: '',
    emailAddress: 'bola@example.test', tel: '0800000002', gender: 'Male',
    baptised: false, admin: false, church: { id: 2, name: 'Hope Church' },
  },
]

const MANAGED_USERS = [
  { id: 'u1', username: 'ada', roles: ['CHURCH_ADMIN'], status: 'ACTIVE', permissions: [] },
]

const ADMIN_PERMISSIONS = [
  'MEMBERS:READ', 'MEMBERS:VIEW', 'MEMBERS:UPDATE',
  'CHURCH:READ', 'CHURCH:UPDATE', 'CHURCHES:READ', 'CHURCHES:UPDATE',
]

function buildToken(overrides: Record<string, unknown> = {}): string {
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const payload = {
    sub: 'super-admin',
    username: 'super-admin',
    uid: 1,
    roles: ['SUPER_ADMIN'],
    permissions: ADMIN_PERMISSIONS,
    sec_state_v: 1,
    must_change_password: false,
    onboarding_required: false,
    onboarding_missing: [] as string[],
    cred_state: 'ACTIVE',
    cred_epoch: 0,
    ...overrides,
  }
  return `${encode({ alg: 'HS256', typ: 'JWT' })}.${encode(payload)}.sig`
}

async function authenticate(page: Page) {
  const token = buildToken()
  await page.addInitScript((accessToken) => {
    localStorage.setItem('accessToken', accessToken)
    localStorage.setItem('refreshToken', 'fake-refresh')
  }, token)
}

async function fulfillJson(route: Route, body: unknown, status = 200) {
  await route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) })
}

interface BackendState {
  provisioned: Array<Record<string, unknown>>
}

async function mockAdminsBackend(page: Page, state: BackendState) {
  await page.route('**/api/**', async (route) => {
    const request = route.request()
    const url = new URL(request.url())
    const path = url.pathname

    if (path === '/api/v1/me/permissions') {
      await fulfillJson(route, { data: ADMIN_PERMISSIONS })
      return
    }
    if (path === '/api/v1/members/search' || path === '/api/v1/members') {
      const query = (url.searchParams.get('query') ?? '').toLowerCase()
      const content = ADMIN_MEMBERS.filter((m) =>
        !query || `${m.firstName} ${m.lastName}`.toLowerCase().includes(query))
      await fulfillJson(route, {
        data: { content, totalPages: content.length ? 1 : 0, totalElements: content.length },
      })
      return
    }
    if (path === '/api/v1/users' && request.method() === 'POST') {
      const body = request.postDataJSON() as Record<string, unknown>
      state.provisioned.push(body)
      await fulfillJson(route, {
        data: {
          id: 'u9', username: body.username, roles: [], status: 'ACTIVE', permissions: [],
          oneTimePassword: 'Temp!Passw0rd9', credentialExpiresAt: '2027-01-01T00:00:00Z',
        },
      }, 201)
      return
    }
    if (path === '/api/v1/users') {
      await fulfillJson(route, { data: MANAGED_USERS })
      return
    }
    await fulfillJson(route, { data: null })
  })
}

async function gotoAdmins(page: Page, state: BackendState) {
  await authenticate(page)
  await mockAdminsBackend(page, state)
  await page.goto('/admins')
  await expect(page.getByRole('heading', { name: /church admins/i })).toBeVisible()
}

test.describe('US5 /admins polish (T038)', () => {
  test('header CTA opens the dedicated invite dialog with full copy at every viewport', async ({ page }) => {
    const state: BackendState = { provisioned: [] }
    await runViewportMatrix(page, '.page', async () => {
      await gotoAdmins(page, state)
      const cta = page.getByRole('button', { name: /invite admin/i })
      await expect(cta).toBeVisible()
      await cta.click()
      const dialog = page.getByRole('dialog', { name: /invite admin/i })
      await expect(dialog).toBeVisible()
      await expect(dialog).toHaveAttribute('aria-modal', 'true')
      await expect(dialog.getByText(/create a login account for a new administrator/i)).toBeVisible()
      await expect(dialog.getByText(/one-time temporary password/i)).toBeVisible()
      await expect(dialog.getByText(/receives login access/i)).toBeVisible()
      await expect(dialog.getByText(/closing this dialog creates nothing/i)).toBeVisible()
      await expect(dialog.getByRole('button', { name: /^cancel$/i })).toBeVisible()
      await dialog.getByRole('button', { name: /^cancel$/i }).click()
      await expect(dialog).toHaveCount(0)
    })
  })

  test('cancel paths are safe: Escape, Cancel button, and backdrop create nothing', async ({ page }) => {
    const state: BackendState = { provisioned: [] }
    await gotoAdmins(page, state)
    const dialog = page.getByRole('dialog', { name: /invite admin/i })

    // Escape with a filled username provisions nothing.
    await page.getByRole('button', { name: /invite admin/i }).click()
    await expect(dialog).toBeVisible()
    await dialog.getByLabel(/username/i).fill('escapee')
    await page.keyboard.press('Escape')
    await expect(dialog).toHaveCount(0)
    expect(state.provisioned).toEqual([])

    // Explicit Cancel with a filled username provisions nothing.
    await page.getByRole('button', { name: /invite admin/i }).click()
    await expect(dialog).toBeVisible()
    await dialog.getByLabel(/username/i).fill('cancellee')
    await dialog.getByRole('button', { name: /^cancel$/i }).click()
    await expect(dialog).toHaveCount(0)
    expect(state.provisioned).toEqual([])

    // Backdrop click with a filled username provisions nothing.
    await page.getByRole('button', { name: /invite admin/i }).click()
    await expect(dialog).toBeVisible()
    await dialog.getByLabel(/username/i).fill('backdrop')
    await page.locator('.mf-overlay').click({ position: { x: 8, y: 8 } })
    await expect(dialog).toHaveCount(0)
    expect(state.provisioned).toEqual([])

    // Focus stayed inside the dialog while it was open.
    await page.getByRole('button', { name: /invite admin/i }).click()
    await expect(dialog).toBeVisible()
    await expect(dialog.getByLabel(/username/i)).toBeFocused()
    await page.keyboard.press('Tab')
    const focused = page.locator(':focus')
    await expect
      .poll(async () => dialog.locator(':focus').count(), { timeout: 5000 })
      .toBeGreaterThan(0)
    await expect(focused).toBeAttached()
    await page.keyboard.press('Escape')
    await expect(dialog).toHaveCount(0)
  })

  test('completing the dialog provisions the account through the existing API path', async ({ page }) => {
    const state: BackendState = { provisioned: [] }
    await gotoAdmins(page, state)
    const dialog = page.getByRole('dialog', { name: /invite admin/i })

    await page.getByRole('button', { name: /invite admin/i }).click()
    await expect(dialog).toBeVisible()
    await dialog.getByLabel(/username/i).fill('newadmin')
    await dialog.getByRole('button', { name: /create account/i }).click()

    expect(state.provisioned).toEqual([{ username: 'newadmin' }])
    await expect(dialog).toHaveCount(0)
    await expect(page.getByText('Temp!Passw0rd9')).toBeVisible()
  })

  test('responsive behavior: table on tablet/desktop, stacked cards on mobile', async ({ page }) => {
    const state: BackendState = { provisioned: [] }
    await gotoAdmins(page, state)

    await page.setViewportSize({ width: 1920, height: 1080 })
    await expect(page.locator('.settings-table-wrap')).toBeVisible()
    await expect(page.locator('.admins-cards')).toBeHidden()

    await page.setViewportSize({ width: 768, height: 1024 })
    await expect(page.locator('.settings-table-wrap')).toBeVisible()
    await expect(page.locator('.admins-cards')).toBeHidden()

    await page.setViewportSize({ width: 375, height: 812 })
    await expect(page.locator('.settings-table-wrap')).toBeHidden()
    const cards = page.locator('.admins-cards .admin-card')
    await expect(cards).toHaveCount(2)
    await expect(cards.first()).toBeVisible()
    await expect(cards.first()).toContainText('Ada Admin')
    await expect(cards.nth(1)).toContainText('Bola Member')
  })
})
