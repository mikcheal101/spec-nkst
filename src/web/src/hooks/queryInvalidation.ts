import type { QueryClient } from '@tanstack/react-query'
import type { Church, PageResponse } from '../services/api'

/**
 * Shared cache invalidation and page-1 prepend helpers for successful mutations.
 * Failed mutations must not call any of these helpers.
 */
export function invalidateChurchQueries(
  qc: QueryClient,
  options: { preserveDefaultPageOne?: boolean } = {},
) {
  // After a create we prepend the new church into the page-1 cache. Invalidating
  // that same query would refetch it with the default sort, and a church whose
  // name sorts past the first page would silently disappear from the list even
  // though it was just created. Keep page 1 intact and refresh every other view.
  qc.invalidateQueries({
    queryKey: ['churches'],
    predicate: options.preserveDefaultPageOne
      ? (query) => !(query.queryKey[1] === 0
        && query.queryKey[3] === undefined
        && query.queryKey[4] === undefined)
      : undefined,
  })
  qc.invalidateQueries({ queryKey: ['church'] })
  qc.invalidateQueries({ queryKey: ['sub-churches'] })
}

export function invalidateSearchQueries(qc: QueryClient) {
  qc.invalidateQueries({ queryKey: ['search'] })
}

export function invalidateDashboardCounters(qc: QueryClient) {
  qc.invalidateQueries({ queryKey: ['dashboard', 'counters'] })
}

/**
 * Make a just-created church selectable in the paginated hierarchy lookup.
 *
 * The lookup pages through results sequentially. If it is still loading when the
 * create commits, a refetch joins the in-flight fetch (React Query keeps the
 * original promise while a query has no data yet) and the merged result can miss
 * the new row. Cancel the stale read, insert the created church, then refresh so
 * the next read reconciles with the server.
 */
export async function insertCreatedChurchIntoLookup(qc: QueryClient, church: Church) {
  await qc.cancelQueries({ queryKey: ['churches', 'all'] })
  qc.setQueriesData<PageResponse<Church>>({ queryKey: ['churches', 'all'] }, (existing) => {
    if (!existing || existing.content.some((item) => item.id === church.id)) return existing
    const totalElements = existing.totalElements + 1
    return {
      ...existing,
      content: [church, ...existing.content],
      totalElements,
      totalPages: existing.size > 0
        ? Math.max(1, Math.ceil(totalElements / existing.size))
        : existing.totalPages,
      empty: false,
    }
  })
  void qc.invalidateQueries({ queryKey: ['churches', 'all'] })
}

/**
 * Insert or refresh a created church in the cached page-1 list.
 *
 * @returns `false` when the page-1 cache entry is absent, so the caller can await a refetch.
 */
export function prependCreatedChurch(qc: QueryClient, church: Church, pageSize: number): boolean {
  const queryKey = ['churches', 0, pageSize, undefined, undefined]
  const existing = qc.getQueryData<PageResponse<Church>>(queryKey)
  if (!existing) return false

  const alreadyPresent = existing.content.some((item) => item.id === church.id)
  const content = alreadyPresent
    ? existing.content.map((item) => (item.id === church.id ? church : item))
    : [church, ...existing.content]
  const totalElements = alreadyPresent ? existing.totalElements : existing.totalElements + 1
  const totalPages = pageSize > 0
    ? Math.max(1, Math.ceil(totalElements / pageSize))
    : existing.totalPages

  qc.setQueryData<PageResponse<Church>>(queryKey, {
    ...existing,
    content,
    totalElements,
    totalPages,
    first: existing.number === 0,
    last: existing.number >= totalPages - 1,
    empty: content.length === 0,
  })
  return true
}
