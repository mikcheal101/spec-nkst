import { describe, expect, it, vi } from 'vitest'
import { QueryClient } from '@tanstack/react-query'
import type { Church, PageResponse } from '../services/api'
import {
  invalidateChurchQueries,
  invalidateDashboardCounters,
  invalidateSearchQueries,
  insertCreatedChurchIntoLookup,
  prependCreatedChurch,
} from './queryInvalidation'

const PAGE_SIZE = 2
const queryKey = ['churches', 0, PAGE_SIZE, undefined, undefined] as const

function keyFor(pageSize: number) {
  return ['churches', 0, pageSize, undefined, undefined] as const
}

function church(id: number, name = `Church ${id}`): Church {
  return { id, name, address: `Address ${id}` }
}

function page(overrides: Partial<PageResponse<Church>> = {}): PageResponse<Church> {
  return {
    content: [],
    totalPages: 0,
    totalElements: 0,
    number: 0,
    size: PAGE_SIZE,
    last: false,
    first: true,
    empty: true,
    ...overrides,
  }
}

function readPage(qc: QueryClient, pageSize = PAGE_SIZE): PageResponse<Church> {
  return qc.getQueryData<PageResponse<Church>>(keyFor(pageSize)) as PageResponse<Church>
}

describe('query invalidation helpers', () => {
  it('invalidates church-family queries', () => {
    const qc = new QueryClient()
    const spy = vi.spyOn(qc, 'invalidateQueries')

    invalidateChurchQueries(qc)

    expect(spy).toHaveBeenCalledWith({ queryKey: ['churches'] })
    expect(spy).toHaveBeenCalledWith({ queryKey: ['church'] })
    expect(spy).toHaveBeenCalledWith({ queryKey: ['sub-churches'] })
  })

  it('can preserve the default page-1 query after a create', () => {
    const qc = new QueryClient()
    const spy = vi.spyOn(qc, 'invalidateQueries')

    invalidateChurchQueries(qc, { preserveDefaultPageOne: true })

    const churchCall = spy.mock.calls.find(([options]) => options?.queryKey?.[0] === 'churches')
    const predicate = churchCall?.[0]?.predicate
    expect(predicate).toBeTypeOf('function')
    expect(predicate!({ queryKey: ['churches', 0, 12, undefined, undefined] } as never)).toBe(false)
    expect(predicate!({ queryKey: ['churches', 1, 12, undefined, undefined] } as never)).toBe(true)
    expect(predicate!({ queryKey: ['churches', 0, 12, 'hope', undefined] } as never)).toBe(true)
    expect(predicate!({ queryKey: ['churches', 'all', 200] } as never)).toBe(true)
  })

  it('invalidates search queries', () => {
    const qc = new QueryClient()
    const spy = vi.spyOn(qc, 'invalidateQueries')

    invalidateSearchQueries(qc)

    expect(spy).toHaveBeenCalledWith({ queryKey: ['search'] })
  })

  it('invalidates dashboard counters', () => {
    const qc = new QueryClient()
    const spy = vi.spyOn(qc, 'invalidateQueries')

    invalidateDashboardCounters(qc)

    expect(spy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'counters'] })
  })
})

describe('prependCreatedChurch', () => {
  it('returns false when the page-1 cache entry is absent', () => {
    const qc = new QueryClient()

    expect(prependCreatedChurch(qc, church(1), PAGE_SIZE)).toBe(false)
    expect(qc.getQueryData(queryKey)).toBeUndefined()
  })

  it('prepends a new church and grows the totals', () => {
    const qc = new QueryClient()
    qc.setQueryData(queryKey, page({
      content: [church(1)],
      totalElements: 1,
      totalPages: 1,
      number: 0,
      empty: false,
    }))

    expect(prependCreatedChurch(qc, church(2), PAGE_SIZE)).toBe(true)

    const updated = readPage(qc)
    expect(updated.content.map((item) => item.id)).toEqual([2, 1])
    expect(updated.totalElements).toBe(2)
    expect(updated.totalPages).toBe(1)
    expect(updated.first).toBe(true)
    expect(updated.last).toBe(true)
    expect(updated.empty).toBe(false)
  })

  it('replaces an already-present church without changing the totals', () => {
    const qc = new QueryClient()
    qc.setQueryData(queryKey, page({
      content: [church(1, 'Old'), church(2)],
      totalElements: 5,
      totalPages: 3,
      number: 0,
      empty: false,
    }))

    expect(prependCreatedChurch(qc, church(1, 'Updated'), PAGE_SIZE)).toBe(true)

    const updated = readPage(qc)
    expect(updated.content.map((item) => item.name)).toEqual(['Updated', 'Church 2'])
    expect(updated.totalElements).toBe(5)
    expect(updated.totalPages).toBe(3)
    expect(updated.last).toBe(false)
  })

  it('keeps the existing page count when the page size is zero', () => {
    const qc = new QueryClient()
    qc.setQueryData(keyFor(0), page({
      content: [church(1)],
      totalElements: 1,
      totalPages: 1,
      number: 1,
      first: false,
      last: true,
      empty: false,
    }))

    expect(prependCreatedChurch(qc, church(2), 0)).toBe(true)

    const updated = readPage(qc, 0)
    expect(updated.content.map((item) => item.id)).toEqual([2, 1])
    expect(updated.totalPages).toBe(1)
    expect(updated.number).toBe(1)
  })
})

describe('insertCreatedChurchIntoLookup', () => {
  const lookupKey = ['churches', 'all', 200]

  it('cancels the stale read, inserts the church, and refreshes the lookup', async () => {
    const qc = new QueryClient()
    qc.setQueryData(lookupKey, page({
      content: [church(1)],
      totalElements: 200,
      totalPages: 2,
      size: 200,
      last: false,
      empty: false,
    }))
    const cancel = vi.spyOn(qc, 'cancelQueries')
    const invalidate = vi.spyOn(qc, 'invalidateQueries')

    await insertCreatedChurchIntoLookup(qc, church(2))

    expect(cancel).toHaveBeenCalledWith({ queryKey: ['churches', 'all'] })
    const updated = qc.getQueryData<PageResponse<Church>>(lookupKey)!
    expect(updated.content.map((item) => item.id)).toEqual([2, 1])
    expect(updated.totalElements).toBe(201)
    expect(updated.totalPages).toBe(2)
    expect(updated.empty).toBe(false)
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['churches', 'all'] })
  })

  it('does not duplicate a church that is already in the lookup', async () => {
    const qc = new QueryClient()
    qc.setQueryData(lookupKey, page({ content: [church(2)], totalElements: 1, totalPages: 1, size: 200, empty: false }))

    await insertCreatedChurchIntoLookup(qc, church(2))

    const updated = qc.getQueryData<PageResponse<Church>>(lookupKey)!
    expect(updated.content.map((item) => item.id)).toEqual([2])
    expect(updated.totalElements).toBe(1)
  })

  it('leaves page counts untouched when the lookup has no size', async () => {
    const qc = new QueryClient()
    qc.setQueryData(lookupKey, page({ content: [], totalElements: 0, totalPages: 0, size: 0 }))

    await insertCreatedChurchIntoLookup(qc, church(2))

    const updated = qc.getQueryData<PageResponse<Church>>(lookupKey)!
    expect(updated.content.map((item) => item.id)).toEqual([2])
    expect(updated.totalPages).toBe(0)
  })

  it('invalidates even when the lookup has not been cached yet', async () => {
    const qc = new QueryClient()
    const invalidate = vi.spyOn(qc, 'invalidateQueries')

    await insertCreatedChurchIntoLookup(qc, church(2))

    expect(qc.getQueryData(lookupKey)).toBeUndefined()
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['churches', 'all'] })
  })
})
