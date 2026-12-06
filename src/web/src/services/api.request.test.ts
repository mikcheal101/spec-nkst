import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const toastError = vi.fn()
vi.mock('react-hot-toast', () => ({ default: { error: (...args: any[]) => toastError(...args), success: vi.fn() } }))

function jsonResponse(body: unknown, status = 200, headers: Record<string, string> = {}) {
  return {
    ok: status >= 200 && status < 300,
    status,
    statusText: status === 200 ? 'OK' : 'ERR',
    headers: new Headers(headers),
    text: async () => (typeof body === 'string' ? body : JSON.stringify(body)),
    json: async () => body,
  } as any
}

describe('services/api request + wrappers', () => {
  beforeEach(() => {
    vi.resetModules()
    vi.clearAllMocks()
    localStorage.clear()
    ;(globalThis as any).fetch = vi.fn()
    delete (window as any).location
    ;(window as any).location = { href: '', reload: vi.fn() }
  })
  afterEach(() => {
    vi.useRealTimers()
  })

  it('handles 204 responses', async () => {
    ;(globalThis.fetch as any).mockResolvedValueOnce({ ok: true, status: 204, text: async () => '' })
    const { authApi } = await import('./api')
    const res = await authApi.logout({ accessToken: 'a', refreshToken: 'r' })
    expect(res).toEqual({})
  })

  it('omits the stale access token on the refresh call so rotation cannot 401 itself', async () => {
    localStorage.setItem('accessToken', 'expired-access-token')
    localStorage.setItem('refreshToken', 'rt')
    ;(globalThis.fetch as any).mockResolvedValueOnce(
      jsonResponse({ data: { accessToken: 'new', refreshToken: 'rt2' } }, 200),
    )
    const { authApi } = await import('./api')
    const res = await authApi.refreshToken({ refreshToken: 'rt' })
    expect(res.error).toBeUndefined()
    const [, options] = (globalThis.fetch as any).mock.calls[0]
    expect(options.headers['Authorization']).toBeUndefined()
    expect(options.headers['Content-Type']).toBe('application/json')
  })

  it('still attaches the access token on non-refresh calls', async () => {
    localStorage.setItem('accessToken', 'valid-access-token')
    ;(globalThis.fetch as any).mockResolvedValueOnce(jsonResponse({ data: { id: 1 } }, 200))
    const { authApi } = await import('./api')
    await authApi.listUsers()
    const [, options] = (globalThis.fetch as any).mock.calls[0]
    expect(options.headers['Authorization']).toBe('Bearer valid-access-token')
  })

  it('returns network error on fetch throw', async () => {
    ;(globalThis.fetch as any).mockRejectedValueOnce(new Error('boom'))
    const { authApi } = await import('./api')
    const res = await authApi.listUsers()
    expect(res.error).toBe('Network error. Please check your connection.')
  })

  it('maps status messages and falls back to status code', async () => {
    ;(globalThis.fetch as any).mockResolvedValueOnce(jsonResponse({}, 404))
    const { authApi } = await import('./api')
    expect((await authApi.listUsers()).error).toBe('Service not available.')
    ;(globalThis.fetch as any).mockResolvedValueOnce(jsonResponse({}, 418))
    expect((await authApi.listUsers()).error).toBe('Request failed (418)')
  })

  it('extracts data envelope and raw body', async () => {
    ;(globalThis.fetch as any).mockResolvedValueOnce(jsonResponse({ data: { id: 1 } }, 200))
    const { rolesApi } = await import('./api')
    expect((await rolesApi.list()).data).toEqual({ id: 1 })
    ;(globalThis.fetch as any).mockResolvedValueOnce(jsonResponse([{ id: 2 }], 200))
    expect((await rolesApi.list()).data).toEqual([{ id: 2 }])
  })

  it('flattens Spring Data VIA_DTO page envelopes for the UI', async () => {
    ;(globalThis.fetch as any).mockResolvedValueOnce(jsonResponse({
      content: [{ id: 1, name: 'Grace Church' }],
      page: { size: 200, number: 0, totalElements: 201, totalPages: 2 },
    }))
    const { churchApi } = await import('./api')
    const res = await churchApi.list(0, 200)

    expect(res.data).toMatchObject({
      content: [{ id: 1, name: 'Grace Church' }],
      number: 0,
      size: 200,
      totalElements: 201,
      totalPages: 2,
      first: true,
      last: false,
      empty: false,
    })
  })

  it('forwards typed church search params from the object form', async () => {
    ;(globalThis.fetch as any).mockResolvedValueOnce(jsonResponse({ content: [] }))
    const { churchApi } = await import('./api')

    await churchApi.list({ page: 2, size: 20, search: 'grace', sort: 'name,asc' })

    const url = String((globalThis.fetch as any).mock.calls[0][0])
    expect(url).toContain('page=2')
    expect(url).toContain('size=20')
    expect(url).toContain('search=grace')
    expect(url).toContain('sort=name%2Casc')
  })

  it('keeps flat page payloads and non-page payloads unchanged', async () => {
    const flat = { content: [], totalPages: 1, totalElements: 0, number: 0, size: 10, last: true, first: true, empty: true }
    ;(globalThis.fetch as any).mockResolvedValueOnce(jsonResponse(flat))
    ;(globalThis.fetch as any).mockResolvedValueOnce(jsonResponse({ content: [], page: { size: 10, number: 0, totalElements: 0 } }))
    ;(globalThis.fetch as any).mockResolvedValueOnce(jsonResponse({ content: 'not-a-page', page: { size: 10, number: 0, totalElements: 0, totalPages: 1 } }))
    ;(globalThis.fetch as any).mockResolvedValueOnce(jsonResponse({ items: [] }))
    const { churchApi } = await import('./api')

    expect((await churchApi.list()).data).toEqual(flat)
    expect((await churchApi.list()).data).toEqual({ content: [], page: { size: 10, number: 0, totalElements: 0 } })
    expect((await churchApi.list()).data).toEqual({ content: 'not-a-page', page: { size: 10, number: 0, totalElements: 0, totalPages: 1 } })
    expect((await churchApi.list()).data).toEqual({ items: [] })
  })

  it('ignores malformed page metadata instead of inventing pagination', async () => {
    const variants = [
      { content: [], page: 'not-an-object' },
      { content: [], page: { size: 10 } },
      { content: [], page: { size: 10, number: 0 } },
      { content: [], page: { size: 10, number: 0, totalElements: 0 } },
      { content: [], page: { size: 10, number: 0, totalElements: 0, totalPages: '1' } },
    ]
    const fetchMock = globalThis.fetch as any
    for (const variant of variants) fetchMock.mockResolvedValueOnce(jsonResponse(variant))
    const { churchApi } = await import('./api')

    for (const variant of variants) {
      expect((await churchApi.list()).data).toEqual(variant)
    }
    ;(fetchMock as any).mockResolvedValueOnce(jsonResponse(null))
    expect((await churchApi.list()).data).toBeNull()
    fetchMock.mockResolvedValueOnce(jsonResponse('plain-text'))
    expect((await churchApi.list()).data).toBe('plain-text')
  })

  it('refreshes token on 401 and retries successfully', async () => {
    localStorage.setItem('accessToken', 'old')
    localStorage.setItem('refreshToken', 'rt')
    ;(globalThis.fetch as any)
      .mockResolvedValueOnce(jsonResponse({ message: 'expired' }, 401))
      .mockResolvedValueOnce(jsonResponse({ data: { accessToken: 'new', refreshToken: 'rt2' } }, 200))
      .mockResolvedValueOnce(jsonResponse({ data: [{ id: 'u1' }] }, 200))
    const { authApi } = await import('./api')
    const res = await authApi.listUsers()
    expect(res.data).toEqual([{ id: 'u1' }])
    expect(localStorage.getItem('accessToken')).toBe('new')
  })

  it('handles 401 refresh failure with hadToken redirect to login', async () => {
    vi.useFakeTimers()
    localStorage.setItem('accessToken', 'old')
    localStorage.setItem('refreshToken', 'rt')
    ;(globalThis.fetch as any)
      .mockResolvedValueOnce(jsonResponse({}, 401))
      .mockResolvedValueOnce(jsonResponse({}, 401))
    const { authApi } = await import('./api')
    const res = await authApi.listUsers()
    expect(res.error).toBe('Session expired. Please login again.')
    expect(toastError).toHaveBeenCalled()
    vi.runAllTimers()
    expect(window.location.href).toBe('/login')
  })

  it('handles 401 refresh failure without token redirects to login', async () => {
    localStorage.setItem('refreshToken', 'rt')
    ;(globalThis.fetch as any)
      .mockResolvedValueOnce(jsonResponse({}, 401))
      .mockResolvedValueOnce(jsonResponse({}, 401))
    const { rolesApi } = await import('./api')
    const res = await rolesApi.list()
    expect(res.error).toBe('Session expired. Please login again.')
  })

  it('queues concurrent 401 refresh callers', async () => {
    localStorage.setItem('accessToken', 'old')
    localStorage.setItem('refreshToken', 'rt')
    let resolveRefresh: any
    const refreshPromise = new Promise((r) => { resolveRefresh = r })
    ;(globalThis.fetch as any)
      .mockResolvedValueOnce(jsonResponse({}, 401)) // req1
      .mockResolvedValueOnce(jsonResponse({}, 401)) // req2
      .mockImplementationOnce(() => refreshPromise) // refresh
      .mockResolvedValueOnce(jsonResponse({ data: 'a' }, 200)) // retry1
      .mockResolvedValueOnce(jsonResponse({ data: 'b' }, 200)) // retry2
    const { authApi } = await import('./api')
    const p1 = authApi.listUsers()
    const p2 = authApi.getMyPermissions()
    resolveRefresh(jsonResponse({ data: { accessToken: 'new', refreshToken: 'rt2' } }, 200))
    const [r1, r2] = await Promise.all([p1, p2])
    expect(r1.data).toEqual('a')
    expect(r2.data).toEqual('b')
  })

  it('returns permission error when retry after refresh gets 401', async () => {
    localStorage.setItem('accessToken', 'old')
    localStorage.setItem('refreshToken', 'rt')
    ;(globalThis.fetch as any)
      .mockResolvedValueOnce(jsonResponse({}, 401))
      .mockResolvedValueOnce(jsonResponse({ data: { accessToken: 'new', refreshToken: 'rt2' } }, 200))
      .mockResolvedValueOnce(jsonResponse({}, 401))
    const { authApi } = await import('./api')
    const res = await authApi.listUsers()
    expect(res.error).toBe("You don't have permission to perform this action.")
  })

  it('returns retry failure when retry after refresh is non-ok non-401', async () => {
    localStorage.setItem('accessToken', 'old')
    localStorage.setItem('refreshToken', 'rt')
    ;(globalThis.fetch as any)
      .mockResolvedValueOnce(jsonResponse({}, 401))
      .mockResolvedValueOnce(jsonResponse({ data: { accessToken: 'new', refreshToken: 'rt2' } }, 200))
      .mockResolvedValueOnce(jsonResponse({}, 500))
    const { authApi } = await import('./api')
    const res = await authApi.listUsers()
    expect(res.error).toBe('Request failed after token refresh')
  })

  it('preserves structured error metadata from a failed retry after token refresh', async () => {
    localStorage.setItem('accessToken', 'old')
    localStorage.setItem('refreshToken', 'rt')
    ;(globalThis.fetch as any)
      .mockResolvedValueOnce(jsonResponse({ code: 'TOKEN_EXPIRED' }, 401, { 'X-Correlation-ID': 'initial-corr' }))
      .mockResolvedValueOnce(jsonResponse({ data: { accessToken: 'new', refreshToken: 'rt2' } }, 200))
      .mockResolvedValueOnce(jsonResponse({
        code: 'RATE_LIMITED',
        message: 'slow down',
        correlationId: 'retry-corr',
        details: { limit: 5 },
      }, 429, { 'Retry-After': '30' }))
    const { authApi } = await import('./api')
    const res = await authApi.listUsers()
    expect(res.error).toBe('Request failed after token refresh')
    expect(res.errorMeta).toEqual({
      status: 429,
      code: 'RATE_LIMITED',
      correlationId: 'retry-corr',
      retryAfter: '30',
      details: { limit: 5 },
    })
  })

  it('retains initial 401 metadata when token refresh fails', async () => {
    localStorage.setItem('accessToken', 'old')
    localStorage.setItem('refreshToken', 'rt')
    ;(globalThis.fetch as any)
      .mockResolvedValueOnce(jsonResponse({ code: 'TOKEN_EXPIRED' }, 401, { 'X-Correlation-ID': 'initial-corr' }))
      .mockResolvedValueOnce(jsonResponse({}, 401))
    const { authApi } = await import('./api')
    const res = await authApi.listUsers()
    expect(res.error).toBe('Session expired. Please login again.')
    expect(res.errorMeta).toMatchObject({
      status: 401,
      code: 'TOKEN_EXPIRED',
      correlationId: 'initial-corr',
    })
  })

  it('preserves retry metadata for queued refresh callers', async () => {
    localStorage.setItem('accessToken', 'old')
    localStorage.setItem('refreshToken', 'rt')
    let resolveRefresh: any
    const refreshPromise = new Promise((r) => { resolveRefresh = r })
    ;(globalThis.fetch as any)
      .mockResolvedValueOnce(jsonResponse({}, 401))
      .mockResolvedValueOnce(jsonResponse({}, 401))
      .mockImplementationOnce(() => refreshPromise)
      .mockResolvedValueOnce(jsonResponse({ data: 'a' }, 200))
      .mockResolvedValueOnce(jsonResponse({ code: 'DOWNSTREAM' }, 500, {
        'X-Correlation-ID': 'queued-corr',
        'Retry-After': '5',
      }))
    const { authApi } = await import('./api')
    const p1 = authApi.listUsers()
    const p2 = authApi.getMyPermissions()
    resolveRefresh(jsonResponse({ data: { accessToken: 'new', refreshToken: 'rt2' } }, 200))
    const [r1, r2] = await Promise.all([p1, p2])
    expect(r1.data).toEqual('a')
    expect(r2.error).toBe('Request failed after token refresh')
    expect(r2.errorMeta).toMatchObject({
      status: 500,
      code: 'DOWNSTREAM',
      correlationId: 'queued-corr',
      retryAfter: '5',
    })
  })
})
