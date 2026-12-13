import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const toastError = vi.fn()
vi.mock('react-hot-toast', () => ({
  default: { error: (...args: unknown[]) => toastError(...(args as [string])), success: vi.fn() },
}))

function jsonResponse(body: unknown, status = 200, headers: Record<string, string> = {}) {
  return {
    ok: status >= 200 && status < 300,
    status,
    headers: new Headers(headers),
    text: async () => (typeof body === 'string' ? body : JSON.stringify(body)),
    json: async () => body,
  } as unknown as Response
}

/** A Response-like object without `text()` so `readBody` takes the JSON branch. */
function noTextResponse(body: unknown, status = 200) {
  return {
    ok: status >= 200 && status < 300,
    status,
    headers: new Headers(),
    json: async () => body,
  } as unknown as Response
}

/** A Response-like object with neither `text()` nor `json()`. */
function bareResponse(status = 200) {
  return {
    ok: status >= 200 && status < 300,
    status,
    headers: new Headers(),
  } as unknown as Response
}

describe('services/api additional branch coverage', () => {
  beforeEach(() => {
    vi.resetModules()
    vi.clearAllMocks()
    localStorage.clear()
    ;(globalThis as Record<string, unknown>).fetch = vi.fn()
    delete (window as unknown as Record<string, unknown>).location
    ;(window as unknown as Record<string, unknown>).location = { href: '' }
  })

  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
  })

  it('falls back to a web correlation id when crypto has no randomUUID', async () => {
    vi.stubGlobal('crypto', { getRandomValues: () => undefined })
    const fetchMock = (globalThis.fetch as ReturnType<typeof vi.fn>).mockResolvedValue(
      jsonResponse({ data: [] }),
    )

    const { dashboardApi } = await import('./api')
    await dashboardApi.getCounters()

    const headers = fetchMock.mock.calls[0][1].headers as Record<string, string>
    expect(headers['X-Correlation-ID']).toMatch(/^web-/)
  })

  it('reads a JSON body when text() is unavailable and yields {} when neither helper exists', async () => {
    const fetchMock = globalThis.fetch as ReturnType<typeof vi.fn>
    fetchMock
      .mockResolvedValueOnce(noTextResponse({ data: { ok: true } }))
      .mockResolvedValueOnce(bareResponse())

    const { authApi } = await import('./api')

    expect((await authApi.listUsers()).data).toEqual({ ok: true })
    expect((await authApi.getMyPermissions()).data).toEqual({})
  })

  it('returns the raw retried body when it has no data envelope', async () => {
    localStorage.setItem('accessToken', 'old')
    localStorage.setItem('refreshToken', 'rt')
    const fetchMock = globalThis.fetch as ReturnType<typeof vi.fn>
    fetchMock
      .mockResolvedValueOnce(jsonResponse({}, 401))
      .mockResolvedValueOnce(jsonResponse({ data: { accessToken: 'new', refreshToken: 'rt2' } }, 200))
      .mockResolvedValueOnce(jsonResponse([{ id: 'u1' }], 200))

    const { authApi } = await import('./api')
    const res = await authApi.listUsers()

    expect(res.data).toEqual([{ id: 'u1' }])
  })

  it('expires the session when a 401 has an access token but no refresh token', async () => {
    vi.useFakeTimers()
    localStorage.setItem('accessToken', 'old')
    const fetchMock = globalThis.fetch as ReturnType<typeof vi.fn>
    fetchMock.mockResolvedValueOnce(jsonResponse({ code: 'TOKEN_EXPIRED' }, 401))

    const { authApi } = await import('./api')
    const res = await authApi.listUsers()

    expect(res.error).toBe('Session expired. Please login again.')
    expect(toastError).toHaveBeenCalled()

    // The deferred redirect guard must tolerate an unavailable window.
    vi.stubGlobal('window', undefined)
    expect(() => vi.runAllTimers()).not.toThrow()
  })

  it('redirects to login when a 401 occurs without an access token', async () => {
    localStorage.setItem('refreshToken', 'rt')
    const fetchMock = globalThis.fetch as ReturnType<typeof vi.fn>
    fetchMock
      .mockResolvedValueOnce(jsonResponse({}, 401))
      .mockResolvedValueOnce(jsonResponse({}, 401))

    const { authApi } = await import('./api')
    const res = await authApi.listUsers()

    expect(res.error).toBe('Session expired. Please login again.')
    expect(window.location.href).toBe('/login')
  })

  it('treats a refresh response without an access token as a failure', async () => {
    localStorage.setItem('accessToken', 'old')
    localStorage.setItem('refreshToken', 'rt')
    const fetchMock = globalThis.fetch as ReturnType<typeof vi.fn>
    fetchMock
      .mockResolvedValueOnce(jsonResponse({}, 401))
      .mockResolvedValueOnce(jsonResponse({ data: { refreshToken: 'rt2' } }, 200))

    const { authApi } = await import('./api')
    const res = await authApi.listUsers()

    expect(res.error).toBe('Session expired. Please login again.')
  })

  it('clears tokens and routes to login when refresh fails for queued callers', async () => {
    vi.useFakeTimers()
    localStorage.setItem('accessToken', 'old')
    localStorage.setItem('refreshToken', 'rt-old')
    const fetchMock = globalThis.fetch as ReturnType<typeof vi.fn>
    fetchMock
      .mockResolvedValueOnce(jsonResponse({}, 401))
      .mockResolvedValueOnce(jsonResponse({}, 401))

    const { authApi } = await import('./api')
    const [first, second] = await Promise.all([authApi.listUsers(), authApi.getMyPermissions()])

    expect(fetchMock).toHaveBeenCalledTimes(3)
    const authHeaders = fetchMock.mock.calls.map((c) => (c[1].headers as Record<string, string>).Authorization)
    expect(authHeaders).not.toContain('Bearer ')
    expect(localStorage.getItem('accessToken')).toBeNull()
    expect(localStorage.getItem('refreshToken')).toBeNull()
    expect([first, second].every((r) => r.error === 'Session expired. Please login again.')).toBe(true)
    vi.useRealTimers()
  })

  it('covers role step-up variants and user management wrappers', async () => {
    const fetchMock = (globalThis.fetch as ReturnType<typeof vi.fn>).mockResolvedValue(
      jsonResponse({ data: {} }),
    )

    const { authApi } = await import('./api')
    await authApi.assignRole('1', 'ADMIN')
    await authApi.revokeRole('1', 'ADMIN', 'step-up-token')
    await authApi.setUserStatus('1', 'ACTIVE', 'step-up-token')
    await authApi.setDirectPermissions('1', ['A:B'], false, 'step-up-token')
    await authApi.getUser('1')
    await authApi.provisionUser({ username: 'u', password: 'p' })

    const bodies = fetchMock.mock.calls.map((call) => String(call[1]?.body))
    expect(bodies[0]).toBe('{}')
    expect(bodies[1]).toBe(JSON.stringify({ stepUpToken: 'step-up-token' }))
    expect(bodies[2]).toBe(JSON.stringify({ status: 'ACTIVE', stepUpToken: 'step-up-token' }))
    expect(bodies[3]).toBe(JSON.stringify({
      permissions: ['A:B'],
      policyEnabled: false,
      stepUpToken: 'step-up-token',
    }))
    expect(String(fetchMock.mock.calls[4][0])).toContain('/api/v1/users/1')
    expect(String(fetchMock.mock.calls[5][0])).toContain('/api/v1/users')
  })

  it('covers church search/sort, admin assignments, and member fallback filters', async () => {
    const fetchMock = (globalThis.fetch as ReturnType<typeof vi.fn>).mockResolvedValue(
      jsonResponse({ data: { content: [], totalElements: 0, totalPages: 0, size: 10, number: 0 } }),
    )

    const { churchApi, peopleApi } = await import('./api')
    await churchApi.list(0, 10, 'grace', 'name,asc')
    await churchApi.listAdminAssignments(1)
    await churchApi.assignAdmin(1, { assigneeUserId: 2 })
    await churchApi.changeAdminAssignment(1, 2, { assigneeUserId: 3 })
    await churchApi.removeAdminAssignment(1, 2)
    await peopleApi.list({
      page: 1,
      size: 2,
      position: 'PASTOR',
      sort: 'name,asc',
      baptised: 'true',
    })

    const urls = fetchMock.mock.calls.map((call) => String(call[0]))
    expect(urls[0]).toContain('search=grace')
    expect(urls[0]).toContain('sort=name')
    expect(urls[1]).toContain('/api/v1/churches/1/admin-assignments')
    expect(urls[2]).toContain('/api/v1/churches/1/admin-assignments')
    expect(urls[3]).toContain('/api/v1/churches/1/admin-assignments/2')
    expect(urls[4]).toContain('/api/v1/churches/1/admin-assignments/2')
    expect(urls[5]).toContain('position=PASTOR')
    expect(urls[5]).toContain('sort=name')
    expect(urls[5]).toContain('baptised=true')
    expect(urls[5]).toContain('page=1')
    expect(urls[5]).toContain('size=2')
  })

  it('maps elder and deacon gender and church variants', async () => {
    const base = { id: 1, firstName: 'A', lastName: 'B', tel: '1', emailAddress: 'e@example.com' }
    const fetchMock = globalThis.fetch as ReturnType<typeof vi.fn>
    fetchMock
      .mockResolvedValueOnce(jsonResponse({
        data: { ...base, gender: 'M', church: { id: 7, name: 'Grace' } },
      }))
      .mockResolvedValueOnce(jsonResponse({
        data: { ...base, gender: 'F', church: { id: 8, name: 'Hope' } },
      }))

    const { eldersApi, deaconsApi } = await import('./api')
    const elder = await eldersApi.get('1')
    const deacon = await deaconsApi.get('1')

    expect(elder.data?.gender).toBe('Male')
    expect(elder.data?.church).toEqual({ id: 7, name: 'Grace', address: '' })
    expect(deacon.data?.gender).toBe('Female')
    expect(deacon.data?.church).toEqual({ id: 8, name: 'Hope', address: '' })
  })

  it('handles missing list content and missing get data across role endpoints', async () => {
    const fetchMock = globalThis.fetch as ReturnType<typeof vi.fn>
    fetchMock
      .mockResolvedValueOnce(jsonResponse({ data: {} })) // pastors list -> no content
      .mockResolvedValueOnce(jsonResponse(null)) // pastors get -> null data
      .mockResolvedValueOnce(jsonResponse(null)) // pastors create -> null data
      .mockResolvedValueOnce(jsonResponse(null)) // pastors update -> null data
      .mockResolvedValueOnce(jsonResponse({ data: {} })) // elders list
      .mockResolvedValueOnce(jsonResponse(null)) // elders get
      .mockResolvedValueOnce(jsonResponse(null)) // elders create
      .mockResolvedValueOnce(jsonResponse(null)) // elders update
      .mockResolvedValueOnce(jsonResponse({ data: {} })) // deacons list
      .mockResolvedValueOnce(jsonResponse(null)) // deacons get
      .mockResolvedValueOnce(jsonResponse(null)) // deacons create
      .mockResolvedValueOnce(jsonResponse(null)) // deacons update
      .mockResolvedValueOnce(jsonResponse({ data: {} })) // pastor roles list

    const api = await import('./api')
    expect((await api.pastorsApi.list()).data).toEqual([])
    expect((await api.pastorsApi.get('1')).data).toBeUndefined()
    expect((await api.pastorsApi.create({ memberId: 1, pastorRoleId: 2, churchId: 3 })).data).toBeUndefined()
    expect((await api.pastorsApi.update('1', { memberId: 1, pastorRoleId: 2, churchId: 3 })).data).toBeUndefined()
    expect((await api.eldersApi.list()).data).toEqual([])
    expect((await api.eldersApi.get('1')).data).toBeUndefined()
    expect((await api.eldersApi.create({ memberId: 1 })).data).toBeUndefined()
    expect((await api.eldersApi.update('1', { firstName: 'E' })).data).toBeUndefined()
    expect((await api.deaconsApi.list()).data).toEqual([])
    expect((await api.deaconsApi.get('1')).data).toBeUndefined()
    expect((await api.deaconsApi.create({ memberId: 1 })).data).toBeUndefined()
    expect((await api.deaconsApi.update('1', { firstName: 'D' })).data).toBeUndefined()
    expect((await api.pastorRolesApi.list()).data).toEqual([])
  })

  it('propagates service errors from pastor/elder/deacon/role/announcement wrappers', async () => {
    ;(globalThis.fetch as ReturnType<typeof vi.fn>).mockResolvedValue(jsonResponse({}, 500))

    const api = await import('./api')
    expect((await api.pastorsApi.list()).error).toBeTruthy()
    expect((await api.pastorsApi.get('1')).error).toBeTruthy()
    expect((await api.pastorsApi.create({ memberId: 1, pastorRoleId: 2, churchId: 3 })).error).toBeTruthy()
    expect((await api.pastorsApi.update('1', { memberId: 1, pastorRoleId: 2, churchId: 3 })).error).toBeTruthy()
    expect((await api.eldersApi.list()).error).toBeTruthy()
    expect((await api.eldersApi.get('1')).error).toBeTruthy()
    expect((await api.eldersApi.create({ memberId: 1 })).error).toBeTruthy()
    expect((await api.eldersApi.update('1', { firstName: 'E' })).error).toBeTruthy()
    expect((await api.deaconsApi.list()).error).toBeTruthy()
    expect((await api.deaconsApi.get('1')).error).toBeTruthy()
    expect((await api.deaconsApi.create({ memberId: 1 })).error).toBeTruthy()
    expect((await api.deaconsApi.update('1', { firstName: 'D' })).error).toBeTruthy()
    expect((await api.pastorRolesApi.list()).error).toBeTruthy()
    expect((await api.announcementApi.list()).error).toBeTruthy()
  })

  it('serializes audit log filters and omits empty ones', async () => {
    const fetchMock = (globalThis.fetch as ReturnType<typeof vi.fn>).mockResolvedValue(
      jsonResponse({ data: { content: [] } }),
    )

    const { auditApi } = await import('./api')
    await auditApi.list()
    await auditApi.list({ actor: 'alice', correlationId: 'corr-1' })

    const urls = fetchMock.mock.calls.map((call) => String(call[0]))
    expect(urls[0]).not.toContain('?')
    expect(urls[1]).toContain('actor=alice')
    expect(urls[1]).toContain('correlationId=corr-1')
  })
})
