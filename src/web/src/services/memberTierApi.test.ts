// Member tier API client test.
// Proves endpoint URLs, optimistic-locking payloads, the Authorization
// header contract, correlation-ID propagation, and every error mapping:
// version conflicts, 401/403 denials, server messages, and malformed bodies.

import { memberTierApi, TierDenied, TierVersionConflict } from './memberTierApi'

const fetchMock = vi.fn()

function jsonResponse(body: unknown, init?: { status?: number; correlationId?: string }) {
  const headers = new Headers({ 'Content-Type': 'application/json' })
  if (init?.correlationId) headers.set('X-Correlation-ID', init.correlationId)
  return new Response(JSON.stringify(body), { status: init?.status ?? 200, headers })
}

beforeEach(() => {
  fetchMock.mockReset()
  vi.stubGlobal('fetch', fetchMock)
  localStorage.clear()
})

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('memberTierApi', () => {
  it('reads the session tier with the bearer token', async () => {
    localStorage.setItem('accessToken', 'tok-123')
    fetchMock.mockResolvedValue(jsonResponse({ data: { tier: 'GUEST', version: 1, churchId: 'c-1' } }))
    const tier = await memberTierApi.getMyTier()
    expect(fetchMock).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/members/me/tier'),
      expect.objectContaining({ headers: expect.objectContaining({ Authorization: 'Bearer tok-123' }) }),
    )
    expect(tier).toEqual({ tier: 'GUEST', version: 1, churchId: 'c-1' })
  })

  it('omits the Authorization header when no token is stored', async () => {
    fetchMock.mockResolvedValue(jsonResponse({ tier: 'GUEST', version: 0, churchId: 'c-1' }))
    await memberTierApi.getMyTier()
    const headers = fetchMock.mock.calls[0][1].headers as Record<string, string>
    expect(headers.Authorization).toBeUndefined()
    expect(headers['Content-Type']).toBe('application/json')
  })

  it('returns the body directly when no data envelope is present', async () => {
    fetchMock.mockResolvedValue(jsonResponse({ tier: 'STANDARD_MEMBER', version: 2, churchId: 'c-2' }))
    const tier = await memberTierApi.getMyTier()
    expect(tier).toEqual({ tier: 'STANDARD_MEMBER', version: 2, churchId: 'c-2' })
  })

  it('posts tier transitions with the optimistic-locking payload', async () => {
    fetchMock.mockResolvedValue(jsonResponse({ data: { memberId: 'm-1', version: 3, correlationId: 'corr-1' } }))
    const res = await memberTierApi.transition({
      targetMemberId: 'm-1', churchId: 'c-1', operation: 'SUSPEND', expectedVersion: 2, reason: 'Policy breach',
    })
    const [url, init] = fetchMock.mock.calls[0]
    expect(url).toContain('/api/v1/members/tier-transitions')
    expect(init.method).toBe('POST')
    expect(JSON.parse(init.body)).toEqual({
      targetMemberId: 'm-1', churchId: 'c-1', operation: 'SUSPEND', expectedVersion: 2, reason: 'Policy breach',
    })
    expect(res.correlationId).toBe('corr-1')
  })

  it('lists communicant approvals scoped to the clerk church', async () => {
    fetchMock.mockResolvedValue(jsonResponse({ data: [] }))
    await memberTierApi.listCommunicantApprovals('c-7')
    expect(fetchMock).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/members/communicant-approvals?churchId=c-7'),
      expect.anything(),
    )
  })

  it('approves a communicant with a URL-encoded id and the stored version', async () => {
    fetchMock.mockResolvedValue(jsonResponse({ data: { memberId: 'm/1', version: 4 } }))
    await memberTierApi.approveCommunicant('m/1', 3)
    const [url, init] = fetchMock.mock.calls[0]
    expect(url).toContain('/api/v1/members/m%2F1/communicant-approval')
    expect(init.method).toBe('POST')
    expect(JSON.parse(init.body)).toEqual({ expectedVersion: 3 })
  })

  it('maps 409 to a version conflict carrying the body correlation id', async () => {
    fetchMock.mockResolvedValue(jsonResponse({ message: 'stale', correlationId: 'corr-409' }, { status: 409 }))
    const err = await memberTierApi.getMyTier().catch((e) => e)
    expect(err).toBeInstanceOf(TierVersionConflict)
    expect(err.name).toBe('TierVersionConflict')
    expect(err.message).toMatch(/version conflict/i)
    expect(err.correlationId).toBe('corr-409')
  })

  it('falls back to the response header for the conflict correlation id', async () => {
    fetchMock.mockResolvedValue(jsonResponse({ message: 'stale' }, { status: 409, correlationId: 'hdr-1' }))
    const err = await memberTierApi.getMyTier().catch((e) => e)
    expect(err).toBeInstanceOf(TierVersionConflict)
    expect(err.correlationId).toBe('hdr-1')
  })

  it('maps 401 and 403 to denials carrying the status', async () => {
    fetchMock.mockResolvedValue(jsonResponse({ message: 'nope' }, { status: 401 }))
    const denied401 = await memberTierApi.getMyTier().catch((e) => e)
    expect(denied401).toBeInstanceOf(TierDenied)
    expect(denied401.name).toBe('TierDenied')
    expect(denied401.status).toBe(401)

    fetchMock.mockResolvedValue(jsonResponse({}, { status: 403 }))
    const denied403 = await memberTierApi.getMyTier().catch((e) => e)
    expect(denied403).toBeInstanceOf(TierDenied)
    expect(denied403.status).toBe(403)
  })

  it('surfaces the server message for other failures', async () => {
    fetchMock.mockResolvedValue(jsonResponse({ message: 'church locked' }, { status: 500 }))
    await expect(memberTierApi.getMyTier()).rejects.toThrow('church locked')
  })

  it('falls back to a generic message when the failure body has none', async () => {
    fetchMock.mockResolvedValue(jsonResponse({}, { status: 500 }))
    await expect(memberTierApi.getMyTier()).rejects.toThrow('Tier request failed')

    fetchMock.mockResolvedValue(jsonResponse({ message: 42 }, { status: 500 }))
    await expect(memberTierApi.getMyTier()).rejects.toThrow('Tier request failed')
  })

  it('tolerates a malformed JSON body as an empty payload', async () => {
    fetchMock.mockResolvedValue(new Response('not-json{{{', { status: 200 }))
    await expect(memberTierApi.getMyTier()).resolves.toEqual({})
  })

  it('falls back to a relative base when no base URL is configured', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_PEOPLE_API_URL', '')
    vi.stubEnv('VITE_API_BASE_URL', '')
    try {
      const fresh = await import('./memberTierApi')
      fetchMock.mockResolvedValue(jsonResponse({ data: { tier: 'GUEST' } }))
      await fresh.memberTierApi.getMyTier()
      expect(fetchMock).toHaveBeenCalledWith('/api/v1/members/me/tier', expect.anything())
    } finally {
      vi.unstubAllEnvs()
    }
  })
})
