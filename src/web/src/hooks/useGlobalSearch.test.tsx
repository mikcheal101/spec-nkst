import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { act, renderHook, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import type { ReactNode } from 'react'

vi.mock('../services/api', () => ({
  searchApi: { search: vi.fn() },
}))

import { searchApi } from '../services/api'
import type { SearchResponse } from '../services/api'
import { useDebouncedValue, useGlobalSearch } from './useGlobalSearch'

function createWrapper() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return function Wrapper({ children }: { children: ReactNode }) {
    return <QueryClientProvider client={qc}>{children}</QueryClientProvider>
  }
}

const response: SearchResponse = {
  query: 'grace',
  normalizedQuery: 'grace',
  backend: 'ELASTICSEARCH',
  degraded: false,
  tookMs: 1,
  groups: [],
}

beforeEach(() => {
  vi.mocked(searchApi.search).mockReset()
})

afterEach(() => {
  vi.useRealTimers()
})

describe('useDebouncedValue', () => {
  it('holds the previous value until the delay elapses and applies zero delay immediately', () => {
    vi.useFakeTimers()
    const { result, rerender } = renderHook(
      ({ value, delay }: { value: string; delay: number }) => useDebouncedValue(value, delay),
      { initialProps: { value: 'a', delay: 100 } },
    )

    expect(result.current).toBe('a')
    rerender({ value: 'ab', delay: 100 })
    expect(result.current).toBe('a')
    act(() => { vi.advanceTimersByTime(100) })
    expect(result.current).toBe('ab')

    const zero = renderHook(({ value }: { value: string }) => useDebouncedValue(value, 0), {
      initialProps: { value: 'x' },
    })
    zero.rerender({ value: 'xy' })
    expect(zero.result.current).toBe('xy')

    const defaulted = renderHook(() => useDebouncedValue('seed'))
    expect(defaulted.result.current).toBe('seed')
    act(() => { vi.advanceTimersByTime(250) })
    expect(defaulted.result.current).toBe('seed')
  })
})

describe('useGlobalSearch', () => {
  it('flags a single character as too short and skips optional filters', () => {
    const { result } = renderHook(() => useGlobalSearch({ q: ' a ', debounceMs: 0 }), {
      wrapper: createWrapper(),
    })

    expect(result.current.debouncedQuery).toBe('a')
    expect(result.current.tooShort).toBe(true)
    expect(result.current.enabled).toBe(false)
    expect(searchApi.search).not.toHaveBeenCalled()
  })

  it('does not flag a short input for an empty query and honours the default debounce', () => {
    vi.useFakeTimers()
    const { result } = renderHook(() => useGlobalSearch({ q: '   ' }), {
      wrapper: createWrapper(),
    })

    act(() => { vi.advanceTimersByTime(250) })
    expect(result.current.debouncedQuery).toBe('')
    expect(result.current.tooShort).toBe(false)
    expect(result.current.enabled).toBe(false)
    expect(searchApi.search).not.toHaveBeenCalled()
  })

  it('fetches results with explicit filters after debouncing', async () => {
    vi.mocked(searchApi.search).mockResolvedValueOnce({ data: response })
    const { result } = renderHook(
      () => useGlobalSearch({
        q: '  grace  ',
        types: ['CHURCH', 'MEMBER'],
        limit: 3,
        page: 2,
        includeEmpty: true,
        debounceMs: 0,
      }),
      { wrapper: createWrapper() },
    )

    expect(result.current.enabled).toBe(true)
    expect(result.current.tooShort).toBe(false)
    await waitFor(() => expect(result.current.isSuccess).toBe(true))

    expect(result.current.data).toEqual(response)
    expect(searchApi.search).toHaveBeenCalledWith({
      q: 'grace',
      types: ['CHURCH', 'MEMBER'],
      limit: 3,
      page: 2,
      includeEmpty: true,
    })
  })
})
