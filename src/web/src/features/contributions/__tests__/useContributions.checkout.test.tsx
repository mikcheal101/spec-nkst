import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { act, renderHook } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import {
  formatMinor,
  isMismatchHold,
  normalizeBankTransfer,
  useInitiateBankTransfer,
  useSubmitContribution,
} from '../hooks/useContributions'
import type { ContributionCategory, ContributionSubmitInput } from '../hooks/useContributions'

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

function setNavigatorOnline(online: boolean) {
  Object.defineProperty(window.navigator, 'onLine', { configurable: true, get: () => online })
}

const category = (overrides: Partial<ContributionCategory> = {}): ContributionCategory => ({
  id: 'cat-1',
  name: 'Tithe',
  type: 'TITHE',
  currency: 'NGN',
  active: true,
  ...overrides,
})

const submitInput = (overrides: Partial<ContributionSubmitInput> = {}): ContributionSubmitInput => ({
  categoryId: 'cat-1',
  amountMinor: 5000,
  currency: 'NGN',
  churchId: 'church-1',
  ...overrides,
})

beforeEach(() => { vi.clearAllMocks(); localStorage.setItem('accessToken', 'tok') })

afterEach(() => {
  localStorage.clear()
  delete (window.navigator as unknown as { onLine?: boolean }).onLine
  vi.unstubAllGlobals()
})

describe('useSubmitContribution', () => {
  it('submits with an explicit idempotency key and invalidates caches', async () => {
    const fetchMock = stubFetch({ data: { id: 'rcpt-1', status: 'pending', currency: 'NGN' } })
    const { wrapper, qc } = createWrapper()
    const invalidate = vi.spyOn(qc, 'invalidateQueries')
    const { result } = renderHook(() => useSubmitContribution(), { wrapper })

    let receipt: unknown
    await act(async () => {
      receipt = await result.current.mutateAsync(submitInput({ idempotencyKey: 'idem-1' }))
    })

    expect(receipt).toEqual({ id: 'rcpt-1', status: 'pending', currency: 'NGN' })
    expect(fetchMock).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/contributions'),
      expect.objectContaining({
        method: 'POST',
        headers: expect.objectContaining({
          'Content-Type': 'application/json',
          'Idempotency-Key': 'idem-1',
        }),
        // church_id is never sent: the server scopes church from the caller claims.
        body: JSON.stringify({
          category_id: 'cat-1',
          amountMinor: 5000,
          currency: 'NGN',
        }),
      }),
    )
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['contributions'] })
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['dashboard', 'counters'] })
  })

  it('generates an idempotency key and accepts USD within the category range', async () => {
    const fetchMock = stubFetch({ id: 'rcpt-2', status: 'settled', currency: 'USD' })
    const { wrapper } = createWrapper()
    const { result } = renderHook(() => useSubmitContribution(), { wrapper })

    await act(async () => {
      await result.current.mutateAsync(submitInput({
        currency: 'USD',
        category: category({ currency: 'USD', minAmountMinor: 100, maxAmountMinor: 10000 }),
      }))
    })

    const [, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    const headers = init.headers as Record<string, string>
    expect(headers['Idempotency-Key']).toEqual(expect.any(String))
    expect(headers['Idempotency-Key']).not.toBe('')
    expect(init.body).toBe(JSON.stringify({
      category_id: 'cat-1',
      amountMinor: 5000,
      currency: 'USD',
    }))
  })

  it('rejects unsupported currencies before calling the API', async () => {
    const fetchMock = stubFetch({})
    const { wrapper } = createWrapper()
    const { result } = renderHook(() => useSubmitContribution(), { wrapper })
    await act(async () => {
      await expect(result.current.mutateAsync(submitInput({ currency: 'GBP' }))).rejects.toMatchObject({
        name: 'ApiError',
        status: 400,
        code: 'UNSUPPORTED_CURRENCY',
        message: 'Unsupported currency GBP. Use NGN or USD.',
      })
    })
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('rejects amounts below the category minimum', async () => {
    const fetchMock = stubFetch({})
    const { wrapper } = createWrapper()
    const { result } = renderHook(() => useSubmitContribution(), { wrapper })
    await act(async () => {
      await expect(result.current.mutateAsync(submitInput({
        amountMinor: 500,
        category: category({ minAmountMinor: 1000 }),
      }))).rejects.toMatchObject({
        status: 422,
        code: 'AMOUNT_OUT_OF_RANGE',
        message: 'Amount is below the minimum of NGN 10.00 for this category.',
      })
    })
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('rejects amounts above the category maximum', async () => {
    const fetchMock = stubFetch({})
    const { wrapper } = createWrapper()
    const { result } = renderHook(() => useSubmitContribution(), { wrapper })
    await act(async () => {
      await expect(result.current.mutateAsync(submitInput({
        amountMinor: 50000,
        category: category({ maxAmountMinor: 10000 }),
      }))).rejects.toMatchObject({
        status: 422,
        code: 'AMOUNT_OUT_OF_RANGE',
        message: 'Amount is above the maximum of NGN 100.00 for this category.',
      })
    })
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('fails closed when offline', async () => {
    const fetchMock = stubFetch({})
    setNavigatorOnline(false)
    const { wrapper } = createWrapper()
    const { result } = renderHook(() => useSubmitContribution(), { wrapper })
    await act(async () => {
      await expect(result.current.mutateAsync(submitInput())).rejects.toMatchObject({
        status: 503,
        code: 'OFFLINE',
        message: expect.stringContaining('You are offline'),
      })
    })
    expect(fetchMock).not.toHaveBeenCalled()
  })
})

describe('bank-transfer channel re-exports', () => {
  it('formats minor amounts with exactly two fraction digits', () => {
    expect(formatMinor(5000, 'NGN')).toBe('NGN 50.00')
  })

  it('detects mismatch holds', () => {
    expect(isMismatchHold(null)).toBe(false)
    expect(isMismatchHold({ id: 'r', currency: 'NGN', status: 'held' })).toBe(true)
    expect(isMismatchHold({ id: 'r', currency: 'NGN', status: 'pending', holdReason: 'amount mismatch' })).toBe(true)
    expect(isMismatchHold({ id: 'r', currency: 'NGN', status: 'pending' })).toBe(false)
  })

  it('normalizes snake_case virtual-account payloads', () => {
    expect(normalizeBankTransfer({
      id: 'bt-1',
      account_number: '0123',
      bank_name: 'GTB',
      amount_minor: 5000,
      reference: 'ref-1',
    })).toMatchObject({
      id: 'bt-1',
      accountNumber: '0123',
      bankName: 'GTB',
      amountMinor: 5000,
      currency: 'NGN',
      reference: 'ref-1',
      status: 'pending',
    })
  })

  it('initiates a bank transfer', async () => {
    const fetchMock = stubFetch({
      data: { id: 'bt-1', account_number: '0123', bank_name: 'GTB', amount_minor: 5000, currency: 'NGN', reference: 'ref-1', status: 'pending' },
    })
    const { wrapper } = createWrapper()
    const { result } = renderHook(() => useInitiateBankTransfer(), { wrapper })

    let initiation: unknown
    await act(async () => {
      initiation = await result.current.mutateAsync(submitInput({ idempotencyKey: 'idem-bt' }))
    })

    expect(initiation).toMatchObject({ id: 'bt-1', accountNumber: '0123', bankName: 'GTB', reference: 'ref-1' })
    expect(fetchMock).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/contributions/bank-transfer/initiate'),
      expect.objectContaining({
        method: 'POST',
        headers: expect.objectContaining({ 'Idempotency-Key': 'idem-bt' }),
      }),
    )
  })

  it('rejects out-of-range bank transfers before the API call', async () => {
    const fetchMock = stubFetch({})
    const { wrapper } = createWrapper()
    const { result } = renderHook(() => useInitiateBankTransfer(), { wrapper })
    await act(async () => {
      await expect(result.current.mutateAsync(submitInput({
        category: category({ minAmountMinor: 10000 }),
      }))).rejects.toMatchObject({ code: 'AMOUNT_OUT_OF_RANGE' })
    })
    expect(fetchMock).not.toHaveBeenCalled()
  })
})
