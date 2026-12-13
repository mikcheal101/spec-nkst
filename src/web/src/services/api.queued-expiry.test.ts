import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const toastError = vi.fn()
vi.mock('react-hot-toast', () => ({ default: { error: (...args: any[]) => toastError(...args), success: vi.fn() } }))

function jsonResponse(body: unknown, status = 200, headers: Record<string, string> = {}) {
  return {
    ok: status >= 200 && status < 300,
    status,
    headers: new Headers(headers),
    text: async () => (typeof body === 'string' ? body : JSON.stringify(body)),
    json: async () => body,
  } as any
}

describe('services/api queued refresh failure', () => {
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

  it('failed refresh plus two queued callers ends cleared and at /login', async () => {
    localStorage.setItem('accessToken', 'old')
    localStorage.setItem('refreshToken', 'rt')
    ;(globalThis.fetch as any)
      .mockResolvedValueOnce(jsonResponse({ message: 'expired' }, 401))
      .mockResolvedValueOnce(jsonResponse({ message: 'expired' }, 401))
      .mockResolvedValueOnce(jsonResponse({ message: 'denied' }, 401))
    const { authApi } = await import('./api')
    const p1 = authApi.listUsers()
    const p2 = authApi.getMyPermissions()
    const [r1, r2] = await Promise.all([p1, p2])
    await vi.runAllTimersAsync()
    expect(r1.error).toBe('Session expired. Please login again.')
    expect(r2.error).toBe('Session expired. Please login again.')
    expect(localStorage.getItem('accessToken')).toBeNull()
    expect(localStorage.getItem('refreshToken')).toBeNull()
    expect(window.location.href).toBe('/login')
    expect((globalThis.fetch as any).mock.calls.length).toBe(3)
  })
})
