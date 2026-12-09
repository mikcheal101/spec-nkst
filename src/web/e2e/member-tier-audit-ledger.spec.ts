import { expect, test, type Page } from '@playwright/test'
import { apiFetchTier, authenticateTier, type TierApiResult } from './helpers/member-tier'
import {
  CHURCH_A,
  LEDGER_CORRELATION_IDS,
  ledgerToken,
  MEMBER_ID,
  mockLedgerBackend,
  type LedgerRow,
  type LedgerState,
} from './helpers/tier-ledger-backend'

/**
 * 020 — Member classification tiers, US5 audit-ledger exact-count proof
 * (tasks.md T098, quickstart Scenario 5, SC-006).
 *
 * ONE web path drives the full ledger sequence against the audit-logs query
 * shape (`GET /api/v1/audit-logs?targetMemberId=<id>`) and asserts exactly 5
 * rows: GUEST_CREATED, TIER_UPGRADED, TIER_APPROVED, TIER_DOWNGRADED and one
 * ESCALATION_BLOCKED for the unauthorized self-elevation — each with complete
 * fields and secret-free payloads.
 *
 * Why loopback-mocked here instead of live: the web E2E tier suites run
 * entirely against a loopback route mock (composed in
 * e2e/helpers/tier-ledger-backend.ts) with no live api-service behind them,
 * and the CI web gate (`test:e2e:ci`) serves only the search specs — it does
 * not serve tier write endpoints or the ledger to web E2E. The authoritative
 * ledger-backed exact-5 proof therefore lives at API level in
 * TierAuditLedgerIT (tasks.md T080). When the CI stack serves tier
 * transitions plus audit-logs to web E2E, drop the route mock and point this
 * same sequence at the live base without changing assertions.
 */

function apiFetch(
  page: Page,
  method: string,
  path: string,
  options: { token?: string | null; body?: unknown; correlationId?: string } = {},
): Promise<TierApiResult> {
  return apiFetchTier(page, method, path, options)
}

test.describe('020 audit ledger holds exactly one row per Scenario 5 action (US5)', () => {
  test('create, upgrade, approve, downgrade and one blocked attempt yield exactly 5 rows', async ({ page }) => {
    const state: LedgerState = { member: null, rows: [] }
    await authenticateTier(page, ledgerToken('admin-a', 'ADMIN'))
    await mockLedgerBackend(page, state)
    await page.goto('/announcements')

    const adminToken = ledgerToken('admin-a', 'ADMIN')
    const clerkToken = ledgerToken('clerk-a', 'CLERK')

    const created = await apiFetch(page, 'POST', '/api/v1/members/guests', {
      token: adminToken,
      body: { churchId: CHURCH_A, displayName: 'Ledger Case' },
      correlationId: LEDGER_CORRELATION_IDS.create,
    })
    expect(created.status).toBe(200)

    const upgraded = await apiFetch(page, 'POST', `/api/v1/members/${MEMBER_ID}/tier-upgrade`, {
      token: adminToken,
      body: { expectedVersion: 1 },
      correlationId: LEDGER_CORRELATION_IDS.upgrade,
    })
    expect(upgraded.status).toBe(200)

    const approved = await apiFetch(page, 'POST', `/api/v1/members/${MEMBER_ID}/communicant-approval`, {
      token: clerkToken,
      body: { expectedVersion: 2, approved: true },
      correlationId: LEDGER_CORRELATION_IDS.approve,
    })
    expect(approved.status).toBe(200)

    const downgraded = await apiFetch(page, 'POST', `/api/v1/members/${MEMBER_ID}/tier-downgrade`, {
      token: adminToken,
      body: { expectedVersion: 3, targetTier: 'Standard Member', reason: 'Role review' },
      correlationId: LEDGER_CORRELATION_IDS.downgrade,
    })
    expect(downgraded.status).toBe(200)

    // Unauthorized self-elevation: the member attempts its own upgrade.
    const selfToken = ledgerToken(MEMBER_ID, 'SELF')
    const blocked = await apiFetch(page, 'POST', `/api/v1/members/${MEMBER_ID}/tier-upgrade`, {
      token: selfToken,
      body: { expectedVersion: 4 },
      correlationId: LEDGER_CORRELATION_IDS.blocked,
    })
    expect(blocked.status).toBe(403)
    expect((blocked.body as Record<string, unknown>).code).toBe('AUTHZ_FORBIDDEN')

    // Ledger-backed exact-count proof filtered by the target member.
    const ledger = await apiFetch(page, 'GET', `/api/v1/audit-logs?targetMemberId=${MEMBER_ID}&page=0&size=20`, {
      token: adminToken,
    })
    expect(ledger.status).toBe(200)
    const content = (ledger.body as { data: { content: LedgerRow[]; totalElements: number } }).data
    expect(content.totalElements).toBe(5)
    expect(content.content).toHaveLength(5)
    expect(content.content.map((row) => row.eventType)).toEqual([
      'GUEST_CREATED',
      'TIER_UPGRADED',
      'TIER_APPROVED',
      'TIER_DOWNGRADED',
      'ESCALATION_BLOCKED',
    ])

    const expected: Array<Pick<LedgerRow, 'eventType' | 'actorId' | 'beforeTier' | 'afterTier' | 'correlationId'>> = [
      { eventType: 'GUEST_CREATED', actorId: 'admin-a', beforeTier: 'NONE', afterTier: 'GUEST', correlationId: LEDGER_CORRELATION_IDS.create },
      { eventType: 'TIER_UPGRADED', actorId: 'admin-a', beforeTier: 'GUEST', afterTier: 'STANDARD_MEMBER', correlationId: LEDGER_CORRELATION_IDS.upgrade },
      { eventType: 'TIER_APPROVED', actorId: 'clerk-a', beforeTier: 'STANDARD_MEMBER', afterTier: 'VERIFIED_COMMUNICANT', correlationId: LEDGER_CORRELATION_IDS.approve },
      { eventType: 'TIER_DOWNGRADED', actorId: 'admin-a', beforeTier: 'VERIFIED_COMMUNICANT', afterTier: 'STANDARD_MEMBER', correlationId: LEDGER_CORRELATION_IDS.downgrade },
      { eventType: 'ESCALATION_BLOCKED', actorId: MEMBER_ID, beforeTier: 'STANDARD_MEMBER', afterTier: null, correlationId: LEDGER_CORRELATION_IDS.blocked },
    ]
    for (const [index, want] of expected.entries()) {
      const row = content.content[index] as LedgerRow
      expect(row.targetMemberId).toBe(MEMBER_ID)
      expect(row.churchId).toBe(CHURCH_A)
      expect(row.actorId).toBe(want.actorId)
      expect(row.actorRole).toBeTruthy()
      expect(row.actorScope).toBe(CHURCH_A)
      expect(row.eventType).toBe(want.eventType)
      expect(row.beforeTier).toBe(want.beforeTier)
      expect(row.afterTier).toBe(want.afterTier)
      expect(row.correlationId).toBe(want.correlationId)
      expect(row.eventId).toBeTruthy()
      expect(row.timestamp).toBeTruthy()
    }

    // Payloads are secret-free: no credentials, tokens or secrets leak in.
    const serialized = JSON.stringify(content.content)
    expect(serialized).not.toMatch(/password|secret|refreshToken|accessToken|eyJ[A-Za-z0-9_-]{8,}/i)

    // The unfiltered ledger holds no extra rows for this sequence either.
    const unfiltered = await apiFetch(page, 'GET', '/api/v1/audit-logs?page=0&size=20', { token: adminToken })
    expect((unfiltered.body as { data: { content: LedgerRow[] } }).data.content).toHaveLength(5)
  })
})
