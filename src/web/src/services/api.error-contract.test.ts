import { beforeEach, describe, expect, it, vi } from 'vitest'

const toastError = vi.fn()
vi.mock('react-hot-toast', () => ({ default: { error: (...args: any[]) => toastError(...args), success: vi.fn() } }))

function jsonResponse(body: unknown, status: number, headers: Record<string, string> = {}) {
  return {
    ok: status >= 200 && status < 300,
    status,
    statusText: 'ERR',
    headers: new Headers(headers),
    text: async () => (typeof body === 'string' ? body : JSON.stringify(body)),
    json: async () => body,
  } as any
}

describe('services/api standardized error contract', () => {
  beforeEach(() => {
    vi.resetModules()
    vi.clearAllMocks()
    localStorage.clear()
    ;(globalThis as any).fetch = vi.fn()
  })

  it('propagates a correlation id header on mutation requests', async () => {
    ;(globalThis.fetch as any).mockResolvedValueOnce(jsonResponse({ id: 7 }, 201))
    const { churchApi } = await import('./api')
    await churchApi.create({ name: 'Child', address: 'A', parentChurchId: 1 })

    const headers = (globalThis.fetch as any).mock.calls[0][1].headers
    expect(headers['X-Correlation-ID']).toBeTruthy()
    expect(headers['Content-Type']).toBe('application/json')
  })

  it('retains ErrorResponse code, correlation and Retry-After on failures', async () => {
    ;(globalThis.fetch as any).mockResolvedValueOnce(jsonResponse({
      timestamp: '2026-11-28T00:00:00Z',
      status: 429,
      error: 'Too Many Requests',
      code: 'RATE_LIMITED',
      message: 'Rate limit exceeded',
      path: '/api/v1/churches',
      correlationId: 'corr-009',
    }, 429, { 'Retry-After': '60' }))

    const { churchApi } = await import('./api')
    const res = await churchApi.create({ name: 'Child', address: 'A', parentChurchId: 1 })

    expect(res.error).toBe('Rate limit exceeded')
    expect(res.errorMeta).toMatchObject({
      status: 429,
      code: 'RATE_LIMITED',
      correlationId: 'corr-009',
      retryAfter: '60',
    })
  })

  it('throws ApiError with structured metadata through unwrap', async () => {
    ;(globalThis.fetch as any).mockResolvedValueOnce(jsonResponse({
      status: 403,
      error: 'Forbidden',
      code: 'AUTHZ_FORBIDDEN',
      message: 'Church scope denied',
      correlationId: 'corr-403',
    }, 403))

    const { churchApi } = await import('./api')
    const { unwrap } = await import('../hooks/useApi')

    await expect(unwrap(churchApi.create({ name: 'Child', address: 'A', parentChurchId: 1 })))
      .rejects.toMatchObject({ name: 'ApiError', status: 403, code: 'AUTHZ_FORBIDDEN', correlationId: 'corr-403' })
  })
})
