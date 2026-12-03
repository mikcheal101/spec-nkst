import { expect, test, type Page, type Route } from '@playwright/test'
import {
  expectEveryControlHasFocusIndicator,
  expectNoA11yViolations,
  expectNoHorizontalOverflow,
  expectVisibleFocus,
} from './helpers/axe'
import {
  assertMax,
  assertP95,
  finishTiming,
  getTimingSamples,
  resetTiming,
  startAfterResponse,
  startTiming,
  summarize,
  TIMING_THRESHOLDS,
  writeTimingReport,
} from './helpers/timing'

/**
 * Phase 7 / US5 — responsive add-member dialog.
 *
 * The suite runs against deterministic mocked API responses so every dialog and
 * church-selector state can be scanned without depending on seeded data. The
 * full cross-stack journey is added by T128 in this same file.
 */

const VIEWPORTS = [
  { name: 'desktop-1920x1080', width: 1920, height: 1080 },
  { name: 'tablet-768x1024', width: 768, height: 1024 },
  { name: 'mobile-375x812', width: 375, height: 812 },
] as const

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

const CHURCHES = [
  { id: 1, name: 'Grace Chapel', address: '1 Grace Way' },
  { id: 2, name: 'A very long authorized church name that must wrap cleanly', address: '2 Long Name Road' },
]

type ChurchMode = 'success' | 'empty' | 'error' | 'loading'

interface BackendState {
  churchMode: ChurchMode
  churchDelayMs: number
}

async function fulfillJson(route: Route, body: unknown, status = 200) {
  await route.fulfill({
    status,
    contentType: 'application/json',
    body: JSON.stringify(body),
  })
}

/** Builds an unsigned JWT with the canonical security claims for the mocked harness. */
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

/** Signs in with a fully valid, ungated super-admin JWT before the app boots. */
async function authenticate(page: Page, overrides: Record<string, unknown> = {}) {
  const token = buildToken(overrides)
  await page.addInitScript((accessToken) => {
    localStorage.setItem('accessToken', accessToken)
    localStorage.setItem('refreshToken', 'fake-refresh')
  }, token)
}

async function mockBackend(page: Page, state: BackendState) {
  await page.route('**/api/**', async (route) => {
    const request = route.request()
    const path = new URL(request.url()).pathname

    if (path === '/api/v1/me/permissions') {
      await fulfillJson(route, { data: PERMISSIONS })
      return
    }

    if (path === '/api/v1/members') {
      if (request.method() === 'GET') {
        await fulfillJson(route, {
          data: { content: MEMBERS, totalPages: 1, totalElements: MEMBERS.length },
        })
        return
      }
      await fulfillJson(route, { data: MEMBERS[0] }, 201)
      return
    }

    if (path === '/api/v1/churches') {
      if (state.churchMode === 'loading') {
        await new Promise((resolve) => setTimeout(resolve, state.churchDelayMs))
      }
      if (state.churchMode === 'error') {
        await fulfillJson(route, { message: 'church directory unavailable' }, 500)
        return
      }
      const content = state.churchMode === 'empty' ? [] : CHURCHES
      await fulfillJson(route, {
        data: { content, totalPages: 1, totalElements: content.length },
      })
      return
    }

    await fulfillJson(route, { data: null })
  })
}

async function openAddMemberDialog(page: Page) {
  await page.goto('/members')
  const addMember = page.getByRole('button', { name: /add member/i })
  await expect(addMember).toBeVisible()
  await addMember.click()
  const dialog = page.getByRole('dialog', { name: /add member/i })
  await expect(dialog).toBeVisible()
  return dialog
}

async function dispatchFormSubmit(page: Page) {
  // Bypass native constraint validation so the app's rendered validation state
  // (summary + field errors) can be measured for layout growth.
  await page.locator('form.mf-form').evaluate((form) => {
    form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }))
  })
}

async function expectInsideViewport(page: Page, viewportHeight: number) {
  const header = await page.locator('.mf-dialog .mf-header').boundingBox()
  const footer = await page.locator('.mf-dialog .mf-footer').boundingBox()
  expect(header, 'dialog header has a layout box').not.toBeNull()
  expect(footer, 'dialog footer has a layout box').not.toBeNull()
  expect(header!.y).toBeGreaterThanOrEqual(0)
  expect(header!.y + header!.height).toBeLessThanOrEqual(viewportHeight + 1)
  expect(footer!.y).toBeGreaterThanOrEqual(0)
  expect(footer!.y + footer!.height).toBeLessThanOrEqual(viewportHeight + 1)
}

async function expectBoundedBody(page: Page) {
  const metrics = await page.locator('.mf-dialog .mf-body').evaluate((body) => ({
    overflowY: getComputedStyle(body).overflowY,
    scrollWidth: body.scrollWidth,
    clientWidth: body.clientWidth,
  }))
  expect(['auto', 'scroll']).toContain(metrics.overflowY)
  expect(metrics.scrollWidth, 'dialog body must not scroll horizontally').toBeLessThanOrEqual(
    metrics.clientWidth + 1,
  )
}

for (const viewport of VIEWPORTS) {
  test.describe(`Add-member dialog at ${viewport.name}`, () => {
    test.use({ viewport: { width: viewport.width, height: viewport.height } })

    test('is bounded, keyboard reachable, and accessible in every growth state', async ({ page }) => {
      const state: BackendState = { churchMode: 'success', churchDelayMs: 0 }
      await authenticate(page)
      await mockBackend(page, state)

      const dialog = await openAddMemberDialog(page)
      await expectNoHorizontalOverflow(page)
      await expectInsideViewport(page, viewport.height)
      await expectBoundedBody(page)

      // Opening moves focus into the form and locks page scrolling behind the modal.
      await expect(page.locator('#member-first-name')).toBeFocused()
      expect(await page.evaluate(() => getComputedStyle(document.body).overflow)).toBe('hidden')

      // Expand the optional baptism fields, then grow the body with validation messages.
      await dialog.locator('.mf-toggle-slider').click()
      await expect(dialog.getByText('Baptism Details')).toBeVisible()
      await dispatchFormSubmit(page)
      await expect(dialog.getByText(/please fix the highlighted fields/i)).toBeVisible()

      await expectInsideViewport(page, viewport.height)
      await expectBoundedBody(page)
      await expectNoHorizontalOverflow(page)

      // Every control in the dialog keeps a visible focus indicator.
      await expectEveryControlHasFocusIndicator(page, '.mf-dialog')
      await expectNoA11yViolations(page, { include: ['.mf-dialog'] })

      // Tab cycles through the dialog without escaping to the page behind it.
      const tabbables = dialog.locator(
        'button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled])',
      )
      await tabbables.first().focus()
      for (let index = 0; index < 20; index += 1) {
        await page.keyboard.press('Tab')
        const inside = await page.evaluate(() => {
          const active = document.activeElement as HTMLElement | null
          const surface = document.querySelector('.mf-dialog')
          return {
            contained: !!surface && !!active && surface.contains(active),
            tag: active?.tagName ?? 'none',
            id: active?.id ?? '',
            label: (active?.getAttribute('aria-label') || active?.textContent || '').trim().slice(0, 40),
          }
        })
        expect(
          inside.contained,
          `focus escaped the dialog on Tab press ${index + 1} (active: ${inside.tag}#${inside.id} "${inside.label}")`,
        ).toBe(true)
      }

      // Both actions stay visible and focusable at the current viewport.
      const save = dialog.getByRole('button', { name: /^save$/i })
      const cancel = dialog.getByRole('button', { name: /^cancel$/i })
      await expect(save).toBeVisible()
      await expect(cancel).toBeVisible()
      await expectVisibleFocus(save)
      await expectVisibleFocus(cancel)
    })

    test('confirms before discarding a dirty form and preserves data when declined', async ({ page }) => {
      const state: BackendState = { churchMode: 'success', churchDelayMs: 0 }
      await authenticate(page)
      await mockBackend(page, state)

      const dialog = await openAddMemberDialog(page)
      await page.locator('#member-first-name').fill('Ada')

      await page.keyboard.press('Escape')
      const discard = page.getByRole('dialog', { name: /discard unsaved changes/i })
      await expect(discard).toBeVisible()
      await expectNoA11yViolations(page, { include: ['.dialog'] })

      await discard.getByRole('button', { name: /keep editing/i }).click()
      await expect(discard).toBeHidden()
      await expect(dialog).toBeVisible()
      await expect(page.locator('#member-first-name')).toHaveValue('Ada')

      // Outside click follows the same guard, and accepting discards the draft.
      await page.locator('.mf-overlay').click({ position: { x: 5, y: 5 } })
      await expect(page.getByRole('dialog', { name: /discard unsaved changes/i })).toBeVisible()
      await page.getByRole('button', { name: /discard changes/i }).click()
      await expect(page.getByRole('dialog', { name: /add member/i })).toBeHidden()
      await expect(page.getByRole('button', { name: /add member/i })).toBeFocused()
    })
  })
}

test.describe('Church selector accessibility states', () => {
  test.use({ viewport: { width: 375, height: 812 } })

  test('scans closed, open, results, empty, and error states', async ({ page }) => {
    const state: BackendState = { churchMode: 'success', churchDelayMs: 0 }
    await authenticate(page)
    await mockBackend(page, state)

    const dialog = await openAddMemberDialog(page)
    const churchInput = dialog.getByRole('combobox', { name: /church/i })

    // Closed selector.
    await expect(churchInput).toBeVisible()
    await expect(churchInput).toHaveAttribute('aria-expanded', 'false')
    await expectNoA11yViolations(page, { include: ['.mf-dialog'] })

    // Open selector with results.
    await churchInput.focus()
    await expect(churchInput).toHaveAttribute('aria-expanded', 'true')
    const listbox = dialog.getByRole('listbox', { name: /authorized church results/i })
    await expect(listbox).toBeVisible()
    await expect(listbox.getByRole('option').first()).toBeVisible()
    await expectNoA11yViolations(page, { include: ['.mf-dialog'] })

    // Empty state.
    state.churchMode = 'empty'
    await churchInput.fill('No such church')
    await expect(dialog.getByText(/no authorized churches match/i)).toBeVisible()
    await expectNoA11yViolations(page, { include: ['.mf-dialog'] })

    // Error state with a retry affordance.
    state.churchMode = 'error'
    await churchInput.fill('Unavailable church')
    await expect(dialog.getByText(/church search failed/i)).toBeVisible()
    await expect(dialog.getByRole('button', { name: /retry/i })).toBeVisible()
    await expectNoA11yViolations(page, { include: ['.mf-dialog'] })

    await expectNoHorizontalOverflow(page)
    await expectBoundedBody(page)
  })

  test('scans the initial loading state before any church page is cached', async ({ page }) => {
    const state: BackendState = { churchMode: 'loading', churchDelayMs: 3000 }
    await authenticate(page)
    await mockBackend(page, state)

    const dialog = await openAddMemberDialog(page)
    const churchInput = dialog.getByRole('combobox', { name: /church/i })
    await churchInput.focus()
    await expect(churchInput).toHaveAttribute('aria-expanded', 'true')

    await expect(dialog.getByRole('status').filter({ hasText: /searching authorized churches/i })).toBeVisible()
    await expectNoA11yViolations(page, { include: ['.mf-dialog'] })

    await expect(
      dialog.getByRole('listbox', { name: /authorized church results/i }).getByRole('option').first(),
    ).toBeVisible()
    await expectBoundedBody(page)
  })
})

/**
 * T128 — the integrated journey, driven by deterministic mocks so every critical
 * surface (outcome notification, credential reveal, first-login, onboarding) can be
 * asserted and scanned in the same run. Real-stack execution is T132/T133.
 */
test.describe('Member onboarding journey (mocked cross-stack)', () => {
  test.use({ viewport: { width: 1280, height: 900 } })

  async function openAndFillAddMember(page: Page) {
    const dialog = await openAddMemberDialog(page)
    await page.locator('#member-first-name').fill('Grace')
    await page.locator('#member-last-name').fill('Hopper')
    await page.locator('#member-phone').fill('0240000011')
    const churchInput = dialog.getByRole('combobox', { name: /church/i })
    await churchInput.focus()
    await dialog.getByRole('option', { name: /Grace Chapel/ }).click()
    return dialog
  }

  test('reports one truthful ISSUED outcome and reveals the credential once', async ({ page }) => {
    const state: BackendState = { churchMode: 'success', churchDelayMs: 0 }
    await authenticate(page)
    await mockBackend(page, state)
    await page.route('**/api/v1/members', async (route) => {
      if (route.request().method() !== 'POST') {
        await fulfillJson(route, { data: { content: MEMBERS, totalPages: 1, totalElements: MEMBERS.length } })
        return
      }
      await fulfillJson(route, {
        data: {
          id: 2,
          firstName: 'Grace',
          lastName: 'Hopper',
          tel: '0240000011',
          credentialStatus: 'ISSUED',
          credential: {
            username: '0240000011',
            temporaryPassword: 'Temp!Passw0rd123',
            expiresAt: '2027-01-01T00:00:00Z',
          },
        },
      }, 201)
    })

    const dialog = await openAndFillAddMember(page)
    await dialog.getByRole('button', { name: /^save$/i }).click()

    const notification = page.getByText(/Grace Hopper was added\. Temporary credentials were issued\./)
    await expect(notification).toBeVisible()
    const reveal = page.getByRole('dialog', { name: /temporary password/i })
    await expect(reveal).toBeVisible()
    await expect(reveal.getByText('Temp!Passw0rd123')).toBeVisible()

    await expectNoA11yViolations(page, { include: ['.credential-reveal'] })

    await reveal.getByRole('button', { name: /i have saved it/i }).click()
    await expect(reveal).toBeHidden()
    await expect(page.getByText('Temp!Passw0rd123')).toHaveCount(0)
  })

  test('reports a pending credential without inventing a password', async ({ page }) => {
    const state: BackendState = { churchMode: 'success', churchDelayMs: 0 }
    await authenticate(page)
    await mockBackend(page, state)
    await page.route('**/api/v1/members', async (route) => {
      if (route.request().method() !== 'POST') {
        await fulfillJson(route, { data: { content: MEMBERS, totalPages: 1, totalElements: MEMBERS.length } })
        return
      }
      await fulfillJson(route, {
        data: { id: 3, firstName: 'Grace', lastName: 'Hopper', tel: '0240000011', credentialStatus: 'PENDING' },
      }, 201)
    })

    const dialog = await openAndFillAddMember(page)
    await dialog.getByRole('button', { name: /^save$/i }).click()

    const outcome = page.getByRole('status', { name: /saved member credential status/i })
    await expect(outcome).toBeVisible()
    await expect(outcome.getByText(/credentials are still being provisioned/i)).toBeVisible()
    await expect(page.getByRole('dialog', { name: /temporary password/i })).toHaveCount(0)
    await expectNoA11yViolations(page, { include: ['[role="status"]'] })
  })

  test('rotates a temporary credential at first login and resumes the protected route', async ({ page }) => {
    await authenticate(page, {
      must_change_password: true,
      onboarding_required: true,
      onboarding_missing: ['PASSWORD'],
      cred_state: 'TEMPORARY',
    })
    await page.route('**/api/v1/auth/first-login/change-password', async (route) => {
      await fulfillJson(route, {
        data: {
          mustChangePassword: false,
          onboardingRequired: false,
          onboardingMissing: [],
          credentialState: 'ACTIVE',
          credentialEpoch: 1,
        },
      })
    })
    const activeToken = buildToken({ cred_epoch: 1 })
    await page.route('**/api/v1/auth/sign-in', async (route) => {
      await fulfillJson(route, {
        data: { accessToken: activeToken, refreshToken: 'rotated-refresh', tokenType: 'Bearer', expiresIn: 900 },
      })
    })
    await page.route('**/api/v1/me/permissions', async (route) => {
      await fulfillJson(route, { data: { permissions: PERMISSIONS } })
    })

    await page.goto('/first-login')
    await expect(page.locator('#currentPassword')).toBeVisible()
    await expectNoA11yViolations(page, { include: ['.auth-form'] })

    await page.locator('#currentPassword').fill('Temp!Passw0rd123')
    await page.locator('#newPassword').fill('Rotated!Passw0rd123')
    await page.locator('#confirmPassword').fill('Rotated!Passw0rd123')
    await page.getByRole('button', { name: /update password/i }).click()

    await expect(page).toHaveURL(/\/dashboard/, { timeout: 10000 })
    await expect(page.locator('#currentPassword')).toHaveCount(0)
  })

  test('explains an expired temporary credential instead of trapping the user', async ({ page }) => {
    await authenticate(page, {
      must_change_password: true,
      onboarding_required: true,
      onboarding_missing: ['PASSWORD'],
      cred_state: 'TEMPORARY',
    })
    await page.route('**/api/v1/auth/first-login/change-password', async (route) => {
      await fulfillJson(route, {
        code: 'AUTH_TEMPORARY_CREDENTIAL_EXPIRED',
        message: 'The temporary credential has expired',
      }, 401)
    })
    // Keep the mock session itself stable: an unmocked permissions 401 triggers the app's
    // session-expiry reload loop and would race the error assertion under test.
    await page.route('**/api/v1/me/permissions', async (route) => {
      await fulfillJson(route, { data: { permissions: PERMISSIONS } })
    })

    await page.goto('/first-login')
    await page.locator('#currentPassword').fill('Temp!Passw0rd123')
    await page.locator('#newPassword').fill('Rotated!Passw0rd123')
    await page.locator('#confirmPassword').fill('Rotated!Passw0rd123')
    await page.getByRole('button', { name: /update password/i }).click()

    const alert = page.getByRole('alert').filter({ hasText: /temporary credential expired/i })
    await expect(alert).toBeVisible()
    await expect(alert.getByText(/contact an administrator/i)).toBeVisible()
    await expectNoA11yViolations(page, { include: ['.auth-form'] })
  })

  test('completes the gated onboarding profile after a direct-route attempt', async ({ page }) => {
    await authenticate(page, {
      onboarding_required: true,
      onboarding_missing: ['PROFILE'],
    })
    await page.route('**/api/v1/auth/onboarding/status', async (route) => {
      await fulfillJson(route, {
        data: {
          onboardingRequired: true,
          passwordChangeRequired: false,
          profileRequired: true,
          missing: ['PROFILE'],
          fullName: '',
          email: '',
          phoneNumber: '0240000011',
        },
      })
    })
    await page.route('**/api/v1/auth/onboarding/profile', async (route) => {
      await fulfillJson(route, {
        data: {
          onboardingRequired: false,
          passwordChangeRequired: false,
          profileRequired: false,
          missing: [],
          fullName: 'Grace Hopper',
          email: 'grace@example.test',
          phoneNumber: '0240000011',
        },
      })
    })
    await page.route('**/api/v1/auth/refresh', async (route) => {
      await fulfillJson(route, { data: { accessToken: buildToken({ securityState: undefined }), refreshToken: 'r2' } })
    })

    await page.goto('/members')
    await expect(page).toHaveURL(/\/onboarding/, { timeout: 10000 })
    await expect(page.locator('#onboarding-fullName')).toBeVisible()
    await expectNoA11yViolations(page, { include: ['.auth-form'] })

    await page.locator('#onboarding-fullName').fill('Grace Hopper')
    await page.locator('#onboarding-email').fill('grace@example.test')
    await page.getByRole('button', { name: 'onboarding.save' }).click()

    await expect(page.getByTestId('onboarding-success')).toBeVisible()
    await expectNoA11yViolations(page, { include: ['.onboarding'] })
  })

  test('a gated direct route never renders member content', async ({ page }) => {
    const memberRequests: string[] = []
    await authenticate(page, {
      must_change_password: true,
      onboarding_required: true,
      onboarding_missing: ['PASSWORD'],
      cred_state: 'TEMPORARY',
    })
    await page.route('**/api/**', async (route) => {
      const path = new URL(route.request().url()).pathname
      if (path === '/api/v1/members') memberRequests.push(path)
      await fulfillJson(route, { data: null })
    })

    await page.goto('/members')
    await expect(page).toHaveURL(/\/first-login/, { timeout: 10000 })
    await expect(page.getByRole('button', { name: /add member/i })).toHaveCount(0)
    expect(memberRequests).toHaveLength(0)
  })
})

// ─────────────────────────────────────────────────────────────
// T143 / SC-004, SC-010, SC-013 — quantitative timing evidence
// ─────────────────────────────────────────────────────────────

const TIMING_ATTEMPTS = 40

type NotificationOutcome = 'success' | 'validation' | 'conflict' | 'authorization' | 'unexpected-error'

interface ToastWindow extends Window {
  __toastEvents?: string[]
}

/**
 * Observe the react-hot-toast container directly. Repeated identical error
 * notifications produce new toast nodes, so counting container additions is a
 * reliable end event even when the visible toast stack is capped.
 */
async function installToastObserver(page: Page) {
  await page.locator('[data-rht-toaster]').waitFor({ state: 'attached' })
  await page.evaluate(() => {
    const container = document.querySelector('[data-rht-toaster]')
    if (!container) throw new Error('toast container is missing')
    const state = window as ToastWindow
    state.__toastEvents = []
    new MutationObserver((records) => {
      for (const record of records) {
        record.addedNodes.forEach((node) => {
          if (node.nodeType === Node.ELEMENT_NODE) {
            state.__toastEvents!.push(((node as Element).textContent ?? '').trim())
          }
        })
      }
    }).observe(container, { childList: true })
  })
}

async function toastEventCount(page: Page): Promise<number> {
  return page.evaluate(() => (window as ToastWindow).__toastEvents?.length ?? 0)
}

async function waitForNewToast(page: Page, baseline: number, copy: RegExp) {
  await expect.poll(() => toastEventCount(page), { timeout: 5000 }).toBeGreaterThan(baseline)
  const events = await page.evaluate(() => (window as ToastWindow).__toastEvents ?? [])
  expect(events[events.length - 1]).toMatch(copy)
}

async function fillMemberForm(page: Page, dialog: ReturnType<Page['getByRole']>) {
  await page.locator('#member-first-name').fill('Grace')
  await page.locator('#member-last-name').fill('Hopper')
  await page.locator('#member-phone').fill('0240000011')
  const churchInput = dialog.getByRole('combobox', { name: /church/i })
  await churchInput.focus()
  await dialog.getByRole('option', { name: /Grace Chapel/ }).click()
}

async function reopenAddMemberDialog(page: Page) {
  const addMember = page.getByRole('button', { name: /add member/i })
  await expect(addMember).toBeAttached()
  // DOM-level click so a stack of success notifications cannot intercept the
  // control while the 200-sample loop is running.
  await addMember.evaluate((element) => (element as HTMLElement).click())
  const dialog = page.getByRole('dialog', { name: /add member/i })
  await expect(dialog).toBeVisible()
  return dialog
}

async function expectProtectedDashboard(page: Page) {
  await expect(page).toHaveURL(/\/dashboard/, { timeout: 15000 })
  await expect(page.locator('.page-title')).toBeVisible({ timeout: 15000 })
}

function samplesFor(scenario: ReturnType<typeof getTimingSamples>[number]['scenario']) {
  return getTimingSamples().filter((sample) => sample.scenario === scenario).map((sample) => sample.durationMs)
}

test.describe('T143 timing evidence (SC-004, SC-010, SC-013)', () => {
  test.beforeAll(() => {
    resetTiming()
  })

  test('SC-004: collects 200 notification samples (40 per outcome) in the integrated run', async ({ page }) => {
    test.setTimeout(360_000)
    const state: BackendState = { churchMode: 'success', churchDelayMs: 0 }
    await authenticate(page)
    await mockBackend(page, state)

    let outcome: NotificationOutcome = 'success'
    let created = 0
    await page.route('**/api/v1/members', async (route) => {
      if (route.request().method() !== 'POST') {
        await fulfillJson(route, { data: { content: MEMBERS, totalPages: 1, totalElements: MEMBERS.length } })
        return
      }
      created += 1
      if (outcome === 'success') {
        await fulfillJson(route, {
          data: {
            id: 1000 + created,
            firstName: 'Grace',
            lastName: `Hopper ${created}`,
            tel: '0240000011',
            credentialStatus: 'ISSUED',
            credential: {
              username: `02400000${String(created).padStart(2, '0')}`,
              temporaryPassword: 'Temp!Passw0rd123',
              expiresAt: '2027-01-01T00:00:00Z',
            },
          },
        }, 201)
        return
      }
      if (outcome === 'conflict') {
        await fulfillJson(route, { code: 'MEMBER_PHONE_CONFLICT', message: 'A member with this phone number already exists.' }, 409)
        return
      }
      if (outcome === 'authorization') {
        await fulfillJson(route, { code: 'AUTHZ_FORBIDDEN', message: 'Access denied' }, 403)
        return
      }
      await fulfillJson(route, { code: 'INTERNAL_ERROR', message: 'Unexpected failure' }, 500)
    })

    let dialog = await openAddMemberDialog(page)
    await installToastObserver(page)
    await fillMemberForm(page, dialog)

    const save = () => dialog.getByRole('button', { name: /^save$/i })
    // DOM-level activation so the 200-attempt loop is not blocked when a tall
    // stack of prior notifications overlays the dialog footer.
    const clickSave = () => save().evaluate((element) => (element as HTMLElement).click())

    // Validation is a client-side truthful outcome: no POST is sent, so the
    // window starts at the submit that reveals the inline summary.
    outcome = 'validation'
    const summary = dialog.getByText('Please fix the highlighted fields.')
    for (let attempt = 0; attempt < TIMING_ATTEMPTS; attempt++) {
      await page.locator('#member-first-name').fill('G')
      await page.locator('#member-first-name').fill('')
      await expect(summary).toHaveCount(0)
      const mark = startTiming('notification', 'validation')
      await dispatchFormSubmit(page)
      await expect(summary).toBeVisible()
      finishTiming(mark)
    }
    await page.locator('#member-first-name').fill('Grace')

    const serverCases: Array<{ outcome: NotificationOutcome; copy: RegExp }> = [
      { outcome: 'conflict', copy: /A member with this phone number already exists/ },
      { outcome: 'authorization', copy: /You are not authorized to add a member to this church/ },
      { outcome: 'unexpected-error', copy: /The member could not be added\. Try again\./ },
    ]

    for (const serverCase of serverCases) {
      outcome = serverCase.outcome
      await expect(dialog).toBeVisible()
      for (let attempt = 0; attempt < TIMING_ATTEMPTS; attempt++) {
        await expect(save()).toBeEnabled()
        const baseline = await toastEventCount(page)
        const mark = await startAfterResponse(
          page,
          (response) =>
            response.request().method() === 'POST' &&
            new URL(response.url()).pathname === '/api/v1/members',
          clickSave,
          'notification',
          serverCase.outcome,
        )
        await waitForNewToast(page, baseline, serverCase.copy)
        finishTiming(mark)
      }
    }

    outcome = 'success'
    const successCopy = /was added\. Temporary credentials were issued\./
    for (let attempt = 0; attempt < TIMING_ATTEMPTS; attempt++) {
      await expect(dialog).toBeVisible()
      await expect(save()).toBeEnabled()
      const baseline = await toastEventCount(page)
      const mark = await startAfterResponse(
        page,
        (response) =>
          response.request().method() === 'POST' &&
          new URL(response.url()).pathname === '/api/v1/members',
        clickSave,
        'notification',
        'success',
      )
      await waitForNewToast(page, baseline, successCopy)
      finishTiming(mark)

      const reveal = page.getByRole('dialog', { name: /temporary password/i })
      await reveal.getByRole('button', { name: /i have saved it/i }).evaluate((element) => (element as HTMLElement).click())
      await expect(reveal).toBeHidden()
      if (attempt < TIMING_ATTEMPTS - 1) {
        dialog = await reopenAddMemberDialog(page)
        await fillMemberForm(page, dialog)
      }
    }

    expect(samplesFor('notification')).toHaveLength(TIMING_ATTEMPTS * 5)
  })

  test('SC-010: measures onboarding from gated sign-in to the first administrative render', async ({ page }) => {
    test.setTimeout(180_000)
    await mockBackend(page, { churchMode: 'success', churchDelayMs: 0 })

    const activeToken = buildToken()
    let username = 'onboarding-admin-1'
    await page.route('**/api/v1/auth/sign-in', async (route) => {
      await fulfillJson(route, {
        data: {
          accessToken: buildToken({
            sub: username,
            username,
            onboarding_required: true,
            onboarding_missing: ['PROFILE'],
          }),
          refreshToken: 'onboarding-refresh',
          tokenType: 'Bearer',
          expiresIn: 900,
        },
      })
    })
    await page.route('**/api/v1/auth/onboarding/status', async (route) => {
      await fulfillJson(route, {
        data: {
          onboardingRequired: true,
          passwordChangeRequired: false,
          profileRequired: true,
          missing: ['PROFILE'],
          fullName: '',
          email: '',
          phoneNumber: '0240000011',
        },
      })
    })
    await page.route('**/api/v1/auth/onboarding/profile', async (route) => {
      await fulfillJson(route, {
        data: {
          onboardingRequired: false,
          passwordChangeRequired: false,
          profileRequired: false,
          missing: [],
          fullName: 'Grace Hopper',
          email: 'grace@example.test',
          phoneNumber: '0240000011',
        },
      })
    })
    await page.route('**/api/v1/auth/refresh', async (route) => {
      await fulfillJson(route, { data: { accessToken: activeToken, refreshToken: 'rotated-refresh' } })
    })

    for (const account of [1, 2]) {
      username = `onboarding-admin-${account}`
      if (page.url().startsWith('http')) {
        await page.evaluate(() => localStorage.clear())
      }
      await page.goto('/login')
      await page.getByLabel('Username').fill(username)
      await page.getByLabel('Password').fill('Temp!Passw0rd123')

      const mark = await startAfterResponse(
        page,
        '/api/v1/auth/sign-in',
        () => page.getByRole('button', { name: 'Sign In' }).click(),
        'onboarding',
        `onboarding-account-${account}`,
      )

      await expect(page).toHaveURL(/\/onboarding/, { timeout: 15000 })
      // One validation recovery is part of the measured account journey.
      await page.getByRole('button', { name: 'onboarding.save' }).click()
      await expect(page.locator('.form-error').first()).toBeVisible()
      await page.locator('#onboarding-fullName').fill('Grace Hopper')
      await page.locator('#onboarding-email').fill(`grace${account}@example.test`)
      await page.getByRole('button', { name: 'onboarding.save' }).click()
      await expect(page.getByTestId('onboarding-success')).toBeVisible({ timeout: 15000 })
      await page.getByRole('button', { name: 'onboarding.success.continue' }).click()

      await expectProtectedDashboard(page)
      finishTiming(mark)
    }

    expect(samplesFor('onboarding')).toHaveLength(2)
  })

  test('SC-013: collects 40 sign-in samples and 40 first-login rotation samples', async ({ page }) => {
    test.setTimeout(360_000)
    await mockBackend(page, { churchMode: 'success', churchDelayMs: 0 })

    const activeToken = buildToken()
    await page.route('**/api/v1/auth/sign-in', async (route) => {
      await fulfillJson(route, {
        data: {
          accessToken: activeToken,
          refreshToken: 'sign-in-refresh',
          tokenType: 'Bearer',
          expiresIn: 900,
        },
      })
    })

    for (let attempt = 0; attempt < TIMING_ATTEMPTS; attempt++) {
      if (page.url().startsWith('http')) {
        await page.evaluate(() => localStorage.clear())
      }
      await page.goto('/login')
      await page.getByLabel('Username').fill('sign-in-user')
      await page.getByLabel('Password').fill('Temp!Passw0rd123')

      const mark = await startAfterResponse(
        page,
        '/api/v1/auth/sign-in',
        () => page.getByRole('button', { name: 'Sign In' }).click(),
        'sign-in',
        `sign-in-${attempt + 1}`,
      )
      await expectProtectedDashboard(page)
      finishTiming(mark)
    }

    // Rotation: every document load starts from a gated temporary session, and a
    // successful change-password re-signs in before the protected route renders.
    await authenticate(page, {
      must_change_password: true,
      onboarding_required: true,
      onboarding_missing: ['PASSWORD'],
      cred_state: 'TEMPORARY',
    })
    const rotatedToken = buildToken({ cred_epoch: 1 })
    await page.route('**/api/v1/auth/first-login/change-password', async (route) => {
      await fulfillJson(route, {
        data: {
          mustChangePassword: false,
          onboardingRequired: false,
          onboardingMissing: [],
          credentialState: 'ACTIVE',
          credentialEpoch: 1,
        },
      })
    })
    await page.route('**/api/v1/auth/sign-in', async (route) => {
      await fulfillJson(route, {
        data: {
          accessToken: rotatedToken,
          refreshToken: 'rotated-refresh',
          tokenType: 'Bearer',
          expiresIn: 900,
        },
      })
    })

    for (let attempt = 0; attempt < TIMING_ATTEMPTS; attempt++) {
      await page.goto('/first-login')
      await expect(page.locator('#currentPassword')).toBeVisible()
      await page.locator('#currentPassword').fill('Temp!Passw0rd123')
      await page.locator('#newPassword').fill('Rotated!Passw0rd123')
      await page.locator('#confirmPassword').fill('Rotated!Passw0rd123')

      const mark = await startAfterResponse(
        page,
        '/api/v1/auth/first-login/change-password',
        () => page.getByRole('button', { name: /update password/i }).click(),
        'first-login-rotation',
        `rotation-${attempt + 1}`,
      )
      await expectProtectedDashboard(page)
      finishTiming(mark)
    }

    expect(samplesFor('sign-in')).toHaveLength(TIMING_ATTEMPTS)
    expect(samplesFor('first-login-rotation')).toHaveLength(TIMING_ATTEMPTS)
  })

  test('asserts the SC-004/SC-010/SC-013 thresholds and writes timing.json', async () => {
    const notification = samplesFor('notification')
    const onboarding = samplesFor('onboarding')
    const signIn = samplesFor('sign-in')
    const rotation = samplesFor('first-login-rotation')

    expect(notification, 'SC-004 requires 40 attempts per outcome case').toHaveLength(200)
    assertP95(notification, TIMING_THRESHOLDS.notificationP95Ms, 'SC-004 notification')
    assertMax(onboarding, TIMING_THRESHOLDS.onboardingMaxMs, 'SC-010 onboarding')
    assertP95(signIn, TIMING_THRESHOLDS.signInP95Ms, 'SC-013 sign-in', { inclusive: false })
    assertP95(rotation, TIMING_THRESHOLDS.firstLoginRotationP95Ms, 'SC-013 first-login rotation', {
      inclusive: false,
    })

    const report = writeTimingReport()
    console.log(
      'T143 timing summaries:',
      JSON.stringify({
        notification: summarize(notification),
        onboarding: summarize(onboarding),
        signIn: summarize(signIn),
        rotation: summarize(rotation),
      }),
    )
    expect(report.samples.length).toBeGreaterThanOrEqual(282)
  })
})
