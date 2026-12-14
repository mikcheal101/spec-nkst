import { expect, type Locator, type Page, type Route } from '@playwright/test'

/**
 * Shared Baptism toggle fixtures for member-baptism.spec.ts (T050 [US5]).
 *
 * Mock auth/backend, viewport list, dialog locators and clipping assertions
 * live here so the spec stays under the 300-line test ceiling without any
 * change to test semantics.
 */

export const VIEWPORTS = [
  { name: 'mobile-375x812', width: 375, height: 812 },
  { name: 'tablet-768x1024', width: 768, height: 1024 },
  { name: 'desktop-1280x900', width: 1280, height: 900 },
] as const

const PERMISSIONS = [
  'MEMBERS:READ',
  'MEMBERS:CREATE',
  'MEMBERS:UPDATE',
  'MEMBERS:DELETE',
  'CHURCHES:READ',
]

const MEMBERS = [
  {
    id: 1,
    firstName: 'Ada',
    lastName: 'Lovelace',
    middleName: '',
    emailAddress: 'ada@example.test',
    tel: '233241234567',
    gender: 'Female',
    address: '1 Analytical Way',
    baptised: true,
    admin: false,
    church: { id: 1, name: 'Grace Chapel' },
  },
]

const CHURCHES = [
  { id: 1, name: 'Grace Chapel', address: '1 Grace Way' },
  { id: 2, name: 'A very long authorized church name that must wrap cleanly', address: '2 Long Name Road' },
]

function buildToken(): string {
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const payload = {
    sub: 'super-admin',
    username: 'super-admin',
    roles: ['SUPER_ADMIN'],
    permissions: PERMISSIONS,
    sec_state_v: 1,
    must_change_password: false,
    onboarding_required: false,
    onboarding_missing: [] as string[],
    cred_state: 'ACTIVE',
    cred_epoch: 0,
  }
  return `${encode({ alg: 'HS256', typ: 'JWT' })}.${encode(payload)}.sig`
}

export async function authenticate(page: Page) {
  const token = buildToken()
  await page.addInitScript((accessToken) => {
    localStorage.setItem('accessToken', accessToken)
    localStorage.setItem('refreshToken', 'fake-refresh')
  }, token)
}

async function fulfillJson(route: Route, body: unknown, status = 200) {
  await route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) })
}

export async function mockBackend(page: Page) {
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
      await fulfillJson(route, {
        data: { tier: 'COMMUNICANT', suspended: false, revoked: false, version: 1 },
      })
      return
    }
    if (path === '/api/v1/members' && request.method() === 'GET') {
      await fulfillJson(route, {
        data: { content: MEMBERS, totalPages: 1, totalElements: MEMBERS.length },
      })
      return
    }
    if (path === '/api/v1/churches') {
      await fulfillJson(route, {
        data: { content: CHURCHES, totalPages: 1, totalElements: CHURCHES.length },
      })
      return
    }
    await fulfillJson(route, { data: null })
  })
}

export async function openAddMemberDialog(page: Page) {
  await page.goto('/members')
  const addMember = page.getByRole('button', { name: /add member/i })
  await expect(addMember).toBeVisible()
  await addMember.click()
  const dialog = page.getByRole('dialog', { name: /add member/i })
  await expect(dialog).toBeVisible()
  return dialog
}

/** The single Baptism toggle, located by exact switch role across the T051 refactor. */
export function baptismToggle(dialog: Locator) {
  return dialog.getByRole('switch', { name: /^baptised$/i })
}

export async function expectSingleToggle(dialog: Locator) {
  await expect(baptismToggle(dialog)).toHaveCount(1)
}

/** Fails when any block-level Baptism text node clips inside its own box. */
export async function expectNoClippedBaptismText(dialog: Locator) {
  const clipped = await dialog.evaluate((root) => {
    const candidates = Array.from(root.querySelectorAll('h4, label, span'))
    return candidates
      .filter((element) => {
        const target = element as HTMLElement
        const style = window.getComputedStyle(target)
        if (style.display === 'none' || style.visibility === 'hidden') return false
        if (style.display === 'inline') return false
        const rect = target.getBoundingClientRect()
        if (rect.width === 0 || rect.height === 0) return false
        return target.scrollWidth > target.clientWidth + 1
      })
      .map((element) => (element.textContent ?? '').trim().slice(0, 60))
  })
  expect(clipped).toEqual([])
}
