import type { Page, Route } from '@playwright/test'
import {
  contractDenialBody,
  decodeTierPrincipal,
  encodeTierToken,
  fulfillEmptyRoles,
  fulfillTierJson,
  fulfillTierLedger,
  fulfillTierPermissions,
  springPage,
} from './member-tier'

/**
 * Loopback mock backing the 020 Scenario 5 audit-ledger proof (tasks.md T098).
 *
 * Composes the guest-create, upgrade, approve, downgrade and blocked-attempt
 * edges in one backend so a single path can assert the exact-5 ledger shape.
 */

export const CHURCH_A = 'c-a'
export const MEMBER_ID = 'm-ledger-1'
export const LEDGER_CORRELATION_IDS = {
  create: '9f3a2c1e-ledger-0000-4000-000000000501',
  upgrade: '9f3a2c1e-ledger-0000-4000-000000000502',
  approve: '9f3a2c1e-ledger-0000-4000-000000000503',
  downgrade: '9f3a2c1e-ledger-0000-4000-000000000504',
  blocked: '9f3a2c1e-ledger-0000-4000-000000000505',
} as const

type Tier = 'GUEST' | 'STANDARD_MEMBER' | 'VERIFIED_COMMUNICANT'

interface LedgerMember {
  memberId: string
  churchId: string
  tier: Tier
  version: number
}

export interface LedgerRow {
  eventId: string
  eventType: 'GUEST_CREATED' | 'TIER_UPGRADED' | 'TIER_APPROVED' | 'TIER_DOWNGRADED' | 'ESCALATION_BLOCKED'
  actorId: string
  actorRole: string
  actorScope: string
  churchId: string
  targetMemberId: string
  beforeTier: Tier | 'NONE' | null
  afterTier: Tier | null
  correlationId: string
  timestamp: string
}

export interface LedgerState {
  member: LedgerMember | null
  rows: LedgerRow[]
}

export function ledgerToken(sub: string, role: string): string {
  return encodeTierToken({
    sub,
    username: sub,
    uid: sub === 'admin-a' ? 900 : sub === 'clerk-a' ? 801 : 950,
    churchId: CHURCH_A,
    memberTier: 'VERIFIED_COMMUNICANT',
    roles: [role],
    permissions: ['can_read_announcements', 'ANNOUNCEMENTS:READ'],
    sec_state_v: 1,
    must_change_password: false,
    onboarding_required: false,
    onboarding_missing: [] as string[],
    cred_state: 'ACTIVE',
    cred_epoch: 0,
  })
}

function stamp(state: LedgerState, row: Omit<LedgerRow, 'eventId' | 'timestamp'>): void {
  state.rows.push({
    ...row,
    eventId: `evt-${state.rows.length + 1}`,
    timestamp: new Date().toISOString(),
  })
}

export async function mockLedgerBackend(page: Page, state: LedgerState): Promise<void> {
  await page.route('**/api/**', async (route: Route) => {
    const request = route.request()
    const url = new URL(request.url())
    const path = url.pathname
    const method = request.method()
    const principal = decodeTierPrincipal(request.headers()['authorization'] ?? null)
    const correlationId = request.headers()['x-correlation-id'] ?? ''

    if (path === '/api/v1/me/permissions') {
      await fulfillTierPermissions(route, 900)
      return
    }
    if (path === '/api/v1/roles') {
      await fulfillEmptyRoles(route)
      return
    }
    if (path === '/api/v1/announcements' && method === 'GET') {
      await fulfillTierJson(route, springPage([]))
      return
    }
    if (path === '/api/v1/members/guests' && method === 'POST') {
      if (principal?.sub !== 'admin-a') {
        await route.fulfill({
          status: 403,
          headers: { 'X-Correlation-ID': correlationId },
          contentType: 'application/json',
          body: JSON.stringify(contractDenialBody(path, correlationId)),
        })
        return
      }
      state.member = { memberId: MEMBER_ID, churchId: CHURCH_A, tier: 'GUEST', version: 1 }
      stamp(state, {
        eventType: 'GUEST_CREATED',
        actorId: 'admin-a',
        actorRole: 'ADMIN',
        actorScope: CHURCH_A,
        churchId: CHURCH_A,
        targetMemberId: MEMBER_ID,
        beforeTier: 'NONE',
        afterTier: 'GUEST',
        correlationId,
      })
      await fulfillTierJson(route, { memberId: MEMBER_ID, churchId: CHURCH_A, tier: 'GUEST', version: 1, correlationId })
      return
    }
    if (path === `/api/v1/members/${MEMBER_ID}/tier-upgrade` && method === 'POST') {
      const member = state.member
      const body = request.postDataJSON() as { expectedVersion?: number } | null
      if (!member || body?.expectedVersion !== member.version || principal?.sub === MEMBER_ID || principal?.sub !== 'admin-a') {
        stamp(state, {
          eventType: 'ESCALATION_BLOCKED',
          actorId: principal?.sub ?? 'unknown',
          actorRole: 'SELF',
          actorScope: CHURCH_A,
          churchId: CHURCH_A,
          targetMemberId: MEMBER_ID,
          beforeTier: member?.tier ?? null,
          afterTier: null,
          correlationId,
        })
        await route.fulfill({
          status: 403,
          headers: { 'X-Correlation-ID': correlationId },
          contentType: 'application/json',
          body: JSON.stringify(contractDenialBody(path, correlationId)),
        })
        return
      }
      const beforeTier = member.tier
      member.tier = 'STANDARD_MEMBER'
      member.version += 1
      stamp(state, {
        eventType: 'TIER_UPGRADED',
        actorId: 'admin-a',
        actorRole: 'ADMIN',
        actorScope: CHURCH_A,
        churchId: CHURCH_A,
        targetMemberId: MEMBER_ID,
        beforeTier,
        afterTier: 'STANDARD_MEMBER',
        correlationId,
      })
      await fulfillTierJson(route, { memberId: MEMBER_ID, beforeTier, afterTier: 'STANDARD_MEMBER', version: member.version, correlationId })
      return
    }
    if (path === `/api/v1/members/${MEMBER_ID}/communicant-approval` && method === 'POST') {
      const member = state.member
      if (!member || member.tier !== 'STANDARD_MEMBER' || principal?.sub !== 'clerk-a') {
        await route.fulfill({
          status: 403,
          headers: { 'X-Correlation-ID': correlationId },
          contentType: 'application/json',
          body: JSON.stringify(contractDenialBody(path, correlationId)),
        })
        return
      }
      member.tier = 'VERIFIED_COMMUNICANT'
      member.version += 1
      stamp(state, {
        eventType: 'TIER_APPROVED',
        actorId: 'clerk-a',
        actorRole: 'CLERK',
        actorScope: CHURCH_A,
        churchId: CHURCH_A,
        targetMemberId: MEMBER_ID,
        beforeTier: 'STANDARD_MEMBER',
        afterTier: 'VERIFIED_COMMUNICANT',
        correlationId,
      })
      await fulfillTierJson(route, { memberId: MEMBER_ID, beforeTier: 'STANDARD_MEMBER', afterTier: 'VERIFIED_COMMUNICANT', version: member.version, correlationId })
      return
    }
    if (path === `/api/v1/members/${MEMBER_ID}/tier-downgrade` && method === 'POST') {
      const member = state.member
      if (!member || member.tier !== 'VERIFIED_COMMUNICANT' || principal?.sub !== 'admin-a') {
        await route.fulfill({
          status: 403,
          headers: { 'X-Correlation-ID': correlationId },
          contentType: 'application/json',
          body: JSON.stringify(contractDenialBody(path, correlationId)),
        })
        return
      }
      member.tier = 'STANDARD_MEMBER'
      member.version += 1
      stamp(state, {
        eventType: 'TIER_DOWNGRADED',
        actorId: 'admin-a',
        actorRole: 'ADMIN',
        actorScope: CHURCH_A,
        churchId: CHURCH_A,
        targetMemberId: MEMBER_ID,
        beforeTier: 'VERIFIED_COMMUNICANT',
        afterTier: 'STANDARD_MEMBER',
        correlationId,
      })
      await fulfillTierJson(route, { memberId: MEMBER_ID, beforeTier: 'VERIFIED_COMMUNICANT', afterTier: 'STANDARD_MEMBER', version: member.version, correlationId })
      return
    }
    if (path === '/api/v1/audit-logs' && method === 'GET') {
      await fulfillTierLedger(route, url, state.rows)
      return
    }
    await fulfillTierJson(route, { data: null })
  })
}

