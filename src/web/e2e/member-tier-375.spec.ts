import { expect, test, type Page, type Route } from '@playwright/test'
import { expectNoA11yViolations, expectNoHorizontalOverflow, expectScrollableRegionsFocusable } from './helpers/axe'

/**
 * 020 — Member classification tiers, 375px rendering and accessibility
 * (tasks.md T067, quickstart N7).
 *
 * User scope is contributions + announcements (general/targeted): the GUEST
 * surface seeds audience-ALL announcements only, denies contributions and
 * targeted reads fail-closed, and proves tier indicators, denial states and
 * upgrade/verification guidance render without clipping or horizontal
 * scrolling, meet WCAG 2.1 AA (axe, including color-contrast), expose
 * accessible-size touch targets, and use approved icon primitives with zero
 * raw Unicode emojis.
 */

test.use({ viewport: { width: 375, height: 812 } })

const CHURCH_A = 'c-a'

function buildToken(overrides: Record<string, unknown> = {}): string {
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const payload = {
    sub: 'guest-one',
    username: 'guest-one',
    uid: 701,
    churchId: CHURCH_A,
    memberTier: 'GUEST',
    roles: [] as string[],
    permissions: ['can_read_announcements', 'can_read_contribution', 'ANNOUNCEMENTS:READ'],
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
  await page.addInitScript((token: string) => {
    localStorage.setItem('accessToken', token)
    localStorage.setItem('refreshToken', 'fake-refresh-token')
  }, buildToken(overrides))
}

async function fulfillJson(route: Route, body: unknown, status = 200) {
  await route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) })
}

async function mockTierSurfaces(page: Page, memberTier: string) {
  await page.route('**/api/**', async (route) => {
    const request = route.request()
    const url = new URL(request.url())
    const path = url.pathname

    if (path === '/api/v1/me/permissions') {
      await fulfillJson(route, {
        data: {
          permissions: ['can_read_announcements', 'can_read_contribution', 'ANNOUNCEMENTS:READ'],
          roles: [],
          userId: 701,
        },
      })
      return
    }
    if (path === '/api/v1/roles') {
      await fulfillJson(route, { data: [] })
      return
    }
    if (path === '/api/v1/announcements' && request.method() === 'GET') {
      const generals = [
        {
          id: 'a-all-1',
          title: 'General Notice One',
          content: 'Visible to every tier.',
          priority: 'LOW',
          expiresAt: '2026-12-31T00:00:00Z',
          rolesAllowed: [],
          audience: 'all',
        },
        {
          id: 'a-all-2',
          title: 'General Notice Two',
          content: 'Also visible to every tier.',
          priority: 'MEDIUM',
          expiresAt: '2026-12-31T00:00:00Z',
          rolesAllowed: [],
          audience: 'all',
        },
      ]
      await fulfillJson(route, {
        data: {
          content: generals,
          totalElements: generals.length,
          totalPages: 1,
          number: 0,
          size: 20,
          first: true,
          last: true,
          empty: false,
        },
      })
      return
    }
    if (path === '/api/v1/members/me/tier' && request.method() === 'GET') {
      // Authoritative session tier read (memberTierApi.getMyTier). Without
      // this route the tier store stays unknown and no badge renders.
      await fulfillJson(route, {
        data: { tier: memberTier, suspended: false, revoked: false, version: 1, churchId: CHURCH_A },
      })
      return
    }
    if (path.startsWith('/api/v1/contributions') && request.method() === 'GET') {
      // User scope: contributions deny the Guest tier fail-closed.
      await fulfillJson(route, {
        timestamp: new Date().toISOString(),
        status: 403,
        error: 'Forbidden',
        code: 'AUTHZ_FORBIDDEN',
        message: 'Access denied',
        path,
        correlationId: '9f3a2c1e-0000-4000-800000000375',
        details: null,
      }, 403)
      return
    }
    if (path.startsWith('/api/v1/announcements/') && request.method() === 'GET') {
      // Targeted (and unknown) announcement ids fail closed for Guest.
      await fulfillJson(route, {
        timestamp: new Date().toISOString(),
        status: 403,
        error: 'Forbidden',
        code: 'AUTHZ_FORBIDDEN',
        message: 'Access denied',
        path,
        correlationId: '9f3a2c1e-0000-4000-800000000375',
        details: null,
      }, 403)
      return
    }
    await fulfillJson(route, { data: null })
  })
}

test.describe('020 tier surfaces at 375px width (N7)', () => {
  test('tier indicator renders without overflow at 375px', async ({ page }) => {
    await authenticate(page)
    await mockTierSurfaces(page, 'GUEST')
    await page.goto('/announcements')

    // T061 renders the tier badge with approved icon primitives. Target the
    // badge by its status role and accessible name: a bare /Guest/ text match
    // resolves first to the responsive header username (hidden below sm),
    // which is never visible at 375px.
    const tierIndicator = page.getByRole('status', { name: 'Guest' })
    await expect(tierIndicator).toBeVisible()
    const box = await tierIndicator.boundingBox()
    expect(box).not.toBeNull()
    expect((box?.x ?? 0) + (box?.width ?? 0)).toBeLessThanOrEqual(375)
    await expectNoHorizontalOverflow(page)
  })

  test('denial and upgrade guidance fit the 375px viewport', async ({ page }) => {
    await authenticate(page)
    await mockTierSurfaces(page, 'GUEST')
    await page.goto('/announcements')

    // T022 renders denial states with upgrade guidance on the guest surface.
    // Guest scope is audience ALL only: no targeted briefing renders.
    await expect(page.getByText('Targeted Standard Briefing')).toHaveCount(0)
    const guidance = page.getByText(/upgrade|complete.*onboarding|verification/i).first()
    await expect(guidance).toBeVisible()
    const box = await guidance.boundingBox()
    expect(box).not.toBeNull()
    expect((box?.x ?? 0) + (box?.width ?? 0)).toBeLessThanOrEqual(375)
    await expectNoHorizontalOverflow(page)
  })

  test('tier surfaces meet WCAG 2.1 AA with zero raw emojis', async ({ page }) => {
    await authenticate(page)
    await mockTierSurfaces(page, 'GUEST')
    await page.goto('/announcements')
    await expect(page.getByText('General Notice One')).toBeVisible()

    await expectNoA11yViolations(page, { include: ['.page'] })

    // Tier UI uses approved icon primitives: no raw Unicode emoji escapes
    // into tier, denial or guidance copy.
    const mainText = (await page.locator('main').innerText()) ?? ''
    expect(mainText).not.toMatch(/[\u{1F300}-\u{1FAFF}\u{2600}-\u{27BF}\u{2B00}-\u{2BFF}]/u)
    expect(mainText).not.toContain('️')
  })

  test('scrollable announcement regions are keyboard-focusable with accessible names', async ({ page }) => {
    await authenticate(page)
    await mockTierSurfaces(page, 'GUEST')
    await page.goto('/announcements')
    await expect(page.getByText('General Notice One')).toBeVisible()

    // T095: overflow wrappers expose tabindex="0", role="region" and an
    // accessible name, so keyboard users can scroll them at 375px.
    await expectScrollableRegionsFocusable(page, '.page')

    // scrollable-region-focusable is never waived: the shared helper throws
    // when it appears in allowRules, and the full rule set stays clean here.
    const results = await expectNoA11yViolations(page, { include: ['.page'] })
    expect(results.violations.map((violation) => violation.id)).not.toContain('scrollable-region-focusable')
  })

  test('tier controls meet accessible touch-target size at 375px', async ({ page }) => {
    await authenticate(page)
    await mockTierSurfaces(page, 'GUEST')
    await page.goto('/announcements')
    await expect(page.getByText('General Notice One')).toBeVisible()

    // WCAG 2.5.8 target size (minimum): every visible control keeps at
    // least a 24x24 CSS px hit area. The skip link is intentionally
    // visually hidden until focused, so it is excluded from the hit-area
    // check (its focus indicator is covered by the keyboard-a11y suite).
    const undersized = await page.evaluate(() => {
      const controls = Array.from(
        document.querySelectorAll('main button, main input, main select, main textarea, main a[href]'),
      ).filter((element) => {
        const style = window.getComputedStyle(element as HTMLElement)
        if (style.display === 'none' || style.visibility === 'hidden') return false
        if (/skip to/i.test((element.textContent ?? '').trim())) return false
        const rect = (element as HTMLElement).getBoundingClientRect()
        return rect.width > 0 && rect.height > 0
      })
      return controls
        .map((element) => {
          const rect = (element as HTMLElement).getBoundingClientRect()
          return {
            label: (element.textContent ?? '').trim().slice(0, 60),
            width: Math.round(rect.width),
            height: Math.round(rect.height),
          }
        })
        .filter((entry) => entry.width < 24 || entry.height < 24)
    })
    expect(undersized).toEqual([])
    await expectNoHorizontalOverflow(page)
  })
})
