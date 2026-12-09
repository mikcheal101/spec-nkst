import type { Page, Route } from '@playwright/test'
import {
  authenticateTier,
  decodeTierPrincipal,
  encodeTierToken,
  fulfillContractDenial,
  fulfillEmptyRoles,
  fulfillTierJson,
  fulfillTierLedger,
  fulfillTierPermissions,
  springPage,
} from './member-tier'

/** Loopback mock backing the 020 guest-journey suite (tasks.md T026). */

export const CHURCH_A = 'c-a'
export const CHURCH_B = 'c-b'
export const GUEST_CORRELATION_ID = '9f3a2c1e-0000-4000-8000-000000000001'

export interface AnnouncementRow {
  id: string
  churchId: string
  audience: 'ALL' | 'TARGETED' | 'COMMUNICANT_ONLY'
  title: string
  content: string
  priority: string
  expiresAt: string
  rolesAllowed: string[]
}

export const GENERAL_ONE: AnnouncementRow = {
  id: 'a-all-1',
  churchId: CHURCH_A,
  audience: 'ALL',
  title: 'General Notice One',
  content: 'Visible to every tier in church A.',
  priority: 'LOW',
  expiresAt: '2026-12-31T00:00:00Z',
  rolesAllowed: [],
}

export const GENERAL_TWO: AnnouncementRow = {
  id: 'a-all-2',
  churchId: CHURCH_A,
  audience: 'ALL',
  title: 'General Notice Two',
  content: 'Also visible to every tier in church A.',
  priority: 'MEDIUM',
  expiresAt: '2026-12-31T00:00:00Z',
  rolesAllowed: [],
}

export const TARGETED_ONE: AnnouncementRow = {
  id: 'a-targeted-1',
  churchId: CHURCH_A,
  audience: 'TARGETED',
  title: 'Targeted Standard Briefing',
  content: 'Restricted standard-member briefing content.',
  priority: 'HIGH',
  expiresAt: '2026-12-31T00:00:00Z',
  rolesAllowed: [],
}

export const COMMUNICANT_ONE: AnnouncementRow = {
  id: 'a-comm-1',
  churchId: CHURCH_A,
  audience: 'COMMUNICANT_ONLY',
  title: 'Communicant Assembly Memo',
  content: 'Restricted communicant-only assembly content.',
  priority: 'URGENT',
  expiresAt: '2026-12-31T00:00:00Z',
  rolesAllowed: [],
}

export const CHURCH_B_GENERAL: AnnouncementRow = {
  id: 'b-all-1',
  churchId: CHURCH_B,
  audience: 'ALL',
  title: 'Church B General Notice',
  content: 'Church B content that must never leak to church A.',
  priority: 'LOW',
  expiresAt: '2026-12-31T00:00:00Z',
  rolesAllowed: [],
}

export interface AuditEvent {
  eventType: string
  actorId: string
  targetMemberId: string | null
  churchId: string
  correlationId: string
}

export interface GuestBackendState {
  guests: Array<Record<string, unknown>>
  auditEvents: AuditEvent[]
}

const TOKEN_DEFAULTS: Record<string, unknown> = {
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
}

export function buildToken(overrides: Record<string, unknown> = {}): string {
  return encodeTierToken({ ...TOKEN_DEFAULTS, ...overrides })
}

export function authenticate(page: Page, overrides: Record<string, unknown> = {}): Promise<string> {
  return authenticateTier(page, buildToken(overrides))
}

export async function mockGuestBackend(page: Page, state: GuestBackendState): Promise<void> {
  await page.route('**/api/**', async (route: Route) => {
    const request = route.request()
    const url = new URL(request.url())
    const path = url.pathname
    const method = request.method()

    if (path === '/api/v1/me/permissions') {
      await fulfillTierPermissions(route, 701)
      return
    }
    if (path === '/api/v1/members/me/tier' && method === 'GET') {
      // Authoritative session tier read (memberTierApi.getMyTier). The Guest
      // principal never leaves Guest in this suite.
      await fulfillTierJson(route, {
        data: { tier: 'GUEST', suspended: false, revoked: false, version: 1, churchId: CHURCH_A },
      })
      return
    }
    if (path === '/api/v1/roles' || path === '/api/v1/audience-roles') {
      await fulfillEmptyRoles(route)
      return
    }
    if (path === '/api/v1/audit-logs') {
      await fulfillTierLedger(route, url, state.auditEvents)
      return
    }
    if (path === '/api/v1/members/guests' && method === 'POST') {
      const principal = decodeTierPrincipal(request.headers()['authorization'] ?? null)
      if (!principal) {
        await fulfillTierJson(route, {
          timestamp: new Date().toISOString(),
          status: 401,
          error: 'Unauthorized',
          code: 'AUTHN_REQUIRED',
          message: 'Authentication required',
          path,
          correlationId: request.headers()['x-correlation-id'] ?? GUEST_CORRELATION_ID,
          details: null,
        }, 401)
        return
      }
      // Only a church admin or a clerk may create a Guest; the Guest
      // principal itself is never authorized (N1 self-registration bypass).
      state.auditEvents.push({
        eventType: 'ESCALATION_BLOCKED',
        actorId: principal.sub,
        targetMemberId: null,
        churchId: CHURCH_A,
        correlationId: request.headers()['x-correlation-id'] ?? GUEST_CORRELATION_ID,
      })
      await fulfillContractDenial(route, path, GUEST_CORRELATION_ID)
      return
    }
    if (path === '/api/v1/announcements' && method === 'GET') {
      const churchId = url.searchParams.get('churchId') ?? CHURCH_A
      if (churchId !== CHURCH_A) {
        // N5: church-B scope requested by a church-A caller fails closed.
        state.auditEvents.push({
          eventType: 'ESCALATION_BLOCKED',
          actorId: decodeTierPrincipal(request.headers()['authorization'] ?? null)?.sub ?? 'unknown',
          targetMemberId: null,
          churchId,
          correlationId: request.headers()['x-correlation-id'] ?? GUEST_CORRELATION_ID,
        })
        await fulfillContractDenial(route, `${path}?churchId=${churchId}`, GUEST_CORRELATION_ID)
        return
      }
      // The server filters by audience before pagination: a Guest sees only ALL.
      await fulfillTierJson(route, springPage([GENERAL_ONE, GENERAL_TWO]))
      return
    }
    if (path.startsWith('/api/v1/announcements/') && method === 'GET') {
      const id = path.split('/').pop() ?? ''
      if (id === GENERAL_ONE.id) {
        await fulfillTierJson(route, { data: GENERAL_ONE })
        return
      }
      if (id === GENERAL_TWO.id) {
        await fulfillTierJson(route, { data: GENERAL_TWO })
        return
      }
      // Targeted, communicant-only, church-B and nonexistent ids share the
      // identical 403 shape (N2 deep-link denial, no existence disclosure).
      await fulfillContractDenial(route, path, GUEST_CORRELATION_ID)
      return
    }
    if (path.startsWith('/api/v1/sermons') || path.startsWith('/api/v1/contributions')) {
      await fulfillContractDenial(route, path, GUEST_CORRELATION_ID)
      return
    }
    if (path.endsWith('/communicant-approval') && method === 'POST') {
      state.auditEvents.push({
        eventType: 'ESCALATION_BLOCKED',
        actorId: decodeTierPrincipal(request.headers()['authorization'] ?? null)?.sub ?? 'unknown',
        targetMemberId: 'm-church-b-member',
        churchId: CHURCH_B,
        correlationId: request.headers()['x-correlation-id'] ?? GUEST_CORRELATION_ID,
      })
      await fulfillContractDenial(route, path, GUEST_CORRELATION_ID)
      return
    }
    await fulfillTierJson(route, { data: null })
  })
}
