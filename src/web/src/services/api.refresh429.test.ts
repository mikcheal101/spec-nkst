import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { refreshBackoffMs } from './api'

function jsonResponse(body: unknown, status = 200, headers: Record<string, string> = {}) {
  return {
    ok: status >= 200 && status < 300,
    status,
    headers: new Headers(headers),
    text: async () => (typeof body === 'string' ? body : JSON.stringify(body)),
    json: async () => body,
  } as any
}

describe('services/api refresh rate limit', () => {
  beforeEach(() => {
    vi.resetModules()
    vi.clearAllMocks()
    localStorage.clear()
    ;(globalThis as any).fetch = vi.fn()
    delete (window as any).location
    ;(window as any).location = { href: '', reload: vi.fn() }
    vi.useFakeTimers()
  })
  afterEach(() => {
    vi.useRealTimers()
  })

  it('429 on refresh keeps stored tokens and schedules a retry', async () => {
    localStorage.setItem('accessToken', 'old')
    localStorage.setItem('refreshToken', 'rt')
    ;(globalThis.fetch as any)
      .mockResolvedValueOnce(jsonResponse({ message: 'expired' }, 401))
      .mockResolvedValueOnce(jsonResponse({ message: 'slow' }, 429, { 'Retry-After': '1' }))
      .mockResolvedValueOnce(jsonResponse({ data: { accessToken: 'new', refreshToken: 'rt2' } }, 200))
      .mockResolvedValueOnce(jsonResponse({ data: [{ id: 'u1' }] }, 200))
    const { authApi } = await import('./api')
    const pending = authApi.listUsers()
    await vi.advanceTimersByTimeAsync(0)
    expect((globalThis.fetch as any).mock.calls.length).toBe(2)
    expect(localStorage.getItem('accessToken')).toBe('old')
    expect(localStorage.getItem('refreshToken')).toBe('rt')
    await vi.advanceTimersByTimeAsync(1000)
    const res = await pending
    expect(res.data).toEqual([{ id: 'u1' }])
    expect(localStorage.getItem('accessToken')).toBe('new')
    expect(localStorage.getItem('refreshToken')).toBe('rt2')
    expect(window.location.href).not.toBe('/login')
  })

  it('maps 429 to the backoff message and surfaces retryAfter', async () => {
    ;(globalThis.fetch as any).mockResolvedValueOnce(
      jsonResponse({ code: 'RATE_LIMITED' }, 429, { 'Retry-After': '60' }),
    )
    const { rolesApi } = await import('./api')
    const res = await rolesApi.list()
    expect(res.error).toBe('Too many requests. Please slow down.')
    expect(res.errorMeta).toMatchObject({ status: 429, retryAfter: '60' })
  })

  it('computes the refresh backoff delay from Retry-After', () => {
    expect(refreshBackoffMs('2')).toBe(2000)
    expect(refreshBackoffMs(null)).toBe(1000)
    expect(refreshBackoffMs('not-a-number')).toBe(1000)
    expect(refreshBackoffMs('-5')).toBe(1000)
    expect(refreshBackoffMs('3600')).toBe(120000)
  })
})
