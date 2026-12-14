import { expect, test, type Page, type Route } from '@playwright/test'

// T019 — US2 phone-first member contact journey (mocked network, no live stack).
// Phone is required. Email is optional and normalizes to null in the payload.

function buildToken(): string {
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const payload = {
    sub: 'member-contact-user',
    username: 'member-contact-user',
    roles: ['SUPER_ADMIN'],
    permissions: [
      'MEMBERS:READ',
      'MEMBERS:VIEW',
      'MEMBERS:CREATE',
      'MEMBERS:UPDATE',
      'MEMBERS:DELETE',
      'CHURCHES:READ',
      'CHURCH:READ',
    ],
    sec_state_v: 1,
    must_change_password: false,
    onboarding_required: false,
    onboarding_missing: [] as string[],
    cred_state: 'ACTIVE',
    cred_epoch: 1,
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

const emptyPage = {
  content: [],
  totalElements: 0,
  totalPages: 0,
  number: 0,
  size: 12,
  first: true,
  last: true,
  empty: true,
}

const churchesPage = {
  ...emptyPage,
  content: [{ id: 1, name: 'Test Church', address: '1 Test Way' }],
  totalElements: 1,
  totalPages: 1,
  empty: false,
}

async function mockBase(page: Page) {
  await page.route('**/api/v1/me/permissions', (route) =>
    fulfillJson(route, {
      data: [
        'MEMBERS:READ',
        'MEMBERS:VIEW',
        'MEMBERS:CREATE',
        'MEMBERS:UPDATE',
        'MEMBERS:DELETE',
        'CHURCHES:READ',
        'CHURCH:READ',
      ],
    }),
  )
  await page.route('**/api/v1/auth/onboarding/status', (route) =>
    fulfillJson(route, {
      data: { onboardingRequired: false, passwordChangeRequired: false, profileRequired: false, missing: [] },
    }),
  )
  await page.route('**/api/v1/members/me/tier', (route) =>
    fulfillJson(route, { data: { tier: 'COMMUNICANT', suspended: false, revoked: false, version: 1 } }),
  )
  await page.route('**/api/v1/churches**', (route) =>
    fulfillJson(route, { data: route.request().method() === 'GET' ? churchesPage : {} }),
  )
}

async function openAddForm(page: Page) {
  await page.goto('/members')
  await expect(page.getByRole('heading', { name: /member/i }).first()).toBeVisible({ timeout: 15000 })
  await page.getByRole('button', { name: /add member/i }).click()
  await expect(page.getByLabel(/first name/i)).toBeVisible()
}

async function chooseChurch(page: Page) {
  await page.getByRole('combobox', { name: 'Church *', exact: true }).click()
  await page.getByRole('option', { name: /test church/i }).click()
}

test.describe('member contact phone-first create (US2)', () => {
  test('labels mark phone required and email optional', async ({ page }) => {
    await authenticate(page)
    await mockBase(page)
    await page.route('**/api/v1/members**', (route) => fulfillJson(route, { data: emptyPage }))
    await openAddForm(page)

    const phoneLabel = page.locator('label', { hasText: /^Phone/ })
    await expect(phoneLabel.first()).toContainText('*')
    const emailLabel = page.locator('label', { hasText: /^Email/ })
    await expect(emailLabel.first()).not.toContainText('*')
  })

  test('blank phone blocks submit with an inline error and no request', async ({ page }) => {
    await authenticate(page)
    await mockBase(page)
    let posted = 0
    await page.route('**/api/v1/members**', (route) => {
      if (route.request().method() === 'POST') {
        posted += 1
        return fulfillJson(route, { data: {} }, 201)
      }
      return fulfillJson(route, { data: emptyPage })
    })
    await openAddForm(page)

    await page.getByLabel(/first name/i).fill('Ada')
    await page.getByLabel(/last name/i).fill('Lovelace')
    await chooseChurch(page)
    await page.locator('form').first().evaluate((form: HTMLFormElement) => form.requestSubmit())

    await expect(page.getByText(/phone number is required/i).first()).toBeVisible()
    expect(posted).toBe(0)
  })

  test('valid phone with blank email creates the member with null email', async ({ page }) => {
    await authenticate(page)
    await mockBase(page)
    let postedBody: Record<string, unknown> | null = null
    await page.route('**/api/v1/members**', (route) => {
      if (route.request().method() === 'POST') {
        postedBody = (route.request().postDataJSON() ?? {}) as Record<string, unknown>
        const body = postedBody as Record<string, unknown>
        return fulfillJson(
          route,
          {
            data: {
              id: 7,
              firstName: body.firstName,
              lastName: body.lastName,
              tel: body.tel,
              emailAddress: null,
              credentialStatus: 'PENDING',
              credential: null,
              userId: null,
              church: { id: 1, name: 'Test Church' },
            },
          },
          201,
        )
      }
      return fulfillJson(route, { data: emptyPage })
    })
    await openAddForm(page)

    await page.getByLabel(/first name/i).fill('Ada')
    await page.getByLabel(/last name/i).fill('Lovelace')
    await page.getByLabel(/^Phone/i).fill('08012345678')
    await chooseChurch(page)
    await page.locator('form').first().evaluate((form: HTMLFormElement) => form.requestSubmit())

    await expect(page.getByText(/was added/i).first()).toBeVisible({ timeout: 15000 })
    expect(postedBody).not.toBeNull()
    expect((postedBody as unknown as Record<string, unknown>).tel).toBe('08012345678')
    expect((postedBody as unknown as Record<string, unknown>).emailAddress).toBeNull()
  })
})
