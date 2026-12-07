import { expect, test, type Page, type Route } from '@playwright/test'

/**
 * US5 (T041) — CTA-identification spot-check script for /admins.
 *
 * Participant brief (for human trials): "Without using search or help, show
 * where you would start to invite a new admin, then say what will happen when
 * you continue." Success per SC-005: locate the action without guidance and
 * correctly describe what it does before confirming.
 *
 * The automated trials below run that same script against a deterministic
 * mocked directory and RECORD measurements (locate time, keyboard stops,
 * copy comprehension, cancel safety). Human-administrator trials using this
 * script remain the final SC-005 evidence (9 of 10 must succeed).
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

const ADMIN_PERMISSIONS = [
  'MEMBERS:READ', 'MEMBERS:VIEW', 'MEMBERS:UPDATE',
  'CHURCH:READ', 'CHURCH:UPDATE', 'CHURCHES:READ', 'CHURCHES:UPDATE',
]

function buildToken(): string {
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
  return `${encode({ alg: 'HS256', typ: 'JWT' })}.${encode({
    sub: 'super-admin', username: 'super-admin', uid: 1,
    roles: ['SUPER_ADMIN'], permissions: ADMIN_PERMISSIONS,
    sec_state_v: 1, must_change_password: false,
    onboarding_required: false, onboarding_missing: [] as string[],
    cred_state: 'ACTIVE', cred_epoch: 0,
  })}.sig`
}

async function fulfillJson(route: Route, body: unknown, status = 200) {
  await route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) })
}

async function mockDirectory(page: Page, provisioned: Array<Record<string, unknown>>) {
  await page.route('**/api/**', async (route) => {
    const request = route.request()
    const url = new URL(request.url())
    const path = url.pathname
    if (path === '/api/v1/me/permissions') {
      await fulfillJson(route, { data: ADMIN_PERMISSIONS })
      return
    }
    if (path === '/api/v1/members/search' || path === '/api/v1/members') {
      await fulfillJson(route, {
        data: { content: ADMIN_MEMBERS, totalPages: 1, totalElements: ADMIN_MEMBERS.length },
      })
      return
    }
    if (path === '/api/v1/users' && request.method() === 'POST') {
      provisioned.push(request.postDataJSON() as Record<string, unknown>)
      await fulfillJson(route, {
        data: { id: 'u9', username: 'newadmin', roles: [], status: 'ACTIVE', permissions: [] },
      }, 201)
      return
    }
    if (path === '/api/v1/users') {
      await fulfillJson(route, { data: [{ id: 'u1', username: 'ada', roles: ['CHURCH_ADMIN'] }] })
      return
    }
    await fulfillJson(route, { data: null })
  })
}

async function signIn(page: Page) {
  await page.addInitScript((token) => {
    localStorage.setItem('accessToken', token)
    localStorage.setItem('refreshToken', 'fake-refresh')
  }, buildToken())
}

test.describe('US5 CTA spot-check trials (T041)', () => {
  test('Trial A — desktop: CTA located without guidance, timed', async ({ page }) => {
    const provisioned: Array<Record<string, unknown>> = []
    await signIn(page)
    await mockDirectory(page, provisioned)
    await page.setViewportSize({ width: 1920, height: 1080 })
    const started = Date.now()
    await page.goto('/admins')
    const cta = page.getByRole('button', { name: /invite admin/i })
    await expect(cta).toBeVisible()
    const locatedMs = Date.now() - started
    console.log(`SPOT-CHECK Trial A desktop locate: ${locatedMs}ms (budget 30000ms)`)
    expect(locatedMs).toBeLessThan(30000)
  })

  test('Trial B — keyboard only: CTA reached by Tab from page load', async ({ page }) => {
    const provisioned: Array<Record<string, unknown>> = []
    await signIn(page)
    await mockDirectory(page, provisioned)
    await page.setViewportSize({ width: 1920, height: 1080 })
    await page.goto('/admins')
    const cta = page.getByRole('button', { name: /invite admin/i })
    await expect(cta).toBeVisible()
    let stops = 0
    let reached = false
    for (let i = 0; i < 40; i += 1) {
      await page.keyboard.press('Tab')
      stops += 1
      if (await cta.evaluate((el) => el === document.activeElement)) {
        reached = true
        break
      }
    }
    console.log(`SPOT-CHECK Trial B keyboard stops to CTA: ${stops} (budget 40)`)
    expect(reached).toBe(true)
  })

  test('Trial C — mobile: CTA visible above the fold with zero horizontal overflow', async ({ page }) => {
    const provisioned: Array<Record<string, unknown>> = []
    await signIn(page)
    await mockDirectory(page, provisioned)
    await page.setViewportSize({ width: 375, height: 812 })
    await page.goto('/admins')
    const cta = page.getByRole('button', { name: /invite admin/i })
    await expect(cta).toBeVisible()
    const overflow = await page.evaluate(() => ({
      scrollWidth: document.documentElement.scrollWidth,
      clientWidth: document.documentElement.clientWidth,
    }))
    console.log(`SPOT-CHECK Trial C mobile overflow: scrollWidth=${overflow.scrollWidth} clientWidth=${overflow.clientWidth}`)
    expect(overflow.scrollWidth).toBeLessThanOrEqual(overflow.clientWidth + 1)
  })

  test('Trial D — comprehension: dialog states what is created, who receives access, safe cancel', async ({ page }) => {
    const provisioned: Array<Record<string, unknown>> = []
    await signIn(page)
    await mockDirectory(page, provisioned)
    await page.goto('/admins')
    await page.getByRole('button', { name: /invite admin/i }).click()
    const dialog = page.getByRole('dialog', { name: /invite admin/i })
    await expect(dialog).toBeVisible()
    const body = (await dialog.textContent()) ?? ''
    const checks = {
      whatCreated: /one-time temporary password/i.test(body),
      whoReceivesAccess: /receives login access/i.test(body),
      adminRoleNextStep: /make admin/i.test(body),
      safeCancel: /creates nothing/i.test(body),
    }
    console.log(`SPOT-CHECK Trial D comprehension: ${JSON.stringify(checks)}`)
    expect(Object.values(checks).every(Boolean)).toBe(true)
  })

  test('Trial E — cancel flow: participant reads then cancels, nothing provisioned', async ({ page }) => {
    const provisioned: Array<Record<string, unknown>> = []
    await signIn(page)
    await mockDirectory(page, provisioned)
    await page.goto('/admins')
    const started = Date.now()
    await page.getByRole('button', { name: /invite admin/i }).click()
    const dialog = page.getByRole('dialog', { name: /invite admin/i })
    await expect(dialog).toBeVisible()
    await dialog.getByLabel(/username/i).fill('trial-admin')
    await dialog.getByRole('button', { name: /^cancel$/i }).click()
    await expect(dialog).toHaveCount(0)
    const elapsedMs = Date.now() - started
    console.log(`SPOT-CHECK Trial E open-read-cancel: ${elapsedMs}ms, provisioned=${provisioned.length}`)
    expect(provisioned).toEqual([])
  })
})
