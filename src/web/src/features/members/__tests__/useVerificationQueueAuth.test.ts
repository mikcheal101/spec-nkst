import { renderHook, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { useVerificationQueue } from '../hooks/useVerificationQueue'
import type { QueueQuery } from '../logic/verificationQueue'

function baseQuery(overrides: Partial<QueueQuery> = {}): QueueQuery {
  return { churchId: '7', state: '', from: '', to: '', page: 1, size: 20, retry: 0, ...overrides }
}

function okResponse(json: unknown): Response {
  return { ok: true, status: 200, json: async () => json } as Response
}

beforeEach(() => {
  try { sessionStorage.clear() } catch { /* ignore */ }
  try { localStorage.clear() } catch { /* ignore */ }
})

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

describe('useVerificationQueue auth header (F1)', () => {
  it('attaches Bearer token from localStorage accessToken', async () => {
    localStorage.setItem('accessToken', 'tok-123')
    const fetchMock = vi.fn(async () => okResponse({ content: [], totalElements: 0, totalPages: 0 }))
    vi.stubGlobal('fetch', fetchMock)
    const { result, unmount } = renderHook(() => useVerificationQueue(baseQuery()))
    await waitFor(() => expect(result.current.loading).toBe(false))
    expect(fetchMock).toHaveBeenCalled()
    const init = fetchMock.mock.calls[0][1] as RequestInit
    expect((init.headers as Record<string, string>)['Authorization']).toBe('Bearer tok-123')
    unmount()
  })

  it('omits Authorization when no token is stored', async () => {
    const fetchMock = vi.fn(async () => okResponse({ content: [], totalElements: 0, totalPages: 0 }))
    vi.stubGlobal('fetch', fetchMock)
    const { result, unmount } = renderHook(() => useVerificationQueue(baseQuery()))
    await waitFor(() => expect(result.current.loading).toBe(false))
    const init = fetchMock.mock.calls[0][1] as RequestInit
    expect(init.headers).toBeUndefined()
    unmount()
  })

  it('treats 401 as failed:true (fail-closed)', async () => {
    localStorage.setItem('accessToken', 'stale-token')
    vi.stubGlobal('fetch', vi.fn(async () => ({ ok: false, status: 401, json: async () => ({}) }) as Response))
    const { result, unmount } = renderHook(() => useVerificationQueue(baseQuery()))
    await waitFor(() => expect(result.current.failed).toBe(true))
    expect(result.current.loading).toBe(false)
    expect(result.current.rows).toEqual([])
    unmount()
  })

  it('purges the stale token and flags the session expired on 401', async () => {
    localStorage.setItem('accessToken', 'stale-token')
    vi.stubGlobal('fetch', vi.fn(async () => ({ ok: false, status: 401, json: async () => ({}) }) as Response))
    const { result, unmount } = renderHook(() => useVerificationQueue(baseQuery()))
    await waitFor(() => expect(result.current.sessionExpired).toBe(true))
    expect(result.current.failed).toBe(true)
    expect(result.current.loading).toBe(false)
    expect(result.current.rows).toEqual([])
    expect(localStorage.getItem('accessToken')).toBeNull()
    unmount()
  })

  it('clears the expired-session flag when the next load succeeds', async () => {
    localStorage.setItem('accessToken', 'stale-token')
    vi.stubGlobal('fetch', vi.fn(async () => ({ ok: false, status: 401, json: async () => ({}) }) as Response))
    const { result, unmount, rerender } = renderHook(
      ({ retry }: { retry: number }) => useVerificationQueue(baseQuery({ retry })),
      { initialProps: { retry: 0 } },
    )
    await waitFor(() => expect(result.current.sessionExpired).toBe(true))
    const okFetch = vi.fn(async () => okResponse({ content: [], totalElements: 0, totalPages: 0 }))
    vi.stubGlobal('fetch', okFetch)
    rerender({ retry: 1 })
    await waitFor(() => expect(okFetch).toHaveBeenCalled())
    await waitFor(() => expect(result.current.loading).toBe(false))
    expect(result.current.sessionExpired).toBe(false)
    expect(result.current.failed).toBe(false)
    unmount()
  })
})
