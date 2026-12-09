import type { Page, Route } from '@playwright/test'
import {
  authenticateTier,
  encodeTierToken,
  fulfillContractDenial,
  fulfillEmptyRoles,
  fulfillTierJson,
  fulfillTierLedger,
  fulfillTierPermissions,
  springPage,
} from './member-tier'

/** Loopback mock backing the 020 downgrade/suspend/revoke suite (tasks.md T068). */

export const CHURCH_A = 'c-a'
export const MEMBER_ID = 'm-1001'
export const DOWNGRADE_CORRELATION_ID = '9f3a2c1e-0000-4000-8000-000000000004'

export type Tier = 'GUEST' | 'STANDARD_MEMBER' | 'VERIFIED_COMMUNICANT'

export interface MemberState {
  memberId: string
  churchId: string
  tier: Tier
  version: number
  suspended: boolean
  revoked: boolean
}

export interface AuditEvent {
  eventType: string
  actorId: string
  targetMemberId: string | null
  beforeTier: Tier | null
  afterTier: Tier | null
  correlationId: string
}

export interface DowngradeBackendState {
  member: MemberState
  auditEvents: AuditEvent[]
}

export const GENERAL_ROW = {
  id: 'a-all-1',
  title: 'General Notice One',
  content: 'Visible to every tier.',
  priority: 'LOW',
  expiresAt: '2026-12-31T00:00:00Z',
  rolesAllowed: [],
  audience: 'all',
}

/** Targeted announcement: visible to Standard Member and above, denied at Guest level. */
export const TARGETED_ROW = {
  id: 'a-targeted-1',
  title: 'Targeted Standard Briefing',
  content: 'Restricted standard-member briefing content.',
  priority: 'HIGH',
  expiresAt: '2026-12-31T00:00:00Z',
  rolesAllowed: [],
  audience: 'targeted',
}

/** Eligible contribution: visible to Standard Member and above, denied at Guest level. */
export const ELIGIBLE_CONTRIBUTION = {
  id: 'c-elig-1',
  churchId: CHURCH_A,
  title: 'Eligible Thanksgiving Offering',
  content: 'Eligible contribution record.',
}

const TOKEN_DEFAULTS: Record<string, unknown> = {
  sub: 'communicant-one',
  username: 'communicant-one',
  uid: 703,
  churchId: CHURCH_A,
  memberTier: 'VERIFIED_COMMUNICANT',
  memberId: MEMBER_ID,
  roles: [] as string[],
  permissions: ['can_read_announcements', 'can_read_contribution', 'ANNOUNCEMENTS:READ'],
  sec_state_v: 1,
  must_change_password: false,
  onboarding_required: false,
  onboarding_missing: [] as string[],
  cred_state: 'ACTIVE',
  cred_epoch: 0,
}

export function buildToken(overrides: Record<string, unknown> = {}): string {
  return encodeTierToken({ ...TOKEN_DEFAULTS, ...overrides })
}

export function authenticate(page: Page, overrides: Record<string, unknown> = {}): Promise<string> {
  return authenticateTier(page, buildToken(overrides))
}

export const ADMIN_TOKEN = () => buildToken({ sub: 'admin-a', uid: 900 })

export function freshState(): DowngradeBackendState {
  return {
    member: {
      memberId: MEMBER_ID,
      churchId: CHURCH_A,
      tier: 'VERIFIED_COMMUNICANT',
      version: 3,
      suspended: false,
      revoked: false,
    },
    auditEvents: [],
  }
}

export async function mockDowngradeBackend(page: Page, state: DowngradeBackendState): Promise<void> {
  await page.route('**/api/**', async (route: Route) => {
    const request = route.request()
    const url = new URL(request.url())
    const path = url.pathname
    const method = request.method()
    const correlationId = request.headers()['x-correlation-id'] ?? DOWNGRADE_CORRELATION_ID

    if (path === '/api/v1/me/permissions') {
      await fulfillTierPermissions(route, 703)
      return
    }
    if (path === '/api/v1/roles') {
      await fulfillEmptyRoles(route)
      return
    }
    if (path === '/api/v1/members/me/tier' && method === 'GET') {
      // Authoritative session tier read (memberTierApi.getMyTier). Served
      // from server-side downgrade/suspend/revoke state so a reload with the
      // existing token reflects the narrowed access immediately: downgraded
      // members read STANDARD_MEMBER, suspended members Guest-level, and
      // revoked members lose ALL access (revoked: true).
      await fulfillTierJson(route, {
        data: {
          tier: state.member.tier,
          suspended: state.member.suspended,
          revoked: state.member.revoked,
          version: state.member.version,
          churchId: state.member.churchId,
        },
      })
      return
    }
    if (path === '/api/v1/announcements' && method === 'GET') {
      if (state.member.revoked) {
        await fulfillContractDenial(route, path, DOWNGRADE_CORRELATION_ID)
        return
      }
      // User scope only: contributions + announcements (general/targeted).
      // Suspended members read Guest-level: audience ALL only. Standard
      // Member and above read ALL plus TARGETED.
      if (state.member.suspended || state.member.tier === 'GUEST') {
        await fulfillTierJson(route, springPage([GENERAL_ROW]))
        return
      }
      await fulfillTierJson(route, springPage([GENERAL_ROW, TARGETED_ROW]))
      return
    }
    if (path === `/api/v1/announcements/${TARGETED_ROW.id}` && method === 'GET') {
      if (!state.member.revoked && !state.member.suspended && state.member.tier !== 'GUEST') {
        await fulfillTierJson(route, { data: TARGETED_ROW })
        return
      }
      await fulfillContractDenial(route, path, DOWNGRADE_CORRELATION_ID)
      return
    }
    if (path === `/api/v1/contributions/${ELIGIBLE_CONTRIBUTION.id}` && method === 'GET') {
      if (!state.member.revoked && !state.member.suspended && state.member.tier !== 'GUEST') {
        await fulfillTierJson(route, { data: ELIGIBLE_CONTRIBUTION })
        return
      }
      await fulfillContractDenial(route, path, DOWNGRADE_CORRELATION_ID)
      return
    }
    if (
      (path.startsWith('/api/v1/announcements/') || path.startsWith('/api/v1/contributions/')) &&
      method === 'GET'
    ) {
      // Fail closed with no existence disclosure: unknown ids share the
      // identical 403 shape.
      await fulfillContractDenial(route, path, DOWNGRADE_CORRELATION_ID)
      return
    }
    const transitionMatch = path.match(/^\/api\/v1\/members\/([^/]+)\/(tier-downgrade|tier-suspend|tier-revoke)$/)
    if (transitionMatch && method === 'POST') {
      const edge = transitionMatch[2] ?? ''
      const body = request.postDataJSON() as { expectedVersion?: number; targetTier?: string; reason?: string } | null
      if (typeof body?.reason !== 'string' || body.reason.trim().length === 0) {
        // tier-transitions.md reason rule: SUSPEND, DOWNGRADE and REVOKE
        // require a non-blank reason; failure is 400 VALIDATION_ERROR.
        await fulfillTierJson(route, {
          timestamp: new Date().toISOString(),
          status: 400,
          error: 'Bad Request',
          code: 'VALIDATION_ERROR',
          message: 'A non-blank reason is required for suspend, downgrade and revoke.',
          path,
          correlationId,
          details: null,
        }, 400)
        return
      }
      if (body?.expectedVersion !== state.member.version) {
        await fulfillTierJson(route, {
          timestamp: new Date().toISOString(),
          status: 409,
          error: 'Conflict',
          code: 'TIER_VERSION_CONFLICT',
          message: 'Tier version mismatch. Re-read the member and retry.',
          path,
          correlationId,
          details: null,
        }, 409)
        return
      }
      const beforeTier = state.member.tier
      if (edge === 'tier-downgrade') {
        state.member.tier = 'STANDARD_MEMBER'
        state.member.version += 1
        state.auditEvents.push({
          eventType: 'TIER_DOWNGRADED',
          actorId: 'admin-a',
          targetMemberId: MEMBER_ID,
          beforeTier,
          afterTier: 'STANDARD_MEMBER',
          correlationId,
        })
        await fulfillTierJson(route, {
          memberId: MEMBER_ID,
          churchId: CHURCH_A,
          beforeTier,
          afterTier: 'STANDARD_MEMBER',
          version: state.member.version,
          correlationId,
        })
        return
      }
      if (edge === 'tier-suspend') {
        state.member.suspended = true
        state.member.version += 1
        state.auditEvents.push({
          eventType: 'TIER_SUSPENDED',
          actorId: 'admin-a',
          targetMemberId: MEMBER_ID,
          beforeTier,
          afterTier: beforeTier,
          correlationId,
        })
        await fulfillTierJson(route, {
          memberId: MEMBER_ID,
          churchId: CHURCH_A,
          beforeTier,
          afterTier: beforeTier,
          version: state.member.version,
          correlationId,
        })
        return
      }
      state.member.revoked = true
      state.member.version += 1
      state.auditEvents.push({
        eventType: 'TIER_REVOKED',
        actorId: 'admin-a',
        targetMemberId: MEMBER_ID,
        beforeTier,
        afterTier: null,
        correlationId,
      })
      await fulfillTierJson(route, {
        memberId: MEMBER_ID,
        churchId: CHURCH_A,
        beforeTier,
        afterTier: null,
        version: state.member.version,
        correlationId,
      })
      return
    }
    if (path === '/api/v1/audit-logs' && method === 'GET') {
      await fulfillTierLedger(route, url, state.auditEvents)
      return
    }
    await fulfillTierJson(route, { data: null })
  })
}
