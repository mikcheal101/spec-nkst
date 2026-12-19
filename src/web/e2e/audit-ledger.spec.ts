import { expect, test, type Page, type Route } from '@playwright/test'
import { expectNoA11yViolations, expectNoHorizontalOverflow } from './helpers/axe'

// T078 [US3] - Playwright coverage for the portal audit view through the
// gateway, including a WCAG 2.1 AA scan.
//
// Auth is a mocked JWT via addInitScript (the pattern used by
// e2e/portal-ux-layout-polish.spec.ts and e2e/dashboard-fallback.spec.ts), so
// no live credentials are needed. The audit read is intercepted, never taken
// from live audit data: an audit spec must not depend on whatever rows exist.
//
// The portal audit read is auth-owned: GET /api/v1/audit-logs through the
// gateway (nginx -> auth_service). The audit-ledger canonical path
// (GET /api/v1/audit) is service-to-service only and is not exposed through
// the gateway. The auth read returns a Spring page
// ({ content, totalElements, number, size }), which this spec serves.

const AUDIT_PERMISSIONS = ['AUDIT:READ']

/** Gateway audit read path: the auth-owned portal audit read. */
const AUDIT_GATEWAY_PATH = '/api/v1/audit-logs'

/** Ledger canonical path: service-to-service only, never a portal route. */
const AUDIT_LEDGER_PATH = '/api/v1/audit'

const isLedgerPath = (path: string) =>
  path === AUDIT_LEDGER_PATH || path.startsWith(`${AUDIT_LEDGER_PATH}/`)

const AUDIT_ERROR = 'Audit read failed'

/**
 * 017 waiver (T046 F1): the pinned accent button treatment is white #ffffff
 * on accent #0284c7 (about 4.10:1). The accent token is pinned by the design
 * system and white-on-accent is the enforced brand treatment (FR-002), so the
 * one documented exclusion is the audit panel's accent action button. Every
 * other rule, including the empty, error, and record states, stays scanned.
 */
const A11Y_EXCLUDE = ['.settings-panel button.bg-accent']

function buildToken(): string {
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const payload = {
    sub: 'audit-admin',
    username: 'audit-admin',
    roles: ['SUPER_ADMIN'],
    permissions: AUDIT_PERMISSIONS,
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

/**
 * One audit event with the camelCase AuditLog display fields plus the legacy
 * ledger snake_case aliases. The auth AuditLog serializes camelCase; the
 * aliases keep the row normalization's legacy-shape support covered.
 */
function auditEvent(overrides: Record<string, unknown> = {}) {
  const base = {
    event_id: '5f0c6a1e-8f43-4d0e-9c2a-1b7e4c5d6a70',
    church_id: 12,
    producer_name: 'auth-service',
    event_type: 'MEMBER_TIER',
    actor_id: 'audit-admin',
    actor_role: 'ADMIN',
    actor_scope: '12',
    target_type: 'MEMBER',
    target_id: '42',
    category: 'SECURITY',
    action: 'MEMBER_TIER_UPGRADED',
    source_service: 'api-service',
    correlation_id: '0b6f9d2c-3a41-4e58-8b7d-2c1a0f9e8d76',
    outcome: 'SUCCESS',
    occurred_at: '2026-12-10T09:30:00Z',
    // Display aliases for the Settings audit table.
    id: '5f0c6a1e-8f43-4d0e-9c2a-1b7e4c5d6a70',
    actorUsername: 'audit-admin',
    actorUserId: 1,
    resourceType: 'MEMBER',
    resourceId: '42',
    correlationId: '0b6f9d2c-3a41-4e58-8b7d-2c1a0f9e8d76',
    occurredAt: '2026-12-10T09:30:00Z',
  }
  return { ...base, ...overrides }
}

const AUDIT_EVENTS = [
  auditEvent(),
  auditEvent({
    event_id: '7a2d9c4b-1e63-4f8a-b5d0-3c9e8f7a6b21',
    id: '7a2d9c4b-1e63-4f8a-b5d0-3c9e8f7a6b21',
    action: 'AUDIT_READ_DENIED',
    outcome: 'DENIED',
    correlation_id: 'd4e3f2a1-6b5c-4789-a012-3456789abcde',
    correlationId: 'd4e3f2a1-6b5c-4789-a012-3456789abcde',
    occurred_at: '2026-12-10T09:31:00Z',
    occurredAt: '2026-12-10T09:31:00Z',
  }),
]

interface AuditState {
  /** Pathnames of every intercepted audit read. */
  paths: string[]
  /** Full URLs of every intercepted audit read. */
  urls: string[]
}

type AuditMode = 'records' | 'empty' | 'error'

/**
 * Intercepts every API call the portal makes. Bootstrap reads keep the shell
 * mounted; the audit read is answered per mode on the auth-owned gateway path.
 */
async function mockPortal(page: Page, mode: AuditMode, state: AuditState) {
  await page.route('**/api/**', async (route) => {
    const url = new URL(route.request().url())
    const path = url.pathname

    // Record every audit read, gateway or ledger, so the assertion can prove
    // the portal never bypasses the gateway. A direct ledger call is rejected,
    // never served from the fallback.
    if (path === AUDIT_GATEWAY_PATH || isLedgerPath(path)) {
      state.paths.push(path)
      state.urls.push(url.toString())
      if (isLedgerPath(path)) {
        return fulfillJson(route, { code: 'NOT_FOUND', message: 'Audit ledger is not a portal route' }, 404)
      }
      if (mode === 'error') {
        return fulfillJson(route, { code: 'INTERNAL_ERROR', message: AUDIT_ERROR }, 500)
      }
      const events = mode === 'records' ? AUDIT_EVENTS : []
      return fulfillJson(route, {
        data: { content: events, totalElements: events.length, number: 0, size: 50 },
      })
    }

    if (path === '/api/v1/me/permissions') return fulfillJson(route, { data: AUDIT_PERMISSIONS })
    if (path === '/api/v1/auth/onboarding/status') {
      return fulfillJson(route, {
        data: { onboardingRequired: false, passwordChangeRequired: false, profileRequired: false, missing: [] },
      })
    }
    if (path === '/api/v1/members/me/tier') {
      return fulfillJson(route, { data: { tier: 'COMMUNICANT', suspended: false, revoked: false, version: 1 } })
    }
    if (path === '/api/v1/roles') return fulfillJson(route, { data: [] })
    return fulfillJson(route, { data: [] })
  })
}

/** Opens Settings and the Audit Logs tab, the portal audit view. */
async function openAuditView(page: Page) {
  await page.goto('/settings')
  await expect(page.getByRole('heading', { name: 'Settings', level: 1 })).toBeVisible({ timeout: 15000 })
  const tab = page.getByRole('button', { name: 'Audit Logs' })
  await expect(tab).toBeVisible()
  await tab.click()
  await expect(tab).toHaveAttribute('aria-current', 'true')
}

/**
 * Asserts the audit view read through the gateway only: same origin as the
 * portal, the auth-owned audit route, and never the ledger host port (8086)
 * or the ledger database (3311). Any direct ledger call is recorded by the
 * mock and fails here, even though the mock rejects it with a 404.
 */
function expectGatewayOnlyAuditRead(state: AuditState, gatewayOrigin: string) {
  expect(state.paths, 'the portal audit view must call the gateway audit route').toContain(AUDIT_GATEWAY_PATH)
  expect(
    state.paths.filter(isLedgerPath),
    'the portal must never call the audit ledger directly',
  ).toEqual([])
  for (const raw of state.urls) {
    const url = new URL(raw)
    expect(url.origin).toBe(gatewayOrigin)
    expect(url.port).not.toBe('8086')
    expect(url.port).not.toBe('3311')
    expect(url.pathname).toBe(AUDIT_GATEWAY_PATH)
  }
}

test.describe('portal audit view through the gateway (T078)', () => {
  test('renders audit records and passes the WCAG 2.1 AA scan', async ({ page }) => {
    const state: AuditState = { paths: [], urls: [] }
    await authenticateAsAdmin(page)
    await mockPortal(page, 'records', state)
    await openAuditView(page)

    for (const event of AUDIT_EVENTS) {
      await expect(page.getByText(String(event.action))).toBeVisible({ timeout: 15000 })
    }
    await expect(page.getByText('audit-admin').first()).toBeVisible()
    await expect(page.getByText('SUCCESS', { exact: true })).toBeVisible()
    await expect(page.getByText('DENIED', { exact: true })).toBeVisible()

    expectGatewayOnlyAuditRead(state, new URL(page.url()).origin)
    await expectNoHorizontalOverflow(page)
    await expectNoA11yViolations(page, { include: ['.page'], exclude: A11Y_EXCLUDE })
  })

  test('shows the empty state when auth returns no events', async ({ page }) => {
    const state: AuditState = { paths: [], urls: [] }
    await authenticateAsAdmin(page)
    await mockPortal(page, 'empty', state)
    await openAuditView(page)

    await expect(page.getByText(/no audit (logs|events) found/i)).toBeVisible({ timeout: 15000 })
    expectGatewayOnlyAuditRead(state, new URL(page.url()).origin)
    await expectNoA11yViolations(page, { include: ['.page'], exclude: A11Y_EXCLUDE })
  })

  test('shows the error state when the audit read fails', async ({ page }) => {
    const state: AuditState = { paths: [], urls: [] }
    await authenticateAsAdmin(page)
    await mockPortal(page, 'error', state)
    await openAuditView(page)

    await expect(page.getByText(AUDIT_ERROR)).toBeVisible({ timeout: 15000 })
    expectGatewayOnlyAuditRead(state, new URL(page.url()).origin)
    await expectNoA11yViolations(page, { include: ['.page'], exclude: A11Y_EXCLUDE })
  })
})
