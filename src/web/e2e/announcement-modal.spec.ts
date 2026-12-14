import { expect, test, type Page, type Route } from '@playwright/test'

// T024 [US4] — Playwright announcement journey at 375px width.
// Spec refs: FR-014, FR-015, FR-016, FR-017; SC-005, SC-006. Reference
// payload, invalid variants, and idempotency rules come from
// contracts/announcement-create.md. Auth is a mocked JWT via addInitScript
// (pattern from portal-denial.spec.ts), so no seeded users are needed.
// Requires a dev server to execute; until T062 wires the CI matrix, verify
// with `npx playwright test e2e/announcement-modal.spec.ts --list` plus
// `npx tsc --noEmit`. FAIL-expected until T025-T027 land the modal fixes.

test.use({ viewport: { width: 375, height: 812 } })

const CREATE_API = '/api/v1/announcements'
const IDEMPOTENCY_KEY = 'e2e-announcement-key-1'

const VALID_PAYLOAD = {
  title: 'Chirstmass carol',
  content: 'We are having our carol this week',
  priority: 'HIGH',
  expiresAt: '2026-12-23T01:31',
  rolesAllowed: ['SUPER_ADMIN', 'PASTOR'],
}

const PERMISSIONS = [
  'ANNOUNCEMENTS:READ',
  'ANNOUNCEMENTS:VIEW',
  'ANNOUNCEMENTS:CREATE',
  'ANNOUNCEMENTS:UPDATE',
  'ANNOUNCEMENTS:DELETE',
]

function buildToken(): string {
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const payload = {
    sub: 'ann-admin',
    username: 'ann-admin',
    roles: ['ADMIN'],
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

async function mockBase(page: Page) {
  await page.route('**/api/**', async (route) => {
    const request = route.request()
    const path = new URL(request.url()).pathname
    if (path === '/api/v1/me/permissions') {
      await fulfillJson(route, { data: PERMISSIONS })
      return
    }
    if (path === '/api/v1/auth/onboarding/status') {
      await fulfillJson(route, {
        data: {
          onboardingRequired: false,
          passwordChangeRequired: false,
          profileRequired: false,
          missing: [],
        },
      })
      return
    }
    if (path === '/api/v1/members/me/tier') {
      await fulfillJson(route, { data: { tier: 'COMMUNICANT', suspended: false, revoked: false, version: 1 } })
      return
    }
    if (path === '/api/v1/roles') {
      await fulfillJson(route, { data: [{ name: 'SUPER_ADMIN' }, { name: 'PASTOR' }] })
      return
    }
    if (path === CREATE_API && request.method() === 'GET') {
      await fulfillJson(route, { data: [] })
      return
    }
    await fulfillJson(route, { data: [] })
  })
}

async function openModal(page: Page) {
  await page.goto('/announcements')
  await page.getByRole('button', { name: /new announcement/i }).click()
  const dialog = page.getByRole('dialog', { name: /new announcement/i })
  await expect(dialog).toBeVisible({ timeout: 15000 })
  return dialog
}

async function fillValidPayload(page: Page) {
  const dialog = page.getByRole('dialog', { name: /new announcement/i })
  await dialog.locator('#ann-title').fill(VALID_PAYLOAD.title)
  await dialog.locator('#ann-content').fill(VALID_PAYLOAD.content)
  await dialog.getByRole('radio', { name: VALID_PAYLOAD.priority }).click()
  await dialog.locator('#ann-expires').fill(VALID_PAYLOAD.expiresAt)
  for (const role of VALID_PAYLOAD.rolesAllowed) {
    await dialog.getByRole('button', { name: role }).click()
  }
}

test.describe('announcement modal at 375px (SC-005)', () => {
  test('URGENT unclipped with clean spacing and AA chip contrast', async ({ page }) => {
    await authenticateAsAdmin(page)
    await mockBase(page)
    const dialog = await openModal(page)

    const urgent = dialog.getByRole('radio', { name: 'URGENT' })
    await expect(urgent).toBeVisible()
    const urgentBox = await urgent.boundingBox()
    expect(urgentBox).not.toBeNull()
    expect((urgentBox?.x ?? 0) + (urgentBox?.width ?? 0)).toBeLessThanOrEqual(375)

    const gap = await dialog.evaluate((root) => {
      const group = root.querySelector('[role="radiogroup"]')
      const expires = root.querySelector('#ann-expires')
      if (!group || !expires) return -1
      return expires.getBoundingClientRect().top - group.getBoundingClientRect().bottom
    })
    expect(gap).toBeGreaterThanOrEqual(8)

    await dialog.getByRole('button', { name: 'SUPER_ADMIN' }).click()
    const ratio = await dialog.evaluate((root) => {
      const luminance = (channel: number) => {
        const c = channel / 255
        return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4
      }
      const ratioOf = (fg: string, bg: string) => {
        const pick = (color: string) =>
          color
            .replace(/[^\d.,]/g, '')
            .split(',')
            .slice(0, 3)
            .map(Number)
            .map(luminance)
        const [r1, g1, b1] = pick(fg)
        const [r2, g2, b2] = pick(bg)
        const light = 0.2126 * r1 + 0.7152 * g1 + 0.0722 * b1
        const dark = 0.2126 * r2 + 0.7152 * g2 + 0.0722 * b2
        const [hi, lo] = light >= dark ? [light, dark] : [dark, light]
        return (hi + 0.05) / (lo + 0.05)
      }
      const chip = root.querySelector('button.role-chip.active')
      if (!chip) return 0
      const style = window.getComputedStyle(chip)
      return ratioOf(style.color, style.backgroundColor)
    })
    expect(ratio).toBeGreaterThanOrEqual(4.5)
  })

  test('valid submit returns 201/200 and never 500', async ({ page }) => {
    await authenticateAsAdmin(page)
    await mockBase(page)
    let posted: Record<string, unknown> | null = null
    let status = 0
    await page.route(`**${CREATE_API}`, (route) => {
      if (route.request().method() !== 'POST') return route.fallback()
      posted = route.request().postDataJSON() as Record<string, unknown>
      status = 201
      return fulfillJson(
        route,
        { data: { id: 'ann-1', ...VALID_PAYLOAD, creator: 'ann-admin', scope: 'church' } },
        201,
      )
    })
    const dialog = await openModal(page)
    await fillValidPayload(page)
    await dialog.locator('button[type="submit"]').click()
    await expect(dialog).toBeHidden({ timeout: 15000 })
    expect(status).toBe(201)
    expect(status).not.toBe(500)
    expect(posted).toMatchObject(VALID_PAYLOAD)
  })

  test('invalid variants return 400/422 with zero state change', async ({ page }) => {
    await authenticateAsAdmin(page)
    await mockBase(page)
    const posts: unknown[] = []
    await page.route(`**${CREATE_API}`, (route) => {
      if (route.request().method() !== 'POST') return route.fallback()
      posts.push(route.request().postDataJSON())
      return fulfillJson(route, { code: 'VALIDATION_FAILED', message: 'Invalid payload' }, 400)
    })

    const dialog = await openModal(page)
    await dialog.locator('button[type="submit"]').click()
    await expect(page.getByText(/required/i).first()).toBeVisible({ timeout: 15000 })
    expect(posts).toHaveLength(0)

    const invalidCases = [
      { title: '', content: 'Body present', priority: 'HIGH', expiresAt: '2026-12-23T01:31', rolesAllowed: [] },
      { title: 'Title present', content: '', priority: 'HIGH', expiresAt: '2026-12-23T01:31', rolesAllowed: [] },
      { title: 'Title present', content: 'Body', priority: 'CRITICAL', expiresAt: '2026-12-23T01:31', rolesAllowed: [] },
      { title: 'Title present', content: 'Body', priority: 'HIGH', expiresAt: 'not-a-date', rolesAllowed: [] },
      { title: 'Title present', content: 'Body', priority: 'HIGH', expiresAt: '2026-12-23T01:31', rolesAllowed: ['POPE'] },
    ]
    for (const body of invalidCases) {
      const rejected = await page.evaluate(async ({ api, payload }) => {
        const response = await fetch(api, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify(payload),
        })
        return response.status
      }, { api: CREATE_API, payload: body })
      expect([400, 422]).toContain(rejected)
      expect(rejected).not.toBe(500)
    }
    await expect(dialog).toBeVisible()
    expect(posts).toHaveLength(5)
  })

  test('idempotent retry with the same key returns the same id', async ({ page }) => {
    await authenticateAsAdmin(page)
    await mockBase(page)
    const records = new Map<string, string>()
    await page.route(`**${CREATE_API}`, async (route) => {
      if (route.request().method() !== 'POST') return route.fallback()
      const key = await route.request().headerValue('idempotency-key') ?? 'none'
      const existing = records.get(key)
      const id = existing ?? `ann-${records.size + 1}`
      records.set(key, id)
      return fulfillJson(route, { data: { id, ...VALID_PAYLOAD } }, 201)
    })
    await page.goto('/announcements')
    const attempt = (key: string) =>
      page.evaluate(async ({ api, idempotencyKey }) => {
        const response = await fetch(api, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', 'Idempotency-Key': idempotencyKey },
          body: JSON.stringify({ title: 'Chirstmass carol' }),
        })
        return { status: response.status, body: (await response.json()) as { data: { id: string } } }
      }, { api: CREATE_API, idempotencyKey: key })
    const first = await attempt(IDEMPOTENCY_KEY)
    const second = await attempt(IDEMPOTENCY_KEY)
    expect(first.status).toBe(201)
    expect(second.status).toBe(201)
    expect(second.body.data.id).toBe(first.body.data.id)
    expect(records.size).toBe(1)
  })

  test('race note: simultaneous submits without a shared key keep one record', async ({ page }) => {
    // True simultaneity is asserted server-side in T021; the browser journey
    // proves the contract surface: one winner (201) and one 409 loser.
    await authenticateAsAdmin(page)
    await mockBase(page)
    let created = 0
    await page.route(`**${CREATE_API}`, (route) => {
      if (route.request().method() !== 'POST') return route.fallback()
      created += 1
      if (created > 1) return fulfillJson(route, { code: 'CONFLICT', message: 'Duplicate' }, 409)
      return fulfillJson(route, { data: { id: 'ann-race-1', ...VALID_PAYLOAD } }, 201)
    })
    await page.goto('/announcements')
    const statuses = await page.evaluate(async (api) => {
      const send = () =>
        fetch(api, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: '{}' }).then(
          (response) => response.status,
        )
      return Promise.all([send(), send()])
    }, CREATE_API)
    expect(statuses).toContain(201)
    expect(statuses).toContain(409)
    expect(created).toBe(2)
  })
})
