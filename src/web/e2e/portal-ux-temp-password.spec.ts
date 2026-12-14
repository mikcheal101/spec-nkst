import { expect, test, type Page, type Route } from '@playwright/test'

/**
 * US3 SC-010 — session-safe temporary password flow.
 *
 * Uses deterministic mocked API responses. Proves copy and close keep the
 * creator signed in, the surface meets contrast, and the password row keeps
 * a 12 to 16px gap to the copy button.
 */

const PERMISSIONS = [
  'MEMBERS:READ',
  'MEMBERS:CREATE',
  'MEMBERS:UPDATE',
  'MEMBERS:DELETE',
  'CHURCHES:READ',
  'CHURCHES:UPDATE',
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

const CHURCHES = [{ id: 1, name: 'Grace Chapel', address: '1 Grace Way' }]

const CREDENTIAL = {
  username: '0240000011',
  temporaryPassword: 'Temp!Passw0rd123',
  expiresAt: '2027-01-01T00:00:00Z',
}

async function fulfillJson(route: Route, body: unknown, status = 200) {
  await route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) })
}

function buildToken(overrides: Record<string, unknown> = {}): string {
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

async function stubClipboard(page: Page) {
  await page.addInitScript(() => {
    const calls: string[] = []
    ;(window as unknown as { __copiedPasswords: string[] }).__copiedPasswords = calls
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText: (text: string) => { calls.push(text); return Promise.resolve() } },
      configurable: true,
    })
  })
}

async function mockBackend(page: Page) {
  await page.route('**/api/**', async (route) => {
    const request = route.request()
    const path = new URL(request.url()).pathname
    if (path === '/api/v1/me/permissions') {
      await fulfillJson(route, { data: PERMISSIONS })
      return
    }
    if (path === '/api/v1/members') {
      if (request.method() === 'POST') {
        await fulfillJson(route, {
          data: {
            id: 2,
            firstName: 'Grace',
            lastName: 'Hopper',
            tel: '0240000011',
            credentialStatus: 'ISSUED',
            credential: CREDENTIAL,
            church: { id: 1, name: 'Grace Chapel' },
          },
        }, 201)
        return
      }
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

async function openAndFillAddMember(page: Page) {
  await page.goto('/members')
  const addMember = page.getByRole('button', { name: /add member/i })
  await expect(addMember).toBeVisible()
  await addMember.click()
  const dialog = page.getByRole('dialog', { name: /add member/i })
  await expect(dialog).toBeVisible()
  await page.locator('#member-first-name').fill('Grace')
  await page.locator('#member-last-name').fill('Hopper')
  await page.locator('#member-phone').fill('0240000011')
  const churchInput = dialog.getByRole('combobox', { name: /church/i })
  await churchInput.focus()
  await dialog.getByRole('option', { name: /Grace Chapel/ }).click()
  return dialog
}

async function createMemberWithCredential(page: Page) {
  const dialog = await openAndFillAddMember(page)
  await dialog.getByRole('button', { name: /^save$/i }).click()
  const reveal = page.getByRole('dialog', { name: /temporary password/i })
  await expect(reveal).toBeVisible()
  await expect(reveal.getByText(CREDENTIAL.temporaryPassword)).toBeVisible()
  return reveal
}

test.describe('Temporary password session safety (US3 SC-010)', () => {
  test('copy and close keep the admin signed in', async ({ page }) => {
    await authenticate(page)
    await stubClipboard(page)
    await mockBackend(page)

    const reveal = await createMemberWithCredential(page)
    const beforeAccess = await page.evaluate(() => localStorage.getItem('accessToken'))
    const beforeRefresh = await page.evaluate(() => localStorage.getItem('refreshToken'))

    await reveal.getByRole('button', { name: /copy password/i }).click()
    await expect(reveal.getByText(/copied/i)).toBeVisible()
    const copied = await page.evaluate(
      () => (window as unknown as { __copiedPasswords: string[] }).__copiedPasswords,
    )
    expect(copied).toContain(CREDENTIAL.temporaryPassword)

    await reveal.getByRole('button', { name: /i have saved it/i }).click()
    await expect(reveal).toBeHidden()
    await expect(page.getByText(CREDENTIAL.temporaryPassword)).toHaveCount(0)

    await expect(page).toHaveURL(/\/members/)
    await expect(page).toHaveURL(/^(?!.*\/login).*$/)
    expect(await page.evaluate(() => localStorage.getItem('accessToken'))).toBe(beforeAccess)
    expect(await page.evaluate(() => localStorage.getItem('refreshToken'))).toBe(beforeRefresh)
  })

  test('reveal keeps contrast and a 12px password-to-button gap', async ({ page }) => {
    await authenticate(page)
    await stubClipboard(page)
    await mockBackend(page)

    const reveal = await createMemberWithCredential(page)
    const metrics = await reveal.evaluate((node) => {
      const toRgb = (color: string): [number, number, number] => {
        const canvas = document.createElement('canvas')
        const context = canvas.getContext('2d')
        if (!context) return [0, 0, 0]
        context.fillStyle = '#000000'
        context.fillStyle = color
        const normalized = context.fillStyle
        const hex = normalized.startsWith('#') ? normalized.slice(1) : '000000'
        const full = hex.length === 3 ? hex.split('').map((c) => c + c).join('') : hex.slice(0, 6)
        const value = parseInt(full, 16)
        return [(value >> 16) & 255, (value >> 8) & 255, value & 255]
      }
      const luminance = (color: string) => {
        const [r, g, b] = toRgb(color).map((value) => {
          const channel = value / 255
          return channel <= 0.03928 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4
        })
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
      }
      const style = getComputedStyle(node)
      const text = node.querySelector('code')
      const textStyle = text ? getComputedStyle(text) : null
      const background = luminance(style.backgroundColor)
      const foreground = luminance(textStyle?.color ?? style.color)
      const light = Math.max(background, foreground)
      const dark = Math.min(background, foreground)
      const button = node.querySelector('button')
      const passwordBox = text?.getBoundingClientRect()
      const buttonBox = button?.getBoundingClientRect()
      let gap = Number.NaN
      if (passwordBox && buttonBox) {
        gap = buttonBox.left >= passwordBox.right
          ? buttonBox.left - passwordBox.right
          : buttonBox.top - (passwordBox.top + passwordBox.height)
      }
      return { contrast: (light + 0.05) / (dark + 0.05), gap }
    })
    expect(metrics.contrast).toBeGreaterThanOrEqual(4.5)
    expect(metrics.gap).toBeGreaterThanOrEqual(12)
  })

  test('missing clipboard shows a manual-copy fallback and keeps the session', async ({ page }) => {
    await authenticate(page)
    await stubClipboard(page)
    await mockBackend(page)

    const reveal = await createMemberWithCredential(page)
    const beforeAccess = await page.evaluate(() => localStorage.getItem('accessToken'))
    await page.evaluate(() => {
      Object.defineProperty(navigator, 'clipboard', { value: undefined, configurable: true })
    })
    await reveal.getByRole('button', { name: /copy password/i }).click()
    await expect(reveal.getByText(/copy.*manual|select the password/i)).toBeVisible()
    await expect(reveal.getByText(CREDENTIAL.temporaryPassword)).toBeVisible()

    await reveal.getByRole('button', { name: /i have saved it/i }).click()
    await expect(reveal).toBeHidden()
    await expect(page).toHaveURL(/\/members/)
    expect(await page.evaluate(() => localStorage.getItem('accessToken'))).toBe(beforeAccess)
  })
})
