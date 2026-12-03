import { describe, it, expect, vi, beforeEach } from 'vitest'
import { renderHook, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { useChurches, useAllChurches, useChurchSearch, useChurch, useCreateChurch, useUpdateChurch, useDeleteChurch, useSubChurches, useChurchesAdminStatus, useSubChurchAdminAssignments, useAssignSubChurchAdmin, useChangeSubChurchAdmin, useRemoveSubChurchAdmin, normalizeChurchSearchQuery } from './useChurches'

vi.mock('../services/api', () => ({
  churchApi: {
    list: vi.fn(),
    get: vi.fn(),
    create: vi.fn(),
    update: vi.fn(),
    delete: vi.fn(),
    getSubChurches: vi.fn(),
    listAdminAssignments: vi.fn(),
    assignAdmin: vi.fn(),
    changeAdminAssignment: vi.fn(),
    removeAdminAssignment: vi.fn(),
  },
  peopleApi: {
    hasChurchAdmin: vi.fn(),
  },
}))

import { churchApi, peopleApi } from '../services/api'

function createWrapper() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return function Wrapper({ children }: { children: ReactNode }) {
    return <QueryClientProvider client={qc}>{children}</QueryClientProvider>
  }
}

beforeEach(() => { vi.clearAllMocks() })

describe('useChurches', () => {
  it('fetches paginated churches', async () => {
    vi.mocked(churchApi.list).mockResolvedValueOnce({ data: { content: [{ id: 1, name: 'Main', address: '' }], totalPages: 1, totalElements: 1, number: 0, size: 10, last: true, first: true, empty: false } })
    const { result } = renderHook(() => useChurches(0, 10), { wrapper: createWrapper() })
    await waitFor(() => expect(result.current.isLoading).toBe(false))
    expect(result.current.data?.content).toHaveLength(1)
    expect(churchApi.list).toHaveBeenCalledWith(0, 10, undefined, undefined)
  })

  it('passes search and sort params', async () => {
    vi.mocked(churchApi.list).mockResolvedValueOnce({ data: { content: [{ id: 1, name: 'Main', address: '' }], totalPages: 1, totalElements: 1, number: 0, size: 10, last: true, first: true, empty: false } })
    const { result } = renderHook(() => useChurches(0, 10, 'test', 'name,asc'), { wrapper: createWrapper() })
    await waitFor(() => expect(result.current.isLoading).toBe(false))
    expect(churchApi.list).toHaveBeenCalledWith(0, 10, 'test', 'name,asc')
  })

  it('uses placeholderData to keep previous data', async () => {
    vi.mocked(churchApi.list).mockResolvedValueOnce({ data: { content: [{ id: 1, name: 'Main', address: '' }], totalPages: 1, totalElements: 1, number: 0, size: 10, last: true, first: true, empty: false } })
    const { result } = renderHook(() => useChurches(0, 10), { wrapper: createWrapper() })
    await waitFor(() => expect(result.current.isLoading).toBe(false))
    expect(result.current.data?.content).toHaveLength(1)
  })
})

describe('useAllChurches', () => {
  it('pages through every church so the parent selector can reach beyond the first page', async () => {
    const page = (number: number, content: { id: number; name: string; address: string }[], last: boolean) => ({
      data: { content, totalPages: 3, totalElements: 5, number, size: 2, last, first: number === 0, empty: content.length === 0 },
    })
    vi.mocked(churchApi.list)
      .mockResolvedValueOnce(page(0, [{ id: 1, name: 'First', address: '' }, { id: 2, name: 'Second', address: '' }], false) as any)
      .mockResolvedValueOnce(page(1, [{ id: 3, name: 'Third', address: '' }, { id: 4, name: 'Fourth', address: '' }], false) as any)
      .mockResolvedValueOnce(page(2, [{ id: 250, name: 'Beyond page zero', address: '' }], true) as any)

    const { result } = renderHook(() => useAllChurches(2), { wrapper: createWrapper() })
    await waitFor(() => expect(result.current.data?.content).toHaveLength(5))

    expect(churchApi.list).toHaveBeenCalledWith(0, 2)
    expect(churchApi.list).toHaveBeenCalledWith(1, 2)
    expect(churchApi.list).toHaveBeenCalledWith(2, 2)
    expect(result.current.data?.content.map((c) => c.id)).toEqual([1, 2, 3, 4, 250])
    expect(result.current.data?.totalElements).toBe(5)
    expect(result.current.data?.last).toBe(true)
  })

  it('survives responses with missing pagination metadata and caps the final count', async () => {
    vi.mocked(churchApi.list).mockResolvedValueOnce({
      data: { content: [{ id: 1, name: 'One', address: '' }, { id: 2, name: 'Two', address: '' }] },
    } as any)
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => {})
    const { result } = renderHook(() => useAllChurches(2), { wrapper: createWrapper() })
    await waitFor(() => expect(result.current.isLoading).toBe(false))

    expect(churchApi.list).toHaveBeenCalledTimes(1)
    expect(result.current.data?.totalPages).toBe(1)
    expect(result.current.data?.totalElements).toBe(2)
    expect(result.current.data?.last).toBe(false)
    expect(warn).toHaveBeenCalledWith(expect.stringContaining('truncated at 1'))
    warn.mockRestore()
  })

  it('treats a short next page as the last page and stops on an empty page', async () => {
    vi.mocked(churchApi.list)
      .mockResolvedValueOnce({
        data: { content: [{ id: 1, name: 'One', address: '' }, { id: 2, name: 'Two', address: '' }], totalPages: 3, totalElements: 2, number: 0, size: 2, last: false, first: true, empty: false },
      } as any)
      .mockResolvedValueOnce({
        data: { content: [], totalPages: 3, totalElements: 2, number: 1, size: 2 } ,
      } as any)

    const { result } = renderHook(() => useAllChurches(2), { wrapper: createWrapper() })
    await waitFor(() => expect(result.current.isLoading).toBe(false))

    expect(churchApi.list).toHaveBeenCalledTimes(2)
    expect(result.current.data?.content).toHaveLength(2)
    expect(result.current.data?.last).toBe(true)
  })

  it('stops after the first page when the API reports no further pages', async () => {
    vi.mocked(churchApi.list).mockResolvedValueOnce({
      data: { content: [{ id: 1, name: 'Only', address: '' }], totalPages: 1, totalElements: 1, number: 0, size: 200, last: true, first: true, empty: false },
    } as any)
    const { result } = renderHook(() => useAllChurches(), { wrapper: createWrapper() })
    await waitFor(() => expect(result.current.isLoading).toBe(false))
    expect(churchApi.list).toHaveBeenCalledTimes(1)
    expect(churchApi.list).toHaveBeenCalledWith(0, 200)
    expect(result.current.data?.content).toHaveLength(1)
  })

  it('breaks immediately when a malformed non-last page is empty', async () => {
    vi.mocked(churchApi.list).mockResolvedValue({
      data: { content: [], totalPages: 5000, totalElements: 5000, number: 0, size: 2, last: false, first: true, empty: false },
    } as any)
    const { result } = renderHook(() => useAllChurches(2), { wrapper: createWrapper() })
    await waitFor(() => expect(result.current.isLoading).toBe(false))
    expect(churchApi.list).toHaveBeenCalledTimes(1)
    expect(churchApi.list).toHaveBeenCalledWith(0, 2)
    expect(result.current.data?.content).toEqual([])
  })

  it('never requests beyond the defensive 1000-page ceiling when totalPages is absurd', async () => {
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => {})
    vi.mocked(churchApi.list).mockImplementation(async (page: number) => ({
      data: {
        content: [{ id: page, name: `Page ${page}`, address: '' }],
        totalPages: 5000,
        totalElements: 5000,
        number: page,
        size: 1,
        last: false,
        first: page === 0,
        empty: false,
      },
    }) as any)
    const { result } = renderHook(() => useAllChurches(1), { wrapper: createWrapper() })
    await waitFor(() => expect(result.current.isLoading).toBe(false))
    expect(churchApi.list).toHaveBeenCalledTimes(1000)
    expect(churchApi.list).toHaveBeenCalledWith(999, 1)
    expect(churchApi.list).not.toHaveBeenCalledWith(1000, 1)
    expect(result.current.data?.content).toHaveLength(1000)
    expect(warn).toHaveBeenCalledWith(expect.stringContaining('truncated'))
    expect(result.current.data?.last).toBe(false)
    expect(result.current.data?.totalPages).toBe(5000)
    warn.mockRestore()
  })

  it('does not warn when the paginated lookup completes normally', async () => {
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => {})
    vi.mocked(churchApi.list)
      .mockResolvedValueOnce({
        data: { content: [{ id: 1, name: 'First', address: '' }], totalPages: 2, totalElements: 2, number: 0, size: 1, last: false, first: true, empty: false },
      } as any)
      .mockResolvedValueOnce({
        data: { content: [{ id: 2, name: 'Second', address: '' }], totalPages: 2, totalElements: 2, number: 1, size: 1, last: true, first: false, empty: false },
      } as any)
    const { result } = renderHook(() => useAllChurches(1), { wrapper: createWrapper() })
    await waitFor(() => expect(result.current.isLoading).toBe(false))
    expect(result.current.data?.content.map((c) => c.id)).toEqual([1, 2])
    expect(result.current.data?.last).toBe(true)
    expect(warn).not.toHaveBeenCalled()
    warn.mockRestore()
  })
})

describe('useChurchSearch', () => {
  function page(
    number: number,
    content: { id: number; name: string; address: string }[],
    last: boolean,
    totalElements = content.length,
    size = 20,
  ) {
    return {
      data: {
        content,
        totalElements,
        totalPages: Math.max(Math.ceil(totalElements / size), 1),
        number,
        size,
        last,
        first: number === 0,
        empty: content.length === 0,
      },
    } as any
  }

  it('loads the first page immediately with the fixed 20-item page size', async () => {
    vi.mocked(churchApi.list).mockResolvedValueOnce(page(0, [{ id: 1, name: 'Main', address: '' }], true, 1))

    const { result } = renderHook(() => useChurchSearch({ query: '', enabled: true }), { wrapper: createWrapper() })

    await waitFor(() => expect(result.current.isLoading).toBe(false))
    expect(churchApi.list).toHaveBeenCalledWith(0, 20, '', undefined)
    expect(result.current.churches.map((c) => c.id)).toEqual([1])
    expect(result.current.totalElements).toBe(1)
  })

  it('trims the query and debounces it before searching', async () => {
    vi.mocked(churchApi.list).mockResolvedValue(page(0, [{ id: 1, name: 'Grace', address: '' }], true, 1))

    const { rerender } = renderHook(
      ({ query }: { query: string }) => useChurchSearch({ query, enabled: true }),
      { wrapper: createWrapper(), initialProps: { query: '' } },
    )

    await waitFor(() => expect(churchApi.list).toHaveBeenCalledWith(0, 20, '', undefined))
    vi.mocked(churchApi.list).mockClear()

    rerender({ query: '  grace  ' })
    expect(churchApi.list).not.toHaveBeenCalledWith(0, 20, 'grace', undefined)

    await waitFor(
      () => expect(churchApi.list).toHaveBeenCalledWith(0, 20, 'grace', undefined),
      { timeout: 1500 },
    )
  })

  it('caps an overlong query at 100 characters after trimming', async () => {
    vi.mocked(churchApi.list).mockResolvedValue(page(0, [], true, 0))

    renderHook(
      () => useChurchSearch({ query: `  ${'x'.repeat(150)}  `, enabled: true }),
      { wrapper: createWrapper() },
    )

    await waitFor(() => expect(churchApi.list).toHaveBeenCalled())
    expect(churchApi.list).toHaveBeenCalledWith(0, 20, 'x'.repeat(100), undefined)
  })

  it('keeps the query while paging and never treats the first page as a cap', async () => {
    vi.mocked(churchApi.list)
      .mockResolvedValueOnce(page(0, [{ id: 1, name: 'First', address: '' }], false, 250))
      .mockResolvedValueOnce(page(1, [{ id: 2, name: 'Second', address: '' }], false, 250))
      .mockResolvedValueOnce(page(2, [{ id: 3, name: 'Third', address: '' }], true, 250))

    const { result } = renderHook(() => useChurchSearch({ query: 'church', enabled: true }), { wrapper: createWrapper() })

    await waitFor(() => expect(result.current.churches).toHaveLength(1))
    expect(result.current.hasNextPage).toBe(true)

    await result.current.fetchNextPage()
    await waitFor(() => expect(result.current.churches).toHaveLength(2))
    expect(result.current.hasNextPage).toBe(true)
    expect(churchApi.list).toHaveBeenLastCalledWith(1, 20, 'church', undefined)

    await result.current.fetchNextPage()
    await waitFor(() => expect(result.current.churches).toHaveLength(3))
    expect(result.current.hasNextPage).toBe(false)
    expect(churchApi.list).toHaveBeenLastCalledWith(2, 20, 'church', undefined)
    expect(result.current.totalElements).toBe(250)
  })

  it('exposes an empty result set without inventing total counts', async () => {
    vi.mocked(churchApi.list).mockResolvedValueOnce(page(0, [], true, 0))

    const { result } = renderHook(() => useChurchSearch({ query: 'missing', enabled: true }), { wrapper: createWrapper() })

    await waitFor(() => expect(result.current.isLoading).toBe(false))
    expect(result.current.churches).toEqual([])
    expect(result.current.totalElements).toBe(0)
    expect(result.current.hasNextPage).toBe(false)
  })

  it('surfaces a retryable error and clears it after refetch', async () => {
    vi.mocked(churchApi.list)
      .mockRejectedValueOnce(new Error('network down'))
      .mockResolvedValueOnce(page(0, [{ id: 9, name: 'Recovered', address: '' }], true, 1))

    const { result } = renderHook(() => useChurchSearch({ query: '', enabled: true }), { wrapper: createWrapper() })

    await waitFor(() => expect(result.current.isError).toBe(true))
    expect(result.current.error).toBeInstanceOf(Error)

    await result.current.refetch()
    await waitFor(() => expect(result.current.churches).toHaveLength(1))
    expect(result.current.isError).toBe(false)
    expect(result.current.churches[0].name).toBe('Recovered')
  })

  it('does not fetch while disabled', () => {
    const { result } = renderHook(() => useChurchSearch({ query: 'grace', enabled: false }), { wrapper: createWrapper() })

    expect(result.current.fetchStatus).toBe('idle')
    expect(churchApi.list).not.toHaveBeenCalled()
  })

  it('normalizes an undefined or null query to an empty string', () => {
    expect(normalizeChurchSearchQuery(undefined)).toBe('')
    expect(normalizeChurchSearchQuery(null)).toBe('')
    expect(normalizeChurchSearchQuery('  grace  ')).toBe('grace')
  })

  it('tolerates a page with no content array', async () => {
    vi.mocked(churchApi.list).mockResolvedValueOnce({
      data: { content: undefined, totalElements: 0, totalPages: 1, number: 0, size: 20 },
    } as any)

    const { result } = renderHook(() => useChurchSearch({ query: '', enabled: true }), { wrapper: createWrapper() })

    await waitFor(() => expect(result.current.isLoading).toBe(false))
    expect(result.current.churches).toEqual([])
    expect(result.current.hasNextPage).toBe(false)
  })
})

describe('useCreateChurch', () => {
  it('calls churchApi.create', async () => {
    vi.mocked(churchApi.create).mockResolvedValueOnce({ data: { id: 1, name: 'New', address: 'Addr' } })
    const { result } = renderHook(() => useCreateChurch(), { wrapper: createWrapper() })
    await waitFor(async () => { await result.current.mutateAsync({ name: 'New', address: 'Addr' }) })
    expect(churchApi.create).toHaveBeenCalledWith({ name: 'New', address: 'Addr' })
  })
})

describe('useUpdateChurch', () => {
  it('calls churchApi.update', async () => {
    vi.mocked(churchApi.update).mockResolvedValueOnce({ data: { id: 1, name: 'Updated', address: 'Addr' } })
    const { result } = renderHook(() => useUpdateChurch(), { wrapper: createWrapper() })
    await waitFor(async () => { await result.current.mutateAsync({ id: 1, data: { name: 'Updated', address: 'Addr' } }) })
    expect(churchApi.update).toHaveBeenCalledWith(1, { name: 'Updated', address: 'Addr' })
  })
})

describe('useDeleteChurch', () => {
  it('calls churchApi.delete', async () => {
    vi.mocked(churchApi.delete).mockResolvedValueOnce({ data: {} })
    const { result } = renderHook(() => useDeleteChurch(), { wrapper: createWrapper() })
    await waitFor(async () => { await result.current.mutateAsync(1) })
    expect(churchApi.delete).toHaveBeenCalledWith(1)
  })
})

describe('useChurch', () => {
  it('fetches a single church by id', async () => {
    vi.mocked(churchApi.get).mockResolvedValueOnce({ data: { id: 1, name: 'Grace', address: 'Addr' } })
    const { result } = renderHook(() => useChurch(1), { wrapper: createWrapper() })
    await waitFor(() => expect(result.current.isLoading).toBe(false))
    expect(churchApi.get).toHaveBeenCalledWith(1)
    expect(result.current.data?.name).toBe('Grace')
  })

  it('is disabled when id is null', () => {
    const { result } = renderHook(() => useChurch(null), { wrapper: createWrapper() })
    expect(result.current.fetchStatus).toBe('idle')
    expect(churchApi.get).not.toHaveBeenCalled()
  })
})

describe('useSubChurches', () => {
  it('returns array directly when result is an array', async () => {
    vi.mocked(churchApi.getSubChurches).mockResolvedValueOnce({ data: [{ id: 2, name: 'Sub', address: 'Addr' }] })
    const { result } = renderHook(() => useSubChurches(1), { wrapper: createWrapper() })
    await waitFor(() => expect(result.current.isLoading).toBe(false))
    expect(result.current.data).toHaveLength(1)
  })

  it('extracts .content from paginated result', async () => {
    vi.mocked(churchApi.getSubChurches).mockResolvedValueOnce({ data: { content: [{ id: 3, name: 'Sub2' }] } } as any)
    const { result } = renderHook(() => useSubChurches(1), { wrapper: createWrapper() })
    await waitFor(() => expect(result.current.isLoading).toBe(false))
    expect(result.current.data).toHaveLength(1)
    expect(result.current.data?.[0].name).toBe('Sub2')
  })

  it('extracts .data array from nested result', async () => {
    vi.mocked(churchApi.getSubChurches).mockResolvedValueOnce({ data: { data: [{ id: 4, name: 'Nested' }] } } as any)
    const { result } = renderHook(() => useSubChurches(1), { wrapper: createWrapper() })
    await waitFor(() => expect(result.current.isLoading).toBe(false))
    expect(result.current.data).toHaveLength(1)
  })

  it('extracts .data.content from deeply nested result', async () => {
    vi.mocked(churchApi.getSubChurches).mockResolvedValueOnce({ data: { data: { content: [{ id: 5, name: 'Deep' }] } } } as any)
    const { result } = renderHook(() => useSubChurches(1), { wrapper: createWrapper() })
    await waitFor(() => expect(result.current.isLoading).toBe(false))
    expect(result.current.data).toHaveLength(1)
  })

  it('returns empty array for unrecognized shape', async () => {
    vi.mocked(churchApi.getSubChurches).mockResolvedValueOnce({ data: null } as any)
    const { result } = renderHook(() => useSubChurches(1), { wrapper: createWrapper() })
    await waitFor(() => expect(result.current.isLoading).toBe(false))
    expect(result.current.data).toEqual([])
  })

  it('returns empty array when nested data has no content', async () => {
    vi.mocked(churchApi.getSubChurches).mockResolvedValueOnce({ data: { data: { foo: 'bar' } } } as any)
    const { result } = renderHook(() => useSubChurches(1), { wrapper: createWrapper() })
    await waitFor(() => expect(result.current.isLoading).toBe(false))
    expect(result.current.data).toEqual([])
  })

  it('is disabled when id is null', () => {
    const { result } = renderHook(() => useSubChurches(null), { wrapper: createWrapper() })
    expect(result.current.fetchStatus).toBe('idle')
  })
})

describe('useChurchesAdminStatus', () => {
  it('returns a map of admin statuses', async () => {
    vi.mocked(peopleApi.hasChurchAdmin).mockResolvedValue({ data: true } as any)
    const { result } = renderHook(() => useChurchesAdminStatus([1, 2]), { wrapper: createWrapper() })
    await waitFor(() => expect(result.current.size).toBe(2))
    expect(result.current.get(1)).toBe(true)
    expect(result.current.get(2)).toBe(true)
  })

  it('defaults hasAdmin to false when res.data is null', async () => {
    vi.mocked(peopleApi.hasChurchAdmin).mockResolvedValue({ data: null } as any)
    const { result } = renderHook(() => useChurchesAdminStatus([1]), { wrapper: createWrapper() })
    await waitFor(() => expect(result.current.size).toBe(1))
    expect(result.current.get(1)).toBe(false)
  })
})

describe('useSubChurchAdminAssignments permission gate', () => {
  it('skips the assignment fetch when the caller is not permitted to manage assignments', () => {
    const { result } = renderHook(() => useSubChurchAdminAssignments(1, false), { wrapper: createWrapper() })
    expect(result.current.fetchStatus).toBe('idle')
    expect(churchApi.listAdminAssignments).not.toHaveBeenCalled()
  })
})

describe('useSubChurchAdminAssignments fetch', () => {
  it('fetches assignments for a concrete church', async () => {
    vi.mocked(churchApi.listAdminAssignments).mockResolvedValueOnce({ data: [{ assignmentId: 1 }] } as any)
    const { result } = renderHook(() => useSubChurchAdminAssignments(1), { wrapper: createWrapper() })
    await waitFor(() => expect(result.current.isLoading).toBe(false))
    expect(churchApi.listAdminAssignments).toHaveBeenCalledWith(1)
    expect(result.current.data).toHaveLength(1)
  })

  it('stays idle when no church is selected', () => {
    const { result } = renderHook(() => useSubChurchAdminAssignments(null), { wrapper: createWrapper() })
    expect(result.current.fetchStatus).toBe('idle')
    expect(churchApi.listAdminAssignments).not.toHaveBeenCalled()
  })
})

describe('sub-church admin assignment mutations refresh hierarchy state', () => {
  function expectHierarchyInvalidated(spy: ReturnType<typeof vi.spyOn>) {
    const keys = spy.mock.calls.map((call: readonly unknown[]) => (call[0] as { queryKey?: unknown[] })?.queryKey)
    expect(keys).toContainEqual(['subchurch-admin-assignments', 1])
    expect(keys).toContainEqual(['church-admin-status'])
    expect(keys).toContainEqual(['churches'])
    expect(keys).toContainEqual(['church'])
    expect(keys).toContainEqual(['sub-churches'])
  }

  it('assign invalidates assignment and hierarchy queries', async () => {
    const spy = vi.spyOn(QueryClient.prototype, 'invalidateQueries')
    vi.mocked(churchApi.assignAdmin).mockResolvedValueOnce({ data: { assignmentId: 1 } } as any)
    const { result } = renderHook(() => useAssignSubChurchAdmin(1), { wrapper: createWrapper() })
    await result.current.mutateAsync({ assigneeUserId: 5, reason: 'test' } as any)
    expectHierarchyInvalidated(spy)
    spy.mockRestore()
  })

  it('change invalidates assignment and hierarchy queries', async () => {
    const spy = vi.spyOn(QueryClient.prototype, 'invalidateQueries')
    vi.mocked(churchApi.changeAdminAssignment).mockResolvedValueOnce({ data: { assignmentId: 1 } } as any)
    const { result } = renderHook(() => useChangeSubChurchAdmin(1), { wrapper: createWrapper() })
    await result.current.mutateAsync({ assignmentId: 1, data: { assigneeUserId: 6, reason: 'test' } } as any)
    expectHierarchyInvalidated(spy)
    spy.mockRestore()
  })

  it('remove invalidates assignment and hierarchy queries', async () => {
    const spy = vi.spyOn(QueryClient.prototype, 'invalidateQueries')
    vi.mocked(churchApi.removeAdminAssignment).mockResolvedValueOnce({ data: {} } as any)
    const { result } = renderHook(() => useRemoveSubChurchAdmin(1), { wrapper: createWrapper() })
    await result.current.mutateAsync(1)
    expectHierarchyInvalidated(spy)
    spy.mockRestore()
  })
})
