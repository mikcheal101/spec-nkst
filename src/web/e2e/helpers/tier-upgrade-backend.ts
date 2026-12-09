import type { Page, Route } from '@playwright/test'
import {
  authenticateTier,
  decodeTierSubject,
  encodeTierToken,
  fulfillContractDenial,
  fulfillEmptyRoles,
  fulfillTierJson,
  fulfillTierLedger,
  fulfillTierPermissions,
  springPage,
} from './member-tier'

/** Loopback mock backing the 020 guest-to-standard upgrade suite (tasks.md T040). */

export const CHURCH_A = 'c-a'
export const MEMBER_ID = 'm-1001'
export const UPGRADE_CORRELATION_ID = '9f3a2c1e-0000-4000-8000-000000000002'

export type Tier = 'GUEST' | 'STANDARD_MEMBER' | 'VERIFIED_COMMUNICANT'

export interface MemberState {
  memberId: string
  churchId: string
  tier: Tier
  version: number
  onboardingComplete: boolean
  suspended: boolean
}

export interface AuditEvent {
  eventType: string
  actorId: string
  targetMemberId: string | null
  beforeTier: Tier | 'NONE' | null
  afterTier: Tier | null
  correlationId: string
}

export interface UpgradeBackendState {
  member: MemberState
  auditEvents: AuditEvent[]
}

export const COMMUNICANT_ANNOUNCEMENT = {
  id: 'a-comm-1',
  churchId: CHURCH_A,
  audience: 'COMMUNICANT_ONLY',
  title: 'Communicant Assembly Memo',
}

export const ELIGIBLE_CONTRIBUTION = {
  id: 'c-elig-1',
  churchId: CHURCH_A,
  eligibleStandard: true,
  title: 'Eligible Thanksgiving Offering',
}

const TOKEN_DEFAULTS: Record<string, unknown> = {
  sub: 'guest-one',
  username: 'guest-one',
  uid: 701,
  churchId: CHURCH_A,
  memberTier: 'GUEST',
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

export function freshState(): UpgradeBackendState {
  return {
    member: {
      memberId: MEMBER_ID,
      churchId: CHURCH_A,
      tier: 'GUEST',
      version: 1,
      onboardingComplete: false,
      suspended: false,
    },
    auditEvents: [],
  }
}

export async function mockUpgradeBackend(page: Page, state: UpgradeBackendState): Promise<void> {
  await page.route('**/api/**', async (route: Route) => {
    const request = route.request()
    const url = new URL(request.url())
    const path = url.pathname
    const method = request.method()
    const actor = decodeTierSubject(request.headers()['authorization'] ?? null) ?? 'admin-a'

    if (path === '/api/v1/me/permissions') {
      await fulfillTierPermissions(route, 701)
      return
    }
    if (path === '/api/v1/roles') {
      await fulfillEmptyRoles(route)
      return
    }
    if (path === '/api/v1/members/me/tier' && method === 'GET') {
      // Authoritative session tier read (memberTierApi.getMyTier). Served
      // from server-side upgrade state, never from stale client claims, so a
      // reload after the tier-upgrade transition surfaces the new tier.
      await fulfillTierJson(route, {
        data: {
          tier: state.member.tier,
          suspended: state.member.suspended,
          revoked: false,
          version: state.member.version,
          churchId: state.member.churchId,
        },
      })
      return
    }
    if (path === `/api/v1/announcements/${COMMUNICANT_ANNOUNCEMENT.id}` && method === 'GET') {
      await fulfillContractDenial(route, path, UPGRADE_CORRELATION_ID)
      return
    }
    if (path === '/api/v1/announcements' && method === 'GET') {
      const general = {
        id: 'a-all-1',
        title: 'General Notice One',
        content: 'Visible to every tier.',
        priority: 'LOW',
        expiresAt: '2026-12-31T00:00:00Z',
        rolesAllowed: [],
      }
      await fulfillTierJson(route, springPage([general]))
      return
    }
    if (path === `/api/v1/contributions/${ELIGIBLE_CONTRIBUTION.id}` && method === 'GET') {
      if (state.member.tier === 'GUEST' || state.member.suspended) {
        await fulfillContractDenial(route, path, UPGRADE_CORRELATION_ID)
        return
      }
      await fulfillTierJson(route, { data: ELIGIBLE_CONTRIBUTION })
      return
    }
    if (path === `/api/v1/members/${MEMBER_ID}/tier-upgrade` && method === 'POST') {
      const body = request.postDataJSON() as { expectedVersion?: number } | null
      const expectedVersion = body?.expectedVersion
      if (expectedVersion !== state.member.version) {
        await fulfillTierJson(route, {
          timestamp: new Date().toISOString(),
          status: 409,
          error: 'Conflict',
          code: 'TIER_VERSION_CONFLICT',
          message: 'Tier version mismatch. Re-read the member and retry.',
          path,
          correlationId: request.headers()['x-correlation-id'] ?? UPGRADE_CORRELATION_ID,
          details: null,
        }, 409)
        return
      }
      if (!state.member.onboardingComplete) {
        // Incomplete onboarding rejects the upgrade; the tier stays Guest.
        // A blocked-attempt audit event is permitted, a TIER_UPGRADED row is not.
        state.auditEvents.push({
          eventType: 'ESCALATION_BLOCKED',
          actorId: actor,
          targetMemberId: MEMBER_ID,
          beforeTier: state.member.tier,
          afterTier: null,
          correlationId: request.headers()['x-correlation-id'] ?? UPGRADE_CORRELATION_ID,
        })
        await fulfillContractDenial(route, path, UPGRADE_CORRELATION_ID)
        return
      }
      const beforeTier = state.member.tier
      state.member.tier = 'STANDARD_MEMBER'
      state.member.version += 1
      const correlationId = request.headers()['x-correlation-id'] ?? UPGRADE_CORRELATION_ID
      state.auditEvents.push({
        eventType: 'TIER_UPGRADED',
        actorId: actor,
        targetMemberId: MEMBER_ID,
        beforeTier,
        afterTier: 'STANDARD_MEMBER',
        correlationId,
      })
      await fulfillTierJson(route, {
        memberId: MEMBER_ID,
        churchId: CHURCH_A,
        beforeTier: 'GUEST',
        afterTier: 'STANDARD_MEMBER',
        version: state.member.version,
        correlationId,
      })
      return
    }
    if (path === '/api/v1/auth/refresh' && method === 'POST') {
      // Session refresh mints tokens from server-side tier state, never from
      // stale client claims.
      const refreshed = buildToken({ memberTier: state.member.tier, cred_epoch: 1 })
      await fulfillTierJson(route, { data: { accessToken: refreshed, refreshToken: 'rotated-refresh-token' } })
      return
    }
    if (path === '/api/v1/audit-logs' && method === 'GET') {
      await fulfillTierLedger(route, url, state.auditEvents)
      return
    }
    await fulfillTierJson(route, { data: null })
  })
}
