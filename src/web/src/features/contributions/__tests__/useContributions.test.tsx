import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { act, renderHook, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import {
  codedMessage,
  toMinor,
  useContributionCategories,
  useContributionReceipt,
  useContributionsList,
  useRecordContribution,
} from '../hooks/useContributions'
import type { ContributionCategory } from '../hooks/useContributions'
import { ApiError } from '../../../shared/utils/error'

vi.mock('../../../services/api', () => ({
  contributionApi: {
    listContributions: vi.fn(),
    recordContribution: vi.fn(),
  },
}))

import { contributionApi } from '../../../services/api'

function createWrapper() {
  const qc = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  })
  const wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={qc}>{children}</QueryClientProvider>
  )
  return { wrapper, qc }
}

function jsonResponse(payload: unknown, init: { ok?: boolean; status?: number } = {}) {
  const status = init.status ?? 200
  return {
    ok: init.ok ?? (status >= 200 && status < 300),
    status,
    text: async () => (payload === undefined ? '' : JSON.stringify(payload)),
  } as unknown as Response
}

function stubFetch(payload: unknown, init?: { ok?: boolean; status?: number }) {
  const fetchMock = vi.fn().mockResolvedValue(jsonResponse(payload, init))
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

const category = (overrides: Partial<ContributionCategory> = {}): ContributionCategory => ({
  id: 'cat-1',
  name: 'Tithe',
  type: 'TITHE',
  currency: 'NGN',
  active: true,
  ...overrides,
})

beforeEach(() => { vi.clearAllMocks(); localStorage.setItem('accessToken', 'tok') })

afterEach(() => { localStorage.clear(); vi.unstubAllGlobals() })

describe('useContributionsList', () => {
  it('fetches contributions', async () => {
    vi.mocked(contributionApi.listContributions).mockResolvedValueOnce({ data: [{ id: 'c1', amount: 100 }] })
    const { wrapper } = createWrapper()
    const { result } = renderHook(() => useContributionsList(), { wrapper })
    await waitFor(() => expect(result.current.isLoading).toBe(false))
    expect(result.current.data).toEqual([{ id: 'c1', amount: 100 }])
  })

  it('ignores a client church filter: the server scopes from claims', async () => {
    vi.mocked(contributionApi.listContributions).mockResolvedValueOnce({ data: [] })
    const { wrapper } = createWrapper()
    const { result } = renderHook(() => useContributionsList({ churchId: 'church-1' }), { wrapper })
    await waitFor(() => expect(result.current.isLoading).toBe(false))
    expect(contributionApi.listContributions).toHaveBeenCalledWith()
  })

  it('short-circuits without a token instead of calling bare', async () => {
    localStorage.removeItem('accessToken')
    const { wrapper } = createWrapper()
    const { result } = renderHook(() => useContributionsList(), { wrapper })
    await waitFor(() => expect(result.current.isError).toBe(true))
    expect(result.current.error).toMatchObject({ code: 'UNAUTHENTICATED', status: 401 })
    expect(contributionApi.listContributions).not.toHaveBeenCalled()
  })

  it('surfaces API errors through unwrap', async () => {
    vi.mocked(contributionApi.listContributions).mockResolvedValueOnce({
      error: 'boom',
      errorMeta: { code: 'BOOM', status: 500 },
    })
    const { wrapper } = createWrapper()
    const { result } = renderHook(() => useContributionsList(), { wrapper })
    await waitFor(() => expect(result.current.isError).toBe(true))
    expect(result.current.error).toMatchObject({ message: 'boom', code: 'BOOM', status: 500 })
  })
})

describe('useRecordContribution', () => {
  it('records minor units with an idempotency key and invalidates caches', async () => {
    const fetchMock = stubFetch({ data: { id: 'c1' } })
    const { wrapper, qc } = createWrapper()
    const invalidate = vi.spyOn(qc, 'invalidateQueries')
    const { result } = renderHook(() => useRecordContribution(), { wrapper })
    await act(async () => {
      await result.current.mutateAsync({ amountMinor: 100000, currency: 'NGN', idempotencyKey: 'legacy-1' })
    })
    const [, init] = fetchMock.mock.calls[0]
    expect(String(fetchMock.mock.calls[0][0])).toContain('/api/v1/contributions')
    expect((init.headers as Record<string, string>)['Idempotency-Key']).toBe('legacy-1')
    expect(init.body).toBe(JSON.stringify({ amountMinor: 100000, currency: 'NGN' }))
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['contributions'] })
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['dashboard', 'counters'] })
  })

  it('mints an idempotency key when the caller has none', async () => {
    const fetchMock = stubFetch({ data: { id: 'c1' } })
    const { wrapper } = createWrapper()
    const { result } = renderHook(() => useRecordContribution(), { wrapper })
    await act(async () => { await result.current.mutateAsync({ amountMinor: 100 }) })
    expect((fetchMock.mock.calls[0][1].headers as Record<string, string>)['Idempotency-Key']).toEqual(expect.any(String))
  })

  it('does not invalidate caches when the API rejects', async () => {
    stubFetch({ message: 'nope' }, { ok: false, status: 500 })
    const { wrapper, qc } = createWrapper()
    const invalidate = vi.spyOn(qc, 'invalidateQueries')
    const { result } = renderHook(() => useRecordContribution(), { wrapper })
    await act(async () => {
      await expect(result.current.mutateAsync({ amountMinor: 1 })).rejects.toThrow('nope')
    })
    expect(invalidate).not.toHaveBeenCalled()
  })
})

describe('useContributionCategories', () => {
  it('loads active categories from the contribution API', async () => {
    const fetchMock = stubFetch({ data: [category()] })
    const { wrapper } = createWrapper()
    const { result } = renderHook(() => useContributionCategories(), { wrapper })
    await waitFor(() => expect(result.current.data).toHaveLength(1))
    expect(fetchMock).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/contributions/categories'),
      expect.objectContaining({ method: 'GET' }),
    )
  })

  it('exposes coded server errors', async () => {
    stubFetch({ message: 'server down', code: 'CONTRIBUTION_DOWN' }, { ok: false, status: 500 })
    const { wrapper } = createWrapper()
    const { result } = renderHook(() => useContributionCategories(), { wrapper })
    await waitFor(() => expect(result.current.isError).toBe(true))
    expect(codedMessage(result.current.error)).toBe('CONTRIBUTION_DOWN: server down')
  })
})

describe('codedMessage', () => {
  it('prefixes ApiError codes', () => {
    expect(codedMessage(new ApiError('boom', { code: 'DUPLICATE' }))).toBe('DUPLICATE: boom')
  })

  it('returns the ApiError message when no code is set', () => {
    expect(codedMessage(new ApiError('plain'))).toBe('plain')
  })

  it('returns plain Error messages', () => {
    expect(codedMessage(new Error('network failed'))).toBe('network failed')
  })

  it('falls back for non-Error values', () => {
    expect(codedMessage('nope')).toBe('Request failed')
    expect(codedMessage(undefined)).toBe('Request failed')
  })
})

describe('toMinor', () => {
  it('converts major units to rounded minor units', () => {
    expect(toMinor(10.1)).toBe(1010)
    expect(toMinor(12.345)).toBe(1235)
    expect(toMinor(0)).toBe(0)
  })
})

describe('useContributionReceipt', () => {
  it('stays idle without an id', () => {
    const fetchMock = vi.fn()
    vi.stubGlobal('fetch', fetchMock)
    const { wrapper } = createWrapper()
    const { result } = renderHook(() => useContributionReceipt(null), { wrapper })
    expect(result.current.fetchStatus).toBe('idle')
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('polls while pending and stops once settled', async () => {
    const fetchMock = stubFetch({ data: { id: 'rcpt-1', status: 'pending', currency: 'NGN' } })
    const { wrapper, qc } = createWrapper()
    const { result } = renderHook(() => useContributionReceipt('rcpt-1'), { wrapper })

    await waitFor(() => expect(result.current.data?.status).toBe('pending'))
    expect(fetchMock).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/contributions/rcpt-1'),
      expect.objectContaining({ method: 'GET' }),
    )

    const query = qc.getQueryCache().find({ queryKey: ['contribution-receipt', 'rcpt-1'] })
    const refetchInterval =
      query?.options.refetchInterval as unknown as (q: { state: { data?: { status?: string } } }) => number | false | undefined
    expect(refetchInterval({ state: { data: { status: 'pending' } } })).toBe(3000)
    expect(refetchInterval({ state: { data: { status: 'settled' } } })).toBe(false)
    expect(refetchInterval({ state: {} })).toBe(false)
  })

  it('settles a receipt', async () => {
    stubFetch({ data: { id: 'rcpt-2', status: 'settled', currency: 'NGN' } })
    const { wrapper } = createWrapper()
    const { result } = renderHook(() => useContributionReceipt('rcpt-2'), { wrapper })
    await waitFor(() => expect(result.current.data?.status).toBe('settled'))
  })
})
