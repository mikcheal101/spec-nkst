import { expect, test, type Page } from '@playwright/test'
import {
  apiFetchTier,
  expectContractDenial,
  tierDenialSignature,
  type TierApiResult,
} from './helpers/member-tier'
import {
  authenticate,
  buildToken,
  CHURCH_A,
  CHURCH_B,
  CHURCH_B_GENERAL,
  COMMUNICANT_ONE,
  GUEST_CORRELATION_ID,
  mockGuestBackend,
  TARGETED_ONE,
  type AnnouncementRow,
  type AuditEvent,
  type GuestBackendState,
} from './helpers/tier-guest-backend'

/**
 * 020 — Member classification tiers, US1 guest journeys (tasks.md T026).
 *
 * Covers quickstart Scenario 1 plus negative cases N1 (self-registration
 * bypass), N2 (direct deep-link access) and N5 (cross-church IDOR), all
 * against deterministic mocked API responses.
 *
 * Denial-shape assertions follow contracts/guard-errors.md exactly: every
 * authenticated-but-unauthorized read returns status 403 with
 * `{ status: 403, error: 'Forbidden', code: 'AUTHZ_FORBIDDEN',
 * message: 'Access denied', details: null }`, the request path only, and an
 * `X-Correlation-ID` echo. Denied-existing and nonexistent ids share the
 * identical shape so the caller cannot distinguish them.
 *
 * Loopback scope: the mocked stack stands in for auth on
 * http://localhost:81 and api-service on http://localhost:82. No Docker
 * dependency is required for these journeys. Route handlers live in
 * e2e/helpers/tier-guest-backend.ts; shared token, fetch and denial
 * primitives live in e2e/helpers/member-tier.ts.
 */

function apiFetch(
  page: Page,
  method: string,
  path: string,
  options: { token?: string | null; body?: unknown; correlationId?: string } = {},
): Promise<TierApiResult> {
  return apiFetchTier(page, method, path, { ...options, fallbackId: GUEST_CORRELATION_ID })
}

test.describe('020 guest sees only general announcements (Scenario 1)', () => {
  test('announcement list is scoped to audience ALL with a matching total', async ({ page }) => {
    const state: GuestBackendState = { guests: [], auditEvents: [] }
    const token = await authenticate(page)
    await mockGuestBackend(page, state)
    await page.goto('/announcements')

    const list = await apiFetch(page, 'GET', `/api/v1/announcements?churchId=${CHURCH_A}`, { token })
    expect(list.status).toBe(200)
    const springPage = (list.body as { data: { content: AnnouncementRow[]; totalElements: number } }).data
    // The scoped total equals the count of audience-ALL rows for church A.
    expect(springPage.totalElements).toBe(2)
    expect(springPage.content).toHaveLength(2)
    expect(springPage.content.map((row) => row.audience)).toEqual(['ALL', 'ALL'])
    expect(springPage.content.map((row) => row.churchId)).toEqual([CHURCH_A, CHURCH_A])

    await page.goto('/announcements')
    await expect(page.getByText('General Notice One')).toBeVisible()
    await expect(page.getByText('General Notice Two')).toBeVisible()
    await expect(page.getByText('Targeted Standard Briefing')).toHaveCount(0)
    await expect(page.getByText('Communicant Assembly Memo')).toHaveCount(0)
    await expect(page.getByText('2 announcements')).toBeVisible()
  })

  test('sermon, contribution and communicant reads share the identical 403 shape', async ({ page }) => {
    const state: GuestBackendState = { guests: [], auditEvents: [] }
    const token = await authenticate(page)
    await mockGuestBackend(page, state)
    await page.goto('/announcements')

    const sermon = await apiFetch(page, 'GET', '/api/v1/sermons/s-77', { token })
    const contribution = await apiFetch(page, 'GET', '/api/v1/contributions/c-77', { token })
    const communicant = await apiFetch(page, 'GET', `/api/v1/announcements/${COMMUNICANT_ONE.id}`, { token })
    const targeted = await apiFetch(page, 'GET', `/api/v1/announcements/${TARGETED_ONE.id}`, { token })

    expectContractDenial(sermon, '/api/v1/sermons/s-77', GUEST_CORRELATION_ID)
    expectContractDenial(contribution, '/api/v1/contributions/c-77', GUEST_CORRELATION_ID)
    expectContractDenial(communicant, `/api/v1/announcements/${COMMUNICANT_ONE.id}`, GUEST_CORRELATION_ID)
    expectContractDenial(targeted, `/api/v1/announcements/${TARGETED_ONE.id}`, GUEST_CORRELATION_ID)

    // N2: nonexistent ids are indistinguishable from denied ids.
    const missingSermon = await apiFetch(page, 'GET', '/api/v1/sermons/does-not-exist', { token })
    const missingAnnouncement = await apiFetch(page, 'GET', '/api/v1/announcements/does-not-exist', { token })
    expectContractDenial(missingSermon, '/api/v1/sermons/does-not-exist', GUEST_CORRELATION_ID)
    expectContractDenial(missingAnnouncement, '/api/v1/announcements/does-not-exist', GUEST_CORRELATION_ID)
    expect(tierDenialSignature(missingSermon.body)).toEqual(tierDenialSignature(sermon.body))
    expect(tierDenialSignature(missingAnnouncement.body)).toEqual(tierDenialSignature(communicant.body))
  })

  test('N1 unauthenticated guest creation fails closed and records one audit event', async ({ page }) => {
    const state: GuestBackendState = { guests: [], auditEvents: [] }
    await authenticate(page)
    await mockGuestBackend(page, state)
    await page.goto('/announcements')

    const unauthenticated = await apiFetch(page, 'POST', '/api/v1/members/guests', {
      token: null,
      body: { churchId: CHURCH_A, displayName: 'Attacker' },
    })
    expect(unauthenticated.status).toBe(401)
    expect(state.guests).toHaveLength(0)

    // A Guest principal cannot self-register another Guest either.
    const guestToken = buildToken()
    const selfRegistration = await apiFetch(page, 'POST', '/api/v1/members/guests', {
      token: guestToken,
      body: { churchId: CHURCH_A, displayName: 'Attacker' },
    })
    expectContractDenial(selfRegistration, '/api/v1/members/guests', GUEST_CORRELATION_ID)
    expect(state.guests).toHaveLength(0)

    const ledger = await apiFetch(page, 'GET', '/api/v1/audit-logs?targetMemberId=&page=0&size=20', {
      token: guestToken,
    })
    expect(ledger.status).toBe(200)
    const blocked = (ledger.body as { data: { content: AuditEvent[] } }).data.content.filter(
      (event) => event.eventType === 'ESCALATION_BLOCKED',
    )
    expect(blocked.length).toBeGreaterThanOrEqual(1)
  })

  test('N5 cross-church reads and clerk actions return 403 with no church-B data', async ({ page }) => {
    const state: GuestBackendState = { guests: [], auditEvents: [] }
    const token = await authenticate(page)
    await mockGuestBackend(page, state)
    await page.goto('/announcements')

    const crossRead = await apiFetch(page, 'GET', `/api/v1/announcements?churchId=${CHURCH_B}`, { token })
    expectContractDenial(crossRead, `/api/v1/announcements?churchId=${CHURCH_B}`, GUEST_CORRELATION_ID)

    const crossApproval = await apiFetch(page, 'POST', '/api/v1/members/m-church-b-member/communicant-approval', {
      token,
      body: { expectedVersion: 1, approved: true },
    })
    expectContractDenial(crossApproval, '/api/v1/members/m-church-b-member/communicant-approval', GUEST_CORRELATION_ID)
    expect(JSON.stringify(crossApproval.body)).not.toContain(CHURCH_B_GENERAL.content)

    const ledger = await apiFetch(page, 'GET', '/api/v1/audit-logs?page=0&size=20', { token })
    const blocked = (ledger.body as { data: { content: AuditEvent[] } }).data.content.filter(
      (event) => event.eventType === 'ESCALATION_BLOCKED',
    )
    expect(blocked.length).toBeGreaterThanOrEqual(2)
  })

  test('denial surface shows upgrade guidance and no restricted content', async ({ page }) => {
    const state: GuestBackendState = { guests: [], auditEvents: [] }
    await authenticate(page)
    await mockGuestBackend(page, state)
    await page.goto('/announcements')

    // T022 renders the Guest-only list with denial states and upgrade guidance.
    await expect(page.getByText('General Notice One')).toBeVisible()
    await expect(page.locator('body')).toContainText(/upgrade|complete.*onboarding|verification/i)
    await expect(page.getByText('Targeted Standard Briefing')).toHaveCount(0)
    await expect(page.getByText('Communicant Assembly Memo')).toHaveCount(0)
    await expect(page.getByText('Church B General Notice')).toHaveCount(0)
  })
})
