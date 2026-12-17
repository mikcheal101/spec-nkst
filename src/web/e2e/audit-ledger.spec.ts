import { expect, test, type Page, type Route } from '@playwright/test'
import { expectNoA11yViolations, expectNoHorizontalOverflow } from './helpers/axe'

// T078 [US3] - Playwright coverage for the portal audit view through the
// gateway, including a WCAG 2.1 AA scan.
//
// Auth is a mocked JWT via addInitScript (the pattern used by
// e2e/portal-ux-layout-polish.spec.ts and e2e/dashboard-fallback.spec.ts), so
// no live credentials are needed. The audit read is intercepted, never taken
// from live ledger data: the audit-ledger service is not part of every local
// or CI stack, and an audit spec must not depend on whatever rows exist.
//
// The portal audit read is migrating from the auth-local alias
// (GET /api/v1/audit-logs, auth service) to the ledger canonical path
// (GET /api/v1/audit, nginx -> audit-ledger-service). Both are gateway routes
// on the same origin, so this spec intercepts either path and serves the same
// records: the ledger envelope is { events, total, page, size }, the auth-local
// alias is a Spring page. When the view switches to auditApi.listEvents() the
// recorded path becomes /api/v1/audit with no assertion change.

const SETTINGS_PERMISSIONS = ['SETTINGS:READ', 'ROLES:READ', 'USERS:READ']

/** Gateway audit read paths: ledger canonical first, auth-local alias second. */
const AUDIT_GATEWAY_PATHS = ['/api/v1/audit', '/api/v1/audit-logs']

const AUDIT_ERROR = 'Audit ledger read failed'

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
    permissions: SETTINGS_PERMISSIONS,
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
 * One ledger event with the snake_case ledger contract fields plus the
 * camelCase display aliases the Settings audit table reads. The ledger
 * presents snake_case keys; the portal table reads the aliases.
 */
function ledgerEvent(overrides: Record<string, unknown> = {}) {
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

const LEDGER_EVENTS = [
  ledgerEvent(),
  ledgerEvent({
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
 * mounted; the audit read is answered per mode on whichever gateway audit
 * path the view calls.
 */
async function mockPortal(page: Page, mode: AuditMode, state: AuditState) {
  await page.route('**/api/**', async (route) => {
    const url = new URL(route.request().url())
    const path = url.pathname

    if (AUDIT_GATEWAY_PATHS.includes(path)) {
      state.paths.push(path)
      state.urls.push(url.toString())
      if (mode === 'error') {
        return fulfillJson(route, { code: 'INTERNAL_ERROR', message: AUDIT_ERROR }, 500)
      }
      const events = mode === 'records' ? LEDGER_EVENTS : []
      if (path === '/api/v1/audit') {
        return fulfillJson(route, { events, total: events.length, page: 0, size: 50 })
      }
      return fulfillJson(route, {
        data: { content: events, totalElements: events.length, number: 0, size: 50 },
      })
    }

    if (path === '/api/v1/me/permissions') return fulfillJson(route, { data: SETTINGS_PERMISSIONS })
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
 * portal, a known audit route, and never the ledger host ports (8086) or the
 * ledger database (3311).
 */
function expectGatewayOnlyAuditRead(state: AuditState, gatewayOrigin: string) {
  expect(state.paths.length, 'the portal audit view must call a gateway audit route').toBeGreaterThan(0)
  for (const raw of state.urls) {
    const url = new URL(raw)
    expect(url.origin).toBe(gatewayOrigin)
    expect(url.port).not.toBe('8086')
    expect(url.port).not.toBe('3311')
    expect(AUDIT_GATEWAY_PATHS).toContain(url.pathname)
  }
}

test.describe('portal audit view through the gateway (T078)', () => {
  test('renders ledger records and passes the WCAG 2.1 AA scan', async ({ page }) => {
    const state: AuditState = { paths: [], urls: [] }
    await authenticateAsAdmin(page)
    await mockPortal(page, 'records', state)
    await openAuditView(page)

    for (const event of LEDGER_EVENTS) {
      await expect(page.getByText(String(event.action))).toBeVisible({ timeout: 15000 })
    }
    await expect(page.getByText('audit-admin').first()).toBeVisible()
    await expect(page.getByText('SUCCESS', { exact: true })).toBeVisible()
    await expect(page.getByText('DENIED', { exact: true })).toBeVisible()

    expectGatewayOnlyAuditRead(state, new URL(page.url()).origin)
    await expectNoHorizontalOverflow(page)
    await expectNoA11yViolations(page, { include: ['.page'], exclude: A11Y_EXCLUDE })
  })

  test('shows the empty state when the ledger returns no events', async ({ page }) => {
    const state: AuditState = { paths: [], urls: [] }
    await authenticateAsAdmin(page)
    await mockPortal(page, 'empty', state)
    await openAuditView(page)

    await expect(page.getByText(/no audit (logs|events) found/i)).toBeVisible({ timeout: 15000 })
    expectGatewayOnlyAuditRead(state, new URL(page.url()).origin)
    await expectNoA11yViolations(page, { include: ['.page'], exclude: A11Y_EXCLUDE })
  })

  test('shows the error state when the ledger read fails', async ({ page }) => {
    const state: AuditState = { paths: [], urls: [] }
    await authenticateAsAdmin(page)
    await mockPortal(page, 'error', state)
    await openAuditView(page)

    await expect(page.getByText(AUDIT_ERROR)).toBeVisible({ timeout: 15000 })
    expectGatewayOnlyAuditRead(state, new URL(page.url()).origin)
    await expectNoA11yViolations(page, { include: ['.page'], exclude: A11Y_EXCLUDE })
  })
})
