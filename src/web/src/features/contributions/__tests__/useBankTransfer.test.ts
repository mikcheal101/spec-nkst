import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { act, renderHook } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { createElement, type ReactNode } from 'react'
import { ApiError } from '../../../shared/utils/error'
import {
  contributionRequest,
  formatMinor,
  isMismatchHold,
  newIdempotencyKey,
  normalizeBankTransfer,
  useInitiateBankTransfer,
} from '../hooks/useBankTransfer'

const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status })

function stubFetch(impl: (url: string, init?: RequestInit) => Promise<Response>) {
  const mock = vi.fn(impl)
  vi.stubGlobal('fetch', mock)
  return mock
}

function setup() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  const invalidate = vi.spyOn(qc, 'invalidateQueries')
  const wrapper = ({ children }: { children: ReactNode }) =>
    createElement(QueryClientProvider, { client: qc }, children)
  return { invalidate, wrapper }
}

beforeEach(() => { vi.clearAllMocks(); localStorage.setItem('accessToken', 'tok') })
afterEach(() => { localStorage.clear(); vi.unstubAllGlobals(); vi.unstubAllEnvs(); vi.useRealTimers() })

describe('newIdempotencyKey', () => {
  it('uses randomUUID or falls back when it is missing or crypto is undefined', () => {
    vi.stubGlobal('crypto', { randomUUID: () => 'uuid-1' })
    expect(newIdempotencyKey()).toBe('uuid-1')
    vi.stubGlobal('crypto', {})
    expect(newIdempotencyKey()).toMatch(/^web-\d+-/)
    vi.stubGlobal('crypto', undefined)
    expect(newIdempotencyKey()).toMatch(/^web-\d+-/)
  })
})

describe('contributionRequest', () => {
  it('blocks offline requests before fetching', async () => {
    vi.stubGlobal('navigator', { onLine: false })
    const fetchMock = stubFetch(async () => json({}))
    await expect(contributionRequest('/x')).rejects.toMatchObject({ code: 'OFFLINE', status: 0 })
    expect(fetchMock).not.toHaveBeenCalled()
  })
  it('treats a missing navigator as online and an empty body as {}', async () => {
    vi.stubGlobal('navigator', undefined)
    const fetchMock = stubFetch(async () => new Response('', { status: 200 }))
    await expect(contributionRequest('/x')).resolves.toEqual({})
    const [url, init] = fetchMock.mock.calls[0]
    expect(url).toBe('http://localhost:82/x')
    expect(init).toMatchObject({ method: 'GET', body: undefined })
    expect(init?.headers).toMatchObject({ Authorization: 'Bearer tok' })
    expect(init?.headers).not.toHaveProperty('Idempotency-Key')
  })
  it('short-circuits without a token instead of calling bare', async () => {
    localStorage.removeItem('accessToken')
    const fetchMock = stubFetch(async () => json({}))
    await expect(contributionRequest('/x')).rejects.toMatchObject({ code: 'UNAUTHENTICATED', status: 401 })
    expect(fetchMock).not.toHaveBeenCalled()
  })
  it('surfaces unparseable bodies as coded API errors', async () => {
    stubFetch(async () => new Response('<html>nope', { status: 502 }))
    await expect(contributionRequest('/x')).rejects.toMatchObject({
      status: 502,
      message: 'Request failed (502)',
    })
  })
  it('sends auth, correlation, idempotency headers and a JSON body', async () => {
    localStorage.setItem('accessToken', 'tok')
    const fetchMock = stubFetch(async () => json({ data: { id: 'x' } }))
    await expect(contributionRequest('/x', { method: 'POST', body: { a: 1 }, idempotencyKey: 'idem' }))
      .resolves.toEqual({ id: 'x' })
    const [, init] = fetchMock.mock.calls[0]
    expect(init?.method).toBe('POST')
    expect(init?.body).toBe(JSON.stringify({ a: 1 }))
    expect(init?.headers).toMatchObject({ 'Content-Type': 'application/json', Authorization: 'Bearer tok', 'Idempotency-Key': 'idem' })
    expect((init?.headers as Record<string, string>)['X-Correlation-ID']).toBeTruthy()
  })
  it('returns the body when there is no data envelope, including primitives', async () => {
    stubFetch(async () => json({ id: '2' }))
    await expect(contributionRequest('/x')).resolves.toEqual({ id: '2' })
    stubFetch(async () => new Response('123'))
    await expect(contributionRequest('/x')).resolves.toBe(123)
  })
  it('parses API error payloads with message, error and fallback text', async () => {
    stubFetch(async () => json({ message: 'bad', code: 'E1', correlationId: 'corr' }, 422))
    await expect(contributionRequest('/x')).rejects.toMatchObject({
      message: 'bad', code: 'E1', correlationId: 'corr', status: 422,
    })
    stubFetch(async () => json({ error: 'boom' }, 500))
    await expect(contributionRequest('/x')).rejects.toMatchObject({
      message: 'boom', code: undefined, correlationId: undefined,
    })
    stubFetch(async () => new Response('null', { status: 500 }))
    await expect(contributionRequest('/x')).rejects.toMatchObject({ message: 'Request failed (500)' })
  })
  it('retries once after an abort and succeeds', async () => {
    let calls = 0
    const fetchMock = stubFetch(async () => {
      calls += 1
      if (calls === 1) throw new DOMException('Aborted', 'AbortError')
      return json({ data: 'ok' })
    })
    await expect(contributionRequest('/x')).resolves.toBe('ok')
    expect(fetchMock).toHaveBeenCalledTimes(2)
  })
  it('fails with REQUEST_TIMEOUT when the retry also aborts', async () => {
    stubFetch(async () => { throw new DOMException('Aborted', 'AbortError') })
    await expect(contributionRequest('/x')).rejects.toMatchObject({ code: 'REQUEST_TIMEOUT', status: 408 })
  })
  it('maps non-abort DOMExceptions and network failures to NETWORK_ERROR', async () => {
    stubFetch(async () => { throw new DOMException('late', 'TimeoutError') })
    await expect(contributionRequest('/x')).rejects.toMatchObject({ code: 'NETWORK_ERROR', status: 0 })
    stubFetch(async () => { throw new Error('boom') })
    await expect(contributionRequest('/x')).rejects.toMatchObject({ code: 'NETWORK_ERROR' })
  })
  it('aborts the first attempt on timeout and retries', async () => {
    vi.useFakeTimers()
    let calls = 0
    stubFetch((_url, init) => new Promise<Response>((resolve, reject) => {
      calls += 1
      if (calls === 1) init?.signal?.addEventListener('abort', () => reject(new DOMException('Aborted', 'AbortError')))
      else resolve(json({ data: 'late-ok' }))
    }))
    const pending = contributionRequest('/slow')
    await vi.advanceTimersByTimeAsync(15000)
    await expect(pending).resolves.toBe('late-ok')
  })
})

describe('formatMinor', () => {
  it('formats minor amounts with exactly two fraction digits', () => {
    expect(formatMinor(123456, 'USD')).toBe('USD 1,234.56')
    expect(formatMinor(5000, 'NGN')).toBe('NGN 50.00')
  })
})

describe('isMismatchHold', () => {
  it('detects hold statuses and reasons', () => {
    expect(isMismatchHold(null)).toBe(false)
    expect(isMismatchHold({ id: 'r', currency: 'NGN', status: 'HELD' })).toBe(true)
    expect(isMismatchHold({ id: 'r', currency: 'NGN', status: 'pending' })).toBe(false)
    expect(isMismatchHold({ id: 'r', currency: 'NGN', status: 'pending', holdReason: ' Review ' })).toBe(true)
    expect(isMismatchHold({ id: 'r', currency: 'NGN', status: 'pending', holdReason: null, hold_reason: '  ' })).toBe(false)
    expect(isMismatchHold({ id: 'r', currency: 'NGN', status: undefined as unknown as string, holdReason: 'x' })).toBe(true)
  })
})

describe('normalizeBankTransfer', () => {
  it('normalizes missing, snake_case, camelCase and invalid values', () => {
    expect(normalizeBankTransfer(null)).toEqual({
      id: '', accountNumber: '', bankName: '', amountMinor: undefined, amount: undefined, currency: 'NGN',
      reference: '', expiresAt: null, status: 'pending', gateway_reference: undefined, holdReason: null,
    })
    expect(normalizeBankTransfer({
      contribution_id: 'c1', virtual_account_number: '0123', bank_name: 'GTB', amount_minor: 5000,
      transfer_reference: 'REF', expires_at: '2026-01-01', hold_reason: 'review', gateway_reference: 'GW',
    })).toMatchObject({
      id: 'c1', accountNumber: '0123', bankName: 'GTB', amountMinor: 5000, currency: 'NGN',
      reference: 'REF', expiresAt: '2026-01-01', status: 'pending', holdReason: 'review', gateway_reference: 'GW',
    })
    expect(normalizeBankTransfer({
      id: 'c2', accountNumber: '9', bankName: 'UBA', amountMinor: 1, amount: 2, currency: 'USD',
      reference: 'R2', expiresAt: '2026-02-02', status: 'settled', gatewayReference: 'GW2', holdReason: 'h',
    })).toEqual({ id: 'c2', accountNumber: '9', bankName: 'UBA', amountMinor: 1, amount: 2, currency: 'USD',
      reference: 'R2', expiresAt: '2026-02-02', status: 'settled', gateway_reference: 'GW2', holdReason: 'h' })
    expect(normalizeBankTransfer({
      id: 123, account_number: '', amount_minor: NaN, amount: '3', currency: '',
      expires_at: 42, status: '', hold_reason: '', gateway_reference: '',
    })).toMatchObject({ id: '', accountNumber: '', amountMinor: undefined, amount: undefined, currency: 'NGN',
      reference: '', expiresAt: null, status: 'pending', gateway_reference: undefined, holdReason: null })
    expect(normalizeBankTransfer({ gateway_reference: 'GW' }).reference).toBe('GW')
  })
  it('reads the canonical DVA presentation and prefers nested account fields', () => {
    // Exact shape of BankTransferController.presentTransfer: the canonical
    // contribution row plus `account` (accountNumber, bankName, accountName,
    // amountMinor, currency, reference).
    const canonical = {
      id: '55', church_id: '12', category_id: '3', member_id: '9',
      amountMinor: 2500, currency: 'NGN', status: 'pending',
      gateway_reference: null, channel: 'BANK_TRANSFER', checkoutUrl: null,
      createdAt: '2026-12-10T09:30:00Z',
      account: {
        accountNumber: '0123456789', bankName: 'Wema Bank', accountName: 'Member One',
        amountMinor: 2500, currency: 'NGN', reference: 'DVA-REF-1',
      },
    }
    expect(normalizeBankTransfer(canonical)).toMatchObject({
      id: '55', accountNumber: '0123456789', bankName: 'Wema Bank', amountMinor: 2500,
      currency: 'NGN', reference: 'DVA-REF-1', status: 'pending',
    })
    // Only known account fields are authoritative: a future nested id/status
    // must not shadow the contribution row.
    expect(normalizeBankTransfer({
      ...canonical,
      account: { ...canonical.account, id: 'nested-id', status: 'issued', holdReason: 'nested-hold' },
    })).toMatchObject({ id: '55', status: 'pending', holdReason: null })
    // Nested account fields win over flat legacy fields when both are present.
    expect(normalizeBankTransfer({
      id: 'c3', accountNumber: 'flat', bankName: 'Flat Bank', amountMinor: 1, currency: 'USD', reference: 'FLAT',
      account: { accountNumber: 'nested', bankName: 'Nested Bank', amountMinor: 2, currency: 'NGN', reference: 'NESTED' },
    })).toMatchObject({ accountNumber: 'nested', bankName: 'Nested Bank', amountMinor: 2, currency: 'NGN', reference: 'NESTED' })
  })
})

describe('useInitiateBankTransfer', () => {
  it('initiates a transfer, generates a key and invalidates caches', async () => {
    vi.stubGlobal('crypto', { randomUUID: () => 'gen-key' })
    const fetchMock = stubFetch(async () => json({
      data: { id: 'bt1', account_number: '0123', bank_name: 'GTB', amount_minor: 5000, currency: 'NGN', reference: 'R1' },
    }))
    const { invalidate, wrapper } = setup()
    const { result } = renderHook(() => useInitiateBankTransfer(), { wrapper })
    let initiated: unknown
    await act(async () => {
      initiated = await result.current.mutateAsync({ categoryId: 'c1', amountMinor: 5000, currency: 'NGN', churchId: 'ch1' })
    })
    expect(initiated).toMatchObject({ id: 'bt1', accountNumber: '0123', bankName: 'GTB', status: 'pending' })
    const [, init] = fetchMock.mock.calls[0]
    expect(init?.method).toBe('POST')
    expect((init?.headers as Record<string, string>)['Idempotency-Key']).toBe('gen-key')
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['contributions'] })
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['dashboard', 'counters'] })
  })
  it('honors a provided key and accepts USD within category limits', async () => {
    const fetchMock = stubFetch(async () => json({ data: { id: 'bt2' } }))
    const { wrapper } = setup()
    const { result } = renderHook(() => useInitiateBankTransfer(), { wrapper })
    await act(async () => {
      await result.current.mutateAsync({
        categoryId: 'c1', amountMinor: 200, currency: 'USD', idempotencyKey: 'fixed',
        category: { id: 'c1', name: 'T', type: 'offering', currency: 'USD', active: true, minAmountMinor: 100, maxAmountMinor: 500 },
      })
    })
    expect((fetchMock.mock.calls[0][1]?.headers as Record<string, string>)['Idempotency-Key']).toBe('fixed')
  })
  it('rejects unsupported currencies without calling the API', async () => {
    const fetchMock = stubFetch(async () => json({}))
    const { wrapper } = setup()
    const { result } = renderHook(() => useInitiateBankTransfer(), { wrapper })
    let err: unknown
    await act(async () => {
      err = await result.current.mutateAsync({ categoryId: 'c', amountMinor: 1, currency: 'EUR' }).catch((e) => e)
    })
    expect(err).toBeInstanceOf(ApiError)
    expect(err).toMatchObject({ code: 'UNSUPPORTED_CURRENCY', status: 400 })
    expect(fetchMock).not.toHaveBeenCalled()
  })
  it('rejects amounts outside the category limits', async () => {
    stubFetch(async () => json({}))
    const { wrapper } = setup()
    const { result } = renderHook(() => useInitiateBankTransfer(), { wrapper })
    const category = { id: 'c', name: 'T', type: 'offering', currency: 'NGN', active: true, minAmountMinor: 1000, maxAmountMinor: 5000 }
    let low: unknown
    let high: unknown
    await act(async () => {
      low = await result.current.mutateAsync({ categoryId: 'c', amountMinor: 500, currency: 'NGN', category }).catch((e) => e)
    })
    await act(async () => {
      high = await result.current.mutateAsync({ categoryId: 'c', amountMinor: 6000, currency: 'NGN', category }).catch((e) => e)
    })
    expect(low).toMatchObject({ code: 'AMOUNT_OUT_OF_RANGE', message: expect.stringContaining('below the minimum') })
    expect(high).toMatchObject({ code: 'AMOUNT_OUT_OF_RANGE', message: expect.stringContaining('above the maximum') })
  })
})

describe('contribution base URL', () => {
  it('falls back from the contribution URL to the API URL and then to a relative path', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_CONTRIBUTION_API_URL', '')
    const first = await import('../hooks/useBankTransfer')
    let fetchMock = stubFetch(async () => new Response('', { status: 200 }))
    await first.contributionRequest('/env')
    expect(fetchMock.mock.calls[0][0]).toBe('http://localhost:82/env')

    vi.resetModules()
    vi.stubEnv('VITE_API_BASE_URL', '')
    const second = await import('../hooks/useBankTransfer')
    fetchMock = stubFetch(async () => new Response('', { status: 200 }))
    await second.contributionRequest('/env')
    expect(fetchMock.mock.calls[0][0]).toBe('/env')
  })
})
