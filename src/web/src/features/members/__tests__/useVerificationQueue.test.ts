import { renderHook, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { useVerificationQueue } from '../hooks/useVerificationQueue'
import { resolveChurchId, type QueueQuery } from '../logic/verificationQueue'

function baseQuery(overrides: Partial<QueueQuery> = {}): QueueQuery {
  return { churchId: '7', state: '', from: '', to: '', page: 1, size: 20, retry: 0, ...overrides }
}

function okResponse(json: unknown): Response {
  return { ok: true, status: 200, json: async () => json } as Response
}

function lastFetchUrl(fetchMock: ReturnType<typeof vi.fn>): string {
  expect(fetchMock).toHaveBeenCalled()
  return String(fetchMock.mock.calls[fetchMock.mock.calls.length - 1][0])
}

beforeEach(() => {
  try { sessionStorage.clear() } catch { /* ignore */ }
  try { localStorage.clear() } catch { /* ignore */ }
})

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

describe('resolveChurchId', () => {
  it('trims a tier church id', () => {
    expect(resolveChurchId('  42 ')).toBe('42')
  })

  it('ignores blank tier ids and falls back to stored values', () => {
    sessionStorage.setItem('churchId', '  9  ')
    expect(resolveChurchId('   ')).toBe('9')
    expect(resolveChurchId(null)).toBe('9')
  })

  it('skips blank stored values and reads alternate keys across storages', () => {
    sessionStorage.setItem('churchId', '   ')
    sessionStorage.setItem('activeChurchId', '')
    localStorage.setItem('church_id', '55')
    expect(resolveChurchId(null)).toBe('55')
    localStorage.clear()
    try { sessionStorage.clear() } catch { /* ignore */ }
    localStorage.setItem('selectedChurchId', '66')
    expect(resolveChurchId(null)).toBe('66')
  })

  it('prefers the session tier over a conflicting stored hint', () => {
    sessionStorage.setItem('churchId', '999')
    expect(resolveChurchId('7')).toBe('7')
  })

  it('returns empty when tier and all stored keys are empty', () => {
    expect(resolveChurchId(null)).toBe('')
    expect(resolveChurchId('   ')).toBe('')
  })

  it('returns empty default when storage throws', () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => { throw new Error('denied') })
    expect(resolveChurchId(null)).toBe('')
  })

  it('returns empty default with missing storage globals', () => {
    vi.stubGlobal('sessionStorage', undefined)
    vi.stubGlobal('localStorage', undefined)
    expect(resolveChurchId(null)).toBe('')
  })
})

describe('buildQueueUrl', () => {
  it('includes allowlisted state and valid dates', async () => {
    const fetchMock = vi.fn(async () => okResponse({ content: [], totalElements: 0, totalPages: 0 }))
    vi.stubGlobal('fetch', fetchMock)
    const { unmount } = renderHook(() => useVerificationQueue(baseQuery({ state: 'verified', from: '2026-01-01', to: '2026-01-31' })))
    await waitFor(() => expect(fetchMock).toHaveBeenCalled())
    const url = lastFetchUrl(fetchMock)
    expect(url).toContain('state=verified')
    expect(url).toContain('from=2026-01-01T00%3A00%3A00Z')
    expect(url).toContain('to=2026-01-31T23%3A59%3A59Z')
    unmount()
  })

  it('omits non-allowlisted state and invalid dates', async () => {
    const fetchMock = vi.fn(async () => okResponse({ content: [], totalElements: 0, totalPages: 0 }))
    vi.stubGlobal('fetch', fetchMock)
    const { unmount } = renderHook(() => useVerificationQueue(baseQuery({ state: 'bogus', from: 'not-a-date', to: '31/01/2026' })))
    await waitFor(() => expect(fetchMock).toHaveBeenCalled())
    const url = lastFetchUrl(fetchMock)
    expect(url).not.toContain('state=')
    expect(url).not.toContain('from=')
    expect(url).not.toContain('to=')
    unmount()
  })

  it.each([
    ['pending_verification', true],
    ['rejected', true],
  ])('passes allowlisted state %s', async (state, _present) => {
    const fetchMock = vi.fn(async () => okResponse({ content: [], totalElements: 0, totalPages: 0 }))
    vi.stubGlobal('fetch', fetchMock)
    const { unmount } = renderHook(() => useVerificationQueue(baseQuery({ state })))
    await waitFor(() => expect(fetchMock).toHaveBeenCalled())
    expect(lastFetchUrl(fetchMock)).toContain(`state=${state}`)
    unmount()
    void _present
  })

  it.each([
    [1, 'page=1'],
    [2.7, 'page=2'],
    [0, 'page=1'],
    [-3, 'page=1'],
    [Number.NaN, 'page=1'],
  ])('floors page %s to %s', async (page, expected) => {
    const fetchMock = vi.fn(async () => okResponse({ content: [], totalElements: 0, totalPages: 0 }))
    vi.stubGlobal('fetch', fetchMock)
    const { unmount } = renderHook(() => useVerificationQueue(baseQuery({ page })))
    await waitFor(() => expect(fetchMock).toHaveBeenCalled())
    expect(lastFetchUrl(fetchMock)).toContain(expected)
    unmount()
  })

  it('sends size and encodes church id', async () => {
    const fetchMock = vi.fn(async () => okResponse({ content: [], totalElements: 0, totalPages: 0 }))
    vi.stubGlobal('fetch', fetchMock)
    const { unmount } = renderHook(() => useVerificationQueue(baseQuery({ churchId: 'a/b', size: 7 })))
    await waitFor(() => expect(fetchMock).toHaveBeenCalled())
    const url = lastFetchUrl(fetchMock)
    expect(url).toContain('/api/v1/churches/a%2Fb/verifications?')
    expect(url).toContain('size=7')
    unmount()
  })

  it('scopes the request to the tier church id over a conflicting stored hint', async () => {
    sessionStorage.setItem('churchId', '999')
    const churchId = resolveChurchId('7')
    expect(churchId).toBe('7')
    const fetchMock = vi.fn(async () => okResponse({ content: [], totalElements: 0, totalPages: 0 }))
    vi.stubGlobal('fetch', fetchMock)
    const { unmount } = renderHook(() => useVerificationQueue(baseQuery({ churchId })))
    await waitFor(() => expect(fetchMock).toHaveBeenCalled())
    expect(lastFetchUrl(fetchMock)).toContain('/churches/7/')
    unmount()
  })

  it.each([
    [0, 'size=1'],
    [-5, 'size=1'],
    [Number.NaN, 'size=1'],
    [100, 'size=100'],
    [500, 'size=100'],
  ])('clamps size %s to %s (contract cap 100)', async (size, expected) => {
    const fetchMock = vi.fn(async () => okResponse({ content: [], totalElements: 0, totalPages: 0 }))
    vi.stubGlobal('fetch', fetchMock)
    const { unmount } = renderHook(() => useVerificationQueue(baseQuery({ size })))
    await waitFor(() => expect(fetchMock).toHaveBeenCalled())
    expect(lastFetchUrl(fetchMock)).toContain(expected)
    unmount()
  })
})

describe('normalizeRow / normalizeQueuePayload', () => {
  async function loadWith(payload: unknown, size = 20) {
    const fetchMock = vi.fn(async () => okResponse(payload))
    vi.stubGlobal('fetch', fetchMock)
    const { result, unmount } = renderHook(() => useVerificationQueue(baseQuery({ size })))
    await waitFor(() => expect(result.current.loading).toBe(false))
    const snapshot = { ...result.current, rows: [...result.current.rows] }
    unmount()
    return snapshot
  }

  it('normalizes content rows with id/name/state/date fallbacks', async () => {
    const out = await loadWith({ content: [
      { id: 12, memberName: 'Ada', state: 'verified', submittedAt: '2026-01-02T00:00:00Z' },
      { memberId: 'm-2', member_name: 'Bo', status: 'pending_verification', submitted_at: '2026-01-03' },
      { submissionId: 99, memberName: '   ', state: 5, submittedAt: 7 },
      { memberName: 42, state: null, submittedAt: null },
      null,
      'junk',
    ], totalElements: 6, totalPages: 1 })
    expect(out.rows[0]).toEqual({ id: '12', memberName: 'Ada', state: 'verified', submittedAt: '2026-01-02T00:00:00Z' })
    expect(out.rows[1]).toEqual({ id: 'm-2', memberName: 'Bo', state: 'pending_verification', submittedAt: '2026-01-03' })
    expect(out.rows[2].memberName).toBe('Member 99')
    expect(out.rows[2].state).toBe('')
    expect(out.rows[2].submittedAt).toBe('')
    expect(out.rows[3].memberName).toBe(`Member ${out.rows[3].id}`)
    expect(out.rows[4].id).toBe('row-4')
    expect(out.rows[5].id).toBe('row-5')
    expect(out.totalElements).toBe(6)
    expect(out.totalPages).toBe(1)
  })

  it('accepts items payloads and total fallback', async () => {
    const out = await loadWith({ items: [{ id: 'a', memberName: 'Al', state: 'verified', submittedAt: 'x' }], total: 1 })
    expect(out.rows).toHaveLength(1)
    expect(out.totalElements).toBe(1)
    expect(out.totalPages).toBe(1)
  })

  it('falls back to row count when totals are missing or invalid', async () => {
    const empty = await loadWith({ nope: true })
    expect(empty.rows).toEqual([])
    expect(empty.totalElements).toBe(0)
    const badTotals = await loadWith({ content: [{ id: 'a' }], totalElements: -4, totalPages: Number.NaN })
    expect(badTotals.totalElements).toBe(1)
    expect(badTotals.totalPages).toBe(0)
    const nonFinite = await loadWith({ content: [{ id: 'a' }], totalElements: Number.POSITIVE_INFINITY, totalPages: Number.POSITIVE_INFINITY })
    expect(nonFinite.totalElements).toBe(1)
    expect(nonFinite.totalPages).toBe(0)
  })

  it('handles null payload and fractional totals', async () => {
    const nulled = await loadWith(null)
    expect(nulled.rows).toEqual([])
    const frac = await loadWith({ content: [{ id: '1' }, { id: '2' }], totalElements: 2.9, totalPages: 1.9 })
    expect(frac.totalElements).toBe(2)
    expect(frac.totalPages).toBe(1)
  })
})

describe('loadQueue / hook transitions', () => {
  it('loads successfully and clears failed', async () => {
    const fetchMock = vi.fn(async () => okResponse({ content: [{ id: '1', memberName: 'Zed', state: 'verified', submittedAt: 't' }], totalElements: 1, totalPages: 2 }))
    vi.stubGlobal('fetch', fetchMock)
    const { result, unmount } = renderHook(() => useVerificationQueue(baseQuery()))
    await waitFor(() => expect(result.current.loading).toBe(false))
    expect(result.current.failed).toBe(false)
    expect(result.current.rows).toHaveLength(1)
    expect(result.current.totalPages).toBe(2)
    unmount()
  })

  it('marks failed on non-ok response', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => ({ ok: false, status: 500, json: async () => ({}) }) as Response))
    const { result, unmount } = renderHook(() => useVerificationQueue(baseQuery()))
    await waitFor(() => expect(result.current.failed).toBe(true))
    expect(result.current.loading).toBe(false)
    expect(result.current.rows).toEqual([])
    expect(result.current.totalElements).toBe(0)
    expect(result.current.totalPages).toBe(0)
    unmount()
  })

  it('marks failed on network rejection', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => { throw new Error('down') }))
    const { result, unmount } = renderHook(() => useVerificationQueue(baseQuery()))
    await waitFor(() => expect(result.current.failed).toBe(true))
    expect(result.current.loading).toBe(false)
    unmount()
  })

  it('fails fast when church id is empty', async () => {
    const fetchMock = vi.fn(async () => okResponse({ content: [] }))
    vi.stubGlobal('fetch', fetchMock)
    const { result, unmount } = renderHook(() => useVerificationQueue(baseQuery({ churchId: '' })))
    await waitFor(() => expect(result.current.failed).toBe(true))
    expect(fetchMock).not.toHaveBeenCalled()
    expect(result.current.loading).toBe(false)
    unmount()
  })

  it('ignores late success after unmount (abort path)', async () => {
    let resolveFetch!: (value: Response) => void
    const fetchMock = vi.fn(() => new Promise<Response>((resolve) => { resolveFetch = resolve }))
    vi.stubGlobal('fetch', fetchMock)
    const { unmount } = renderHook(() => useVerificationQueue(baseQuery()))
    await waitFor(() => expect(fetchMock).toHaveBeenCalled())
    unmount()
    resolveFetch(okResponse({ content: [{ id: 'late' }], totalElements: 1, totalPages: 1 }))
    await new Promise((resolve) => { setTimeout(resolve, 20) })
  })

  it('ignores abort rejection after unmount', async () => {
    let rejectFetch!: (reason: unknown) => void
    const fetchMock = vi.fn((_: string, init?: RequestInit) => new Promise<Response>(((_resolve, reject) => {
      rejectFetch = reject
      init?.signal?.addEventListener('abort', () => reject(new DOMException('aborted', 'AbortError')))
    })))
    vi.stubGlobal('fetch', fetchMock)
    const { unmount } = renderHook(() => useVerificationQueue(baseQuery()))
    await waitFor(() => expect(fetchMock).toHaveBeenCalled())
    unmount()
    rejectFetch(new DOMException('aborted', 'AbortError'))
    await new Promise((resolve) => { setTimeout(resolve, 20) })
  })
})
