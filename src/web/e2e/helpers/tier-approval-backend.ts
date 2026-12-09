import type { Page, Route } from '@playwright/test'
import {
  authenticateTier,
  contractDenialBody,
  decodeTierPrincipal,
  encodeTierToken,
  fulfillEmptyRoles,
  fulfillTierJson,
  fulfillTierLedger,
  fulfillTierPermissions,
  springPage,
} from './member-tier'

/** Loopback mock backing the 020 clerk-approval suite (tasks.md T052). */

export const CHURCH_A = 'c-a'
export const CHURCH_B = 'c-b'
export const MEMBER_ID = 'm-1001'
export const MEMBER_B_ID = 'm-2001'
export const APPROVAL_CORRELATION_ID = '9f3a2c1e-0000-4000-8000-000000000003'

export type Tier = 'GUEST' | 'STANDARD_MEMBER' | 'VERIFIED_COMMUNICANT'

export interface MemberState {
  memberId: string
  churchId: string
  tier: Tier
  version: number
  baptismApproved: boolean
  communicantEvidenceApproved: boolean
}

export interface AuditEvent {
  eventType: string
  actorId: string
  targetMemberId: string | null
  beforeTier: Tier | null
  afterTier: Tier | null
  correlationId: string
}

export interface ApprovalBackendState {
  members: Record<string, MemberState>
  auditEvents: AuditEvent[]
}

export const COMMUNICANT_ANNOUNCEMENT = {
  id: 'a-comm-1',
  title: 'Communicant Assembly Memo',
  content: 'Restricted communicant-only assembly content.',
}

const TOKEN_DEFAULTS: Record<string, unknown> = {
  sub: 'standard-member-one',
  username: 'standard-member-one',
  uid: 702,
  churchId: CHURCH_A,
  memberTier: 'STANDARD_MEMBER',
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

export const CLERK_A_TOKEN = () => buildToken({ sub: 'clerk-a', uid: 801, churchId: CHURCH_A, memberTier: 'VERIFIED_COMMUNICANT' })
export const CLERK_B_TOKEN = () => buildToken({ sub: 'clerk-b', uid: 802, churchId: CHURCH_B, memberTier: 'VERIFIED_COMMUNICANT' })

async function fulfillDenial(route: Route, path: string, state: ApprovalBackendState, targetMemberId: string | null) {
  const request = route.request()
  const correlationId = request.headers()['x-correlation-id'] ?? APPROVAL_CORRELATION_ID
  state.auditEvents.push({
    eventType: 'ESCALATION_BLOCKED',
    actorId: decodeTierPrincipal(request.headers()['authorization'] ?? null)?.sub ?? 'unknown',
    targetMemberId,
    beforeTier: targetMemberId ? (state.members[targetMemberId]?.tier ?? null) : null,
    afterTier: null,
    correlationId,
  })
  await route.fulfill({
    status: 403,
    headers: { 'X-Correlation-ID': correlationId },
    contentType: 'application/json',
    body: JSON.stringify(contractDenialBody(path, correlationId)),
  })
}

export function freshState(): ApprovalBackendState {
  return {
    members: {
      [MEMBER_ID]: {
        memberId: MEMBER_ID,
        churchId: CHURCH_A,
        tier: 'STANDARD_MEMBER',
        version: 2,
        baptismApproved: true,
        communicantEvidenceApproved: true,
      },
      [MEMBER_B_ID]: {
        memberId: MEMBER_B_ID,
        churchId: CHURCH_B,
        tier: 'STANDARD_MEMBER',
        version: 1,
        baptismApproved: true,
        communicantEvidenceApproved: true,
      },
    },
    auditEvents: [],
  }
}

export async function mockApprovalBackend(page: Page, state: ApprovalBackendState): Promise<void> {
  await page.route('**/api/**', async (route: Route) => {
    const request = route.request()
    const url = new URL(request.url())
    const path = url.pathname
    const method = request.method()

    if (path === '/api/v1/me/permissions') {
      await fulfillTierPermissions(route, 702)
      return
    }
    if (path === '/api/v1/roles') {
      await fulfillEmptyRoles(route)
      return
    }
    if (path === '/api/v1/members/me/tier' && method === 'GET') {
      // Authoritative session tier read (memberTierApi.getMyTier). Served
      // from the target member's server-side state so a reload after the
      // clerk approval surfaces Verified Communicant.
      const self = state.members[MEMBER_ID]
      await fulfillTierJson(route, {
        data: {
          tier: self?.tier ?? 'STANDARD_MEMBER',
          suspended: false,
          revoked: false,
          version: self?.version ?? 2,
          churchId: self?.churchId ?? CHURCH_A,
        },
      })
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
    if (path === `/api/v1/announcements/${COMMUNICANT_ANNOUNCEMENT.id}` && method === 'GET') {
      const member = state.members[MEMBER_ID]
      if (member.tier === 'VERIFIED_COMMUNICANT') {
        await fulfillTierJson(route, { data: COMMUNICANT_ANNOUNCEMENT })
        return
      }
      await fulfillDenial(route, path, state, MEMBER_ID)
      return
    }
    const approvalMatch = path.match(/^\/api\/v1\/members\/([^/]+)\/communicant-approval$/)
    if (approvalMatch && method === 'POST') {
      const targetId = approvalMatch[1] ?? ''
      const target = state.members[targetId]
      const principal = decodeTierPrincipal(request.headers()['authorization'] ?? null)
      const correlationId = request.headers()['x-correlation-id'] ?? APPROVAL_CORRELATION_ID
      const body = request.postDataJSON() as { expectedVersion?: number; approved?: boolean } | null
      const approverIsClerkOfSameChurch =
        principal !== null &&
        (principal.sub === 'clerk-a' || principal.sub === 'admin-a') &&
        principal.churchId === target?.churchId

      if (
        !target ||
        !approverIsClerkOfSameChurch ||
        principal?.sub === targetId ||
        body?.approved !== true ||
        body?.expectedVersion !== target.version ||
        !target.baptismApproved ||
        !target.communicantEvidenceApproved ||
        target.tier !== 'STANDARD_MEMBER'
      ) {
        await fulfillDenial(route, path, state, targetId)
        return
      }
      target.tier = 'VERIFIED_COMMUNICANT'
      target.version += 1
      state.auditEvents.push({
        eventType: 'TIER_APPROVED',
        actorId: principal.sub,
        targetMemberId: targetId,
        beforeTier: 'STANDARD_MEMBER',
        afterTier: 'VERIFIED_COMMUNICANT',
        correlationId,
      })
      await fulfillTierJson(route, {
        memberId: targetId,
        churchId: target.churchId,
        beforeTier: 'STANDARD_MEMBER',
        afterTier: 'VERIFIED_COMMUNICANT',
        version: target.version,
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
