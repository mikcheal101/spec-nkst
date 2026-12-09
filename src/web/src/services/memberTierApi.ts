// Member tier API client (020-member-classification-tiers).
// Covers the tier-transitions contract: session tier read, transition
// writes with optimistic locking, and the communicant approval queue.
// Backend owns authority. This client never invents tier state.

export type MemberTier = 'GUEST' | 'STANDARD_MEMBER' | 'VERIFIED_COMMUNICANT'

export type TierTransitionOperation =
  | 'UPGRADE_TO_STANDARD'
  | 'APPROVE_TO_VERIFIED'
  | 'SUSPEND'
  | 'DOWNGRADE'
  | 'REVOKE'
  | 'REINSTATE'

export interface MyTierResponse {
  tier: MemberTier
  suspended: boolean
  revoked: boolean
  version: number
  churchId: string
  correlationId?: string
}

export interface TierTransitionRequest {
  targetMemberId: string
  churchId: string
  operation: TierTransitionOperation
  expectedVersion: number
  reason?: string
  evidence?: Record<string, unknown>
}

export interface TierTransitionResponse {
  memberId: string
  churchId: string
  beforeTier: string
  afterTier: string
  version: number
  correlationId: string
}

export interface CommunicantApprovalItem {
  memberId: string
  fullName: string
  churchId: string
  tier: MemberTier
  version: number
  baptismApproved: boolean
  communicantApproved: boolean
}

const BASE = import.meta.env.VITE_PEOPLE_API_URL
  || import.meta.env.VITE_API_BASE_URL
  || ''

export class TierVersionConflict extends Error {
  correlationId?: string
  constructor(message = 'Tier version conflict', correlationId?: string) {
    super(message)
    this.name = 'TierVersionConflict'
    this.correlationId = correlationId
  }
}

export class TierDenied extends Error {
  status: number
  correlationId?: string
  constructor(message = 'Access denied', status = 403, correlationId?: string) {
    super(message)
    this.name = 'TierDenied'
    this.status = status
    this.correlationId = correlationId
  }
}

function headers(): HeadersInit {
  const token = localStorage.getItem('accessToken') || ''
  const out: Record<string, string> = { 'Content-Type': 'application/json' }
  if (token) out.Authorization = `Bearer ${token}`
  return out
}

async function parse<T>(res: Response): Promise<T> {
  const body = await res.json().catch(() => ({})) as Record<string, unknown>
  const correlationId = typeof body.correlationId === 'string'
    ? body.correlationId
    : (res.headers.get('X-Correlation-ID') ?? undefined)
  if (res.status === 409) throw new TierVersionConflict('Tier version conflict', correlationId)
  if (res.status === 401 || res.status === 403) {
    throw new TierDenied('Access denied', res.status, correlationId)
  }
  if (!res.ok) throw new Error(typeof body.message === 'string' ? body.message : 'Tier request failed')
  return ((body as Record<string, unknown>).data ?? body) as T
}

export const memberTierApi = {
  getMyTier(): Promise<MyTierResponse> {
    return fetch(`${BASE}/api/v1/members/me/tier`, { headers: headers() }).then(parse<MyTierResponse>)
  },
  transition(req: TierTransitionRequest): Promise<TierTransitionResponse> {
    return fetch(`${BASE}/api/v1/members/tier-transitions`, {
      method: 'POST',
      headers: headers(),
      body: JSON.stringify(req),
    }).then(parse<TierTransitionResponse>)
  },
  listCommunicantApprovals(churchId: string): Promise<CommunicantApprovalItem[]> {
    const qs = new URLSearchParams({ churchId }).toString()
    return fetch(`${BASE}/api/v1/members/communicant-approvals?${qs}`, {
      headers: headers(),
    }).then(parse<CommunicantApprovalItem[]>)
  },
  approveCommunicant(memberId: string, expectedVersion: number): Promise<TierTransitionResponse> {
    return fetch(`${BASE}/api/v1/members/${encodeURIComponent(memberId)}/communicant-approval`, {
      method: 'POST',
      headers: headers(),
      body: JSON.stringify({ expectedVersion }),
    }).then(parse<TierTransitionResponse>)
  },
}
