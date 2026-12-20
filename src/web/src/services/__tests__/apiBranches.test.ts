import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const toastError = vi.fn()
vi.mock('react-hot-toast', () => ({
  default: { error: (...args: unknown[]) => toastError(...args), success: vi.fn() },
}))

function jsonResponse(body: unknown, status = 200, headers: Record<string, string> = {}) {
  return {
    ok: status >= 200 && status < 300,
    status,
    statusText: status === 200 ? 'OK' : 'ERR',
    headers: new Headers(headers),
    text: async () => JSON.stringify(body),
    json: async () => body,
  } as unknown as Response
}

const fetchMock = () => globalThis.fetch as unknown as ReturnType<typeof vi.fn>

beforeEach(() => {
  vi.resetModules()
  vi.clearAllMocks()
  localStorage.clear()
  ;(globalThis as { fetch?: unknown }).fetch = vi.fn()
  delete (window as { location?: unknown }).location
  ;(window as { location?: unknown }).location = { href: '', reload: vi.fn() }
})

afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
})

describe('services/api token refresh branches', () => {
  it('keeps the initial error metadata when the retry carries none', async () => {
    localStorage.setItem('accessToken', 'expired')
    localStorage.setItem('refreshToken', 'rt')
    fetchMock()
      .mockResolvedValueOnce(jsonResponse(
        { code: 'AUTH_EXPIRED', correlationId: 'corr-1', details: { hint: 'x' } },
        401,
        { 'Retry-After': '2' },
      ))
      .mockResolvedValueOnce(jsonResponse({ data: { accessToken: 'new', refreshToken: 'rt2' } }))
      .mockResolvedValueOnce(jsonResponse({}, 401))
    const { authApi } = await import('../api')
    const res = await authApi.listUsers()
    expect(res.error).toBe("You don't have permission to perform this action.")
    expect(res.errorMeta).toMatchObject({
      status: 401, code: 'AUTH_EXPIRED', correlationId: 'corr-1',
      retryAfter: '2', details: { hint: 'x' },
    })
  })

  it('drops a stale refresh token when rotation returns only an access token', async () => {
    localStorage.setItem('accessToken', 'expired')
    localStorage.setItem('refreshToken', 'rt')
    fetchMock()
      .mockResolvedValueOnce(jsonResponse({}, 401))
      .mockResolvedValueOnce(jsonResponse({ data: { accessToken: 'new' } }))
      .mockResolvedValueOnce(jsonResponse({ data: [] }))
    const { authApi } = await import('../api')
    const res = await authApi.listUsers()
    expect(res.data).toEqual([])
    expect(localStorage.getItem('accessToken')).toBe('new')
    expect(localStorage.getItem('refreshToken')).toBeNull()
  })

  it('redirects straight to login when a 401 arrives with no stored token', async () => {
    fetchMock().mockResolvedValueOnce(jsonResponse({}, 401))
    const { authApi } = await import('../api')
    const res = await authApi.listUsers()
    expect(res.error).toBe('Session expired. Please login again.')
    expect(window.location.href).toBe('/login')
  })

  it('skips browser side effects when window is unavailable', async () => {
    localStorage.setItem('accessToken', 'expired')
    fetchMock().mockResolvedValueOnce(jsonResponse({}, 401))
    vi.stubGlobal('window', undefined)
    const { authApi } = await import('../api')
    const res = await authApi.listUsers()
    expect(res.error).toBe('Session expired. Please login again.')
    expect(toastError).not.toHaveBeenCalled()
  })
})

describe('services/api request option branches', () => {
  it('sends the step-up token when resetting a credential', async () => {
    fetchMock().mockResolvedValueOnce(jsonResponse({ temporaryPassword: 't' }))
    const { authApi } = await import('../api')
    await authApi.resetUserCredential('u 1', 'tok')
    const [url, init] = fetchMock().mock.calls[0] as [string, RequestInit]
    expect(url).toContain('/api/v1/users/u%201/credential/reset')
    expect(JSON.parse(String(init.body))).toEqual({ stepUpToken: 'tok' })
  })

  it('serializes church search and sort parameters only when present', async () => {
    fetchMock()
      .mockResolvedValueOnce(jsonResponse({ content: [] }))
      .mockResolvedValueOnce(jsonResponse({ content: [] }))
    const { churchApi } = await import('../api')
    await churchApi.list({ page: 2, size: 5, search: 'grace', sort: 'name,asc' })
    await churchApi.list({ page: 1 })
    const first = fetchMock().mock.calls[0][0] as string
    const second = fetchMock().mock.calls[1][0] as string
    expect(first).toContain('page=2&size=5&search=grace&sort=name%2Casc')
    expect(second).toContain('page=1&size=10')
    expect(second).not.toContain('search=')
  })

  it('maps a missing elder user id to an empty string', async () => {
    fetchMock().mockResolvedValueOnce(jsonResponse({
      data: {
        id: 1, userId: null, firstName: 'E', lastName: 'L', gender: 'M',
        tel: '1', emailAddress: 'e@x.y',
      },
    }))
    const { eldersApi } = await import('../api')
    const res = await eldersApi.get('1')
    expect(res.data?.userId).toBe('')
    expect(res.data?.gender).toBe('Male')
  })
})
