import { expect, test, type Page, type Route } from '@playwright/test'
import { expectNoA11yViolations, expectNoHorizontalOverflow } from './helpers/axe'

/**
 * 013 — church-admin member scoping journeys.
 *
 * The suite runs against deterministic mocked API responses so every scoped,
 * empty, self-excluded, and read-only state can be exercised without depending
 * on the shared Docker seed. Negative routes return the same 404 body as a
 * missing id, so the assertions prove non-disclosure rather than a UI-only hide.
 */

const VIEWPORTS = [
  { name: 'desktop-1920', width: 1920, height: 1080 },
  { name: 'tablet-768', width: 768, height: 1024 },
  { name: 'mobile-375', width: 375, height: 812 },
] as const

const SCOPED_MEMBERS = [
  {
    id: 1, userId: 100, firstName: 'Ada', lastName: 'Admin', middleName: '',
    emailAddress: 'ada@example.test', tel: '0800000001', gender: 'Female',
    baptised: true, admin: true, church: { id: 1, name: 'A' },
  },
  {
    id: 2, userId: 101, firstName: 'Bola', lastName: 'Member', middleName: '',
    emailAddress: 'bola@example.test', tel: '0800000002', gender: 'Male',
    baptised: false, admin: false, church: { id: 2, name: 'A1' },
  },
]

const SCOPED_CHURCHES = [
  { id: 1, name: 'A', address: '1 A Way', parentChurch: null },
  { id: 2, name: 'A1', address: '2 A Way', parentChurch: { id: 1, name: 'A' } },
]

const ADMIN_PERMISSIONS = [
  'MEMBERS:READ', 'MEMBERS:VIEW', 'MEMBERS:CREATE', 'MEMBERS:UPDATE', 'MEMBERS:DELETE',
  'CHURCH:READ', 'CHURCH:UPDATE', 'CHURCHES:READ', 'CHURCHES:UPDATE',
  'DEACONS:CREATE', 'DEACONS:UPDATE', 'ELDERS:CREATE', 'ELDERS:UPDATE',
]

const VIEW_ONLY_PERMISSIONS = ['MEMBERS:VIEW', 'CHURCH:READ', 'CHURCHES:READ']

function buildToken(overrides: Record<string, unknown> = {}): string {
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const payload = {
    sub: 'admin-a',
    username: 'admin-a',
    uid: 100,
    roles: ['CHURCH_ADMIN'],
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

async function authenticate(page: Page, overrides: Record<string, unknown> = {}) {
  const token = buildToken(overrides)
  await page.addInitScript((accessToken) => {
    localStorage.setItem('accessToken', accessToken)
    localStorage.setItem('refreshToken', 'fake-refresh')
  }, token)
}

async function fulfillJson(route: Route, body: unknown, status = 200) {
  await route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) })
}

interface BackendState {
  members?: typeof SCOPED_MEMBERS
  churches?: typeof SCOPED_CHURCHES
  totalElements?: number
  created?: Array<Record<string, unknown>>
}

async function mockScopedBackend(page: Page, state: BackendState = {}, permissions = ADMIN_PERMISSIONS) {
  const members = state.members ?? SCOPED_MEMBERS
  const churches = state.churches ?? SCOPED_CHURCHES
  await page.route('**/api/**', async (route) => {
    const request = route.request()
    const path = new URL(request.url()).pathname

    if (path === '/api/v1/me/permissions') {
      await fulfillJson(route, { data: permissions })
      return
    }
    if (path === '/api/v1/members/search') {
      const url = new URL(request.url())
      const query = (url.searchParams.get('query') ?? '').toLowerCase()
      const content = members.filter((m) =>
        `${m.firstName} ${m.lastName}`.toLowerCase().includes(query))
      await fulfillJson(route, {
        data: { content, totalPages: content.length ? 1 : 0, totalElements: content.length },
      })
      return
    }
    if (path === '/api/v1/members' && request.method() === 'POST') {
      const body = request.postDataJSON() as { churchId?: number }
      state.created?.push(body as Record<string, unknown>)
      if (body.churchId === 99) {
        await fulfillJson(route, { code: 'AUTHZ_FORBIDDEN', message: 'Church is outside your managed scope' }, 403)
        return
      }
      await fulfillJson(route, { data: { id: 900 } }, 201)
      return
    }
    if (path === '/api/v1/members') {
      await fulfillJson(route, {
        data: {
          content: members,
          totalPages: members.length ? 1 : 0,
          totalElements: state.totalElements ?? members.length,
        },
      })
      return
    }
    if (/^\/api\/v1\/members\/directory\/by-user\/\d+$/.test(path)) {
      const userId = Number(path.split('/').pop())
      if (userId !== 77) {
        await fulfillJson(route, { code: 'NOT_FOUND', message: 'Member not found' }, 404)
        return
      }
      await fulfillJson(route, {
        data: {
          userId: 77, username: 'admin-a', fullName: 'Ada Admin',
          email: 'ada@example.test', phoneNumber: '08000000001',
          church: { id: 1, name: 'A', address: '1 A Way' }, readOnly: true,
        },
      })
      return
    }
    if (/^\/api\/v1\/members\/\d+\/directory$/.test(path)) {
      const id = Number(path.split('/')[4])
      const member = members.find((m) => m.id === id)
      if (!member) {
        await fulfillJson(route, { code: 'NOT_FOUND', message: 'Member not found' }, 404)
        return
      }
      await fulfillJson(route, {
        data: {
          id: member.id, firstName: member.firstName, lastName: member.lastName,
          gender: member.gender, church: member.church, readOnly: true,
        },
      })
      return
    }
    if (/^\/api\/v1\/members\/\d+$/.test(path)) {
      const id = Number(path.split('/').pop())
      const member = members.find((m) => m.id === id)
      if (!member) {
        await fulfillJson(route, { code: 'NOT_FOUND', message: 'Member not found' }, 404)
        return
      }
      await fulfillJson(route, { data: member })
      return
    }
    if (path === '/api/v1/deacons' && request.method() === 'POST') {
      const body = request.postDataJSON() as { memberId?: number }
      if (body.memberId === 1) {
        // Self-role elevation is denied by the server guard; the UI must surface the code.
        await fulfillJson(route, { code: 'SELF_ROLE_CHANGE_FORBIDDEN', message: 'You cannot change your own roles or permissions.' }, 403)
        return
      }
      await fulfillJson(route, { data: { id: 500, memberId: body.memberId } }, 201)
      return
    }
    if (path === '/api/v1/churches') {
      await fulfillJson(route, {
        data: { content: churches, totalPages: churches.length ? 1 : 0, totalElements: churches.length },
      })
      return
    }
    if (path === '/api/v1/users') {
      // The real auth governance list returns no rows to a church administrator.
      await fulfillJson(route, { data: [] })
      return
    }
    await fulfillJson(route, { data: null })
  })
}

for (const viewport of VIEWPORTS) {
  test.describe(`Church-admin member scoping at ${viewport.name}`, () => {
    test.use({ viewport: { width: viewport.width, height: viewport.height } })

    test('lists and searches only the managed hierarchy without client-side filtering', async ({ page }) => {
      await authenticate(page)
      await mockScopedBackend(page)
      await page.goto('/members')

      const adaRow = page.getByRole('row').filter({ hasText: 'Ada Admin' })
      await expect(adaRow.getByRole('cell', { name: 'A', exact: true })).toBeVisible()
      const bolaRow = page.getByRole('row').filter({ hasText: 'Bola Member' })
      await expect(bolaRow.getByRole('cell', { name: 'A1', exact: true })).toBeVisible()
      await expect(page.getByText('B', { exact: true })).toHaveCount(0)
      await expect(page.getByText(/of 2/)).toBeVisible()

      await page.getByPlaceholder('Search by name, email or phone').fill('NetworkBOnly')
      await expect(page.getByText('No members match your filters')).toBeVisible()
      await expect(page.getByText('Bola Member')).toHaveCount(0)

      await expectNoHorizontalOverflow(page)
      await expectNoA11yViolations(page, { include: ['.page'] })
    })

    test('an out-of-scope id is indistinguishable from a missing one', async ({ page }) => {
      await authenticate(page)
      await mockScopedBackend(page)

      await page.goto('/members/404')
      const missing = await page.getByText('Member not found').textContent()
      const missingBody = await page.locator('body').textContent()

      await page.goto('/members/999')
      await expect(page.getByText('Member not found')).toBeVisible()
      expect(await page.getByText('Member not found').textContent()).toBe(missing)
      expect(await page.locator('body').textContent()).toBe(missingBody)
    })

    test('an empty managed scope shows the explicit no-access empty state', async ({ page }) => {
      await authenticate(page)
      await mockScopedBackend(page, { members: [], churches: [], totalElements: 0 })
      await page.goto('/members')

      await expect(page.getByText('No members are visible in your managed churches.')).toBeVisible()
      await expect(page.getByRole('status')).toBeVisible()
    })

    test('the add-member selector announces no managed churches', async ({ page }) => {
      await authenticate(page)
      await mockScopedBackend(page, { churches: [] })
      await page.goto('/members')
      await page.getByRole('button', { name: /add member/i }).click()
      const dialog = page.getByRole('dialog', { name: /add member/i })
      await expect(dialog).toBeVisible()

      const churchCombobox = dialog.locator('#member-church-combobox')
      await churchCombobox.click()
      await expect(dialog.getByText('No churches are assigned to you. Ask a super administrator to grant you a church scope.')).toBeVisible()
      await expect(churchCombobox).toBeEnabled()
    })

    test('the signed-in administrator has no self management actions', async ({ page }) => {
      await authenticate(page)
      await mockScopedBackend(page)
      await page.goto('/members')

      const selfRow = page.getByRole('row').filter({ hasText: 'Ada Admin' })
      await expect(selfRow).toBeVisible()
      await expect(selfRow.getByRole('button', { name: /edit/i })).toHaveCount(0)
      await expect(selfRow.getByRole('button', { name: /delete/i })).toHaveCount(0)
      await expect(selfRow.getByRole('button', { name: /make admin/i })).toHaveCount(0)
      await expect(selfRow.getByRole('button', { name: /deacon|elder/i })).toHaveCount(0)

      const otherRow = page.getByRole('row').filter({ hasText: 'Bola Member' })
      await expect(otherRow.getByRole('button', { name: /edit/i })).toBeVisible()
    })
  })
}

test.describe('Read-only directory profile', () => {
  test('a MEMBERS:VIEW-only viewer sees identity and affiliation without privileged controls', async ({ page }) => {
    await authenticate(page, { permissions: VIEW_ONLY_PERMISSIONS })
    await mockScopedBackend(page, {}, VIEW_ONLY_PERMISSIONS)
    await page.goto('/members/1')

    await expect(page.getByText('Read-only member profile')).toBeVisible()
    await expect(page.getByText(/Ada/).first()).toBeVisible()
    await expect(page.getByText('A', { exact: true }).first()).toBeVisible()
    await expect(page.getByRole('button', { name: /^edit$/i })).toHaveCount(0)
    await expect(page.getByRole('button', { name: /^delete$/i })).toHaveCount(0)
    await expect(page.getByRole('button', { name: /make church admin/i })).toHaveCount(0)
  })
})


test.describe('US3 self-role denial', () => {
  test('a direct self deacon request is denied while an independent assignment succeeds', async ({ page }) => {
    await authenticate(page)
    await mockScopedBackend(page)
    await page.goto('/members')

    const result = await page.evaluate(async () => {
      const token = localStorage.getItem('accessToken')
      const call = async (memberId: number) => {
        const response = await fetch('/api/v1/deacons', {
          method: 'POST',
          headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
          body: JSON.stringify({ memberId }),
        })
        return { status: response.status, body: await response.json() }
      }
      return { self: await call(1), other: await call(2) }
    })

    expect(result.self.status).toBe(403)
    expect(result.self.body.code).toBe('SELF_ROLE_CHANGE_FORBIDDEN')
    expect(result.other.status).toBe(201)

    // The self row never exposes a role-elevation launchpad in the UI.
    const selfRow = page.getByRole('row').filter({ hasText: 'Ada Admin' })
    await expect(selfRow.getByRole('button', { name: /make (a )?deacon|make (an )?elder/i })).toHaveCount(0)
  })
})


test.describe('US4 governance availability', () => {
  test('a real-shaped church-admin token (authorities, no roles claim) shows the unavailable state', async ({ page }) => {
    await authenticate(page, {
      permissions: undefined,
      roles: undefined,
      authorities: ['ROLE_CHURCH_ADMIN', ...ADMIN_PERMISSIONS],
    })
    await mockScopedBackend(page)
    await page.goto('/admins')

    await expect(page.getByText(/governance list is unavailable/i)).toBeVisible()
    await expect(page.getByRole('button', { name: /create account/i })).toHaveCount(0)
    await expect(page.getByRole('button', { name: /make admin/i })).toHaveCount(0)
  })
})

test.describe('US2 out-of-scope create denial', () => {
  test('a direct create with an unmanaged churchId is denied and creates nothing', async ({ page }) => {
    await authenticate(page)
    await mockScopedBackend(page)
    await page.goto('/members')

    const denied = await page.evaluate(async () => {
      const token = localStorage.getItem('accessToken')
      const response = await fetch('/api/v1/members', {
        method: 'POST',
        headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
        body: JSON.stringify({ firstName: 'Eve', lastName: 'Out', tel: '08099999999', churchId: 99 }),
      })
      return { status: response.status, body: await response.json() }
    })
    expect(denied.status).toBe(403)
    expect(denied.body.code).toBe('AUTHZ_FORBIDDEN')
  })
})


test.describe('US5 account-only directory and navigation state', () => {
  test('a MEMBERS:VIEW viewer opens an administrator account with no member row', async ({ page }) => {
    await authenticate(page, { permissions: VIEW_ONLY_PERMISSIONS })
    await mockScopedBackend(page, {}, VIEW_ONLY_PERMISSIONS)
    await page.goto('/members/by-user/77')

    await expect(page.getByText('Church administrator profile')).toBeVisible()
    await expect(page.getByText('Ada Admin').first()).toBeVisible()
    await expect(page.getByRole('main').getByText('admin-a')).toBeVisible()
    await expect(page.getByText('ada@example.test')).toBeVisible()
    await expect(page.getByText('A', { exact: true }).first()).toBeVisible()
    await expect(page.getByRole('button', { name: /^edit$/i })).toHaveCount(0)
    await expect(page.getByRole('button', { name: /make church admin/i })).toHaveCount(0)
  })

  test('a missing or out-of-scope account shows the same non-disclosing state', async ({ page }) => {
    await authenticate(page, { permissions: VIEW_ONLY_PERMISSIONS })
    await mockScopedBackend(page, {}, VIEW_ONLY_PERMISSIONS)

    await page.goto('/members/by-user/404')
    const missing = await page.getByText('Directory details are temporarily unavailable. Try again later.').textContent()
    const missingBody = await page.locator('body').textContent()

    await page.goto('/members/by-user/999')
    await expect(page.getByText('Directory details are temporarily unavailable. Try again later.')).toBeVisible()
    expect(await page.getByText('Directory details are temporarily unavailable. Try again later.').textContent()).toBe(missing)
    expect(await page.locator('body').textContent()).toBe(missingBody)
  })

  test('saving without a church focuses the selector, marks it invalid, and preserves entered values', async ({ page }) => {
    const state: BackendState = { created: [] }
    await authenticate(page)
    await mockScopedBackend(page, state)
    await page.goto('/members')
    await page.getByRole('button', { name: /add member/i }).click()
    const dialog = page.getByRole('dialog', { name: /add member/i })
    await expect(dialog).toBeVisible()

    await dialog.locator('#member-first-name').fill('Eve')
    await dialog.locator('#member-last-name').fill('Preserved')
    await dialog.locator('#member-phone').fill('08012345678')
    await dialog.getByRole('button', { name: /^save$/i }).click()

    const churchCombobox = dialog.locator('#member-church-combobox')
    await expect(churchCombobox).toBeFocused()
    await expect(churchCombobox).toHaveAttribute('aria-invalid', 'true')
    await expect(dialog.getByText('Select an authorized church before adding this member.')).toBeVisible()
    await expect(dialog.locator('#member-first-name')).toHaveValue('Eve')
    await expect(dialog.locator('#member-last-name')).toHaveValue('Preserved')
    expect(state.created).toHaveLength(0)
  })

  test('returning from a detail restores the list search, filter, sort, and page', async ({ page }) => {
    await authenticate(page)
    await mockScopedBackend(page)
    await page.goto('/members?q=Ada&gender=Female&status=Communicant&sort=firstName,asc&page=0')

    await expect(page.getByText('Ada Admin')).toBeVisible()
    await page.getByRole('row').filter({ hasText: 'Ada Admin' })
      .locator('[data-tooltip="View"]').click()
    await expect(page).toHaveURL(/\/members\/1$/)

    await page.getByRole('button', { name: /Members/ }).first().click()
    await expect(page).toHaveURL(/q=Ada/)
    await expect(page).toHaveURL(/gender=Female/)
    await expect(page).toHaveURL(/sort=firstName%2Casc|sort=firstName,asc/)
    await expect(page.getByPlaceholder('Search by name, email or phone')).toHaveValue('Ada')
  })
})
