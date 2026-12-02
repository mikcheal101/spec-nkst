import { useEffect, useMemo, useState } from 'react'
import { keepPreviousData, useInfiniteQuery, useMutation, useQuery, useQueryClient, useQueries } from '@tanstack/react-query'
import { churchApi, peopleApi, type Church, type ChurchRequest, type PageResponse, type SubChurchAdminAssignmentRequest, type SubChurchAdminAssignmentResponse } from '../services/api'
import { unwrap } from './useApi'
import {
  invalidateChurchQueries,
  invalidateDashboardCounters,
  invalidateSearchQueries,
} from './queryInvalidation'

export function useChurches(page: number, size = 10, search?: string, sort?: string) {
  return useQuery<PageResponse<Church>>({
    queryKey: ['churches', page, size, search, sort],
    queryFn: () => unwrap(churchApi.list(page, size, search, sort)),
    placeholderData: (prev) => prev,
    refetchOnWindowFocus: true,
  })
}

/**
 * Full church lookup used by hierarchy selectors. The API is paginated, so a
 * single first-page request cannot reach parents created after the first page.
 * Pages are fetched sequentially and merged into one page-shaped result;
 * mutations already invalidate the shared `['churches']` query-key prefix.
 */
export function useAllChurches(size = 200, enabled = true) {
  return useQuery<PageResponse<Church>>({
    queryKey: ['churches', 'all', size],
    queryFn: async () => {
      const first = await unwrap(churchApi.list(0, size))
      const content = [...first.content]
      const reportedPages = Number.isFinite(first.totalPages) ? first.totalPages : 1
      const totalPages = Math.max(reportedPages, 1)
      // Defensive ceiling: a malformed `last=false` response must not loop forever.
      const maxPages = Math.min(totalPages, 1_000)
      let last = first.last ?? first.content.length < size
      if (first.content.length === 0) last = true

      for (let page = 1; page < maxPages && !last; page++) {
        const next = await unwrap(churchApi.list(page, size))
        content.push(...next.content)
        last = next.last ?? next.content.length < size
        if (next.content.length === 0) break
      }

      // Never present a capped lookup as complete: warn operators and report
      // `last: false` when the API kept claiming more pages than we fetched.
      const truncated = !last
      if (truncated) {
        console.warn(
          `[useAllChurches] Church lookup truncated at ${maxPages} of ${totalPages} reported pages ` +
          `(${content.length} churches loaded); selectors may be missing churches beyond the cap.`,
        )
      }

      return {
        ...first,
        content,
        number: 0,
        size,
        totalPages,
        totalElements: Math.max(first.totalElements ?? 0, content.length),
        last: !truncated,
        first: true,
        empty: content.length === 0,
      }
    },
    enabled,
  })
}

/** Fixed page size for the member church selector. */
export const CHURCH_SEARCH_PAGE_SIZE = 20
/** Maximum accepted query length after trimming, matching the API contract. */
export const CHURCH_SEARCH_MAX_QUERY_LENGTH = 100
/** Debounce applied to typed queries before they hit the scoped search endpoint. */
export const CHURCH_SEARCH_DEBOUNCE_MS = 300

/**
 * Trims and length-caps a raw query so the selector never sends more than the
 * API accepts. The cap counts code points rather than UTF-16 units so a query of
 * emoji is not silently cut in half.
 */
export function normalizeChurchSearchQuery(query: string | undefined | null): string {
  const trimmed = (query ?? '').trim()
  return Array.from(trimmed).slice(0, CHURCH_SEARCH_MAX_QUERY_LENGTH).join('')
}

/** Debounces the normalized query; the first render fetches immediately. */
export function useDebouncedChurchSearchQuery(query: string | undefined | null): string {
  const normalized = normalizeChurchSearchQuery(query)
  const [debounced, setDebounced] = useState(normalized)

  useEffect(() => {
    if (normalized === debounced) return
    const timer = setTimeout(() => setDebounced(normalized), CHURCH_SEARCH_DEBOUNCE_MS)
    return () => clearTimeout(timer)
  }, [normalized, debounced])

  return debounced
}

export interface ChurchSearchOptions {
  query?: string
  enabled?: boolean
  size?: number
}

/**
 * Authorization-scoped church search used by the member church selector.
 *
 * Pages are fetched incrementally with `fetchNextPage` and there is no fixed
 * item cap: `hasNextPage` stays true until the API reports the last page. The
 * debounced query is part of the cache key, so paging never loses the query and
 * the previous page set is kept while a new query is in flight.
 */
export function useChurchSearch({
  query = '',
  enabled = true,
  size = CHURCH_SEARCH_PAGE_SIZE,
}: ChurchSearchOptions = {}) {
  const search = useDebouncedChurchSearchQuery(query)

  const result = useInfiniteQuery<PageResponse<Church>>({
    queryKey: ['churches', 'search', search, size],
    queryFn: ({ pageParam }) => unwrap(churchApi.list(Number(pageParam ?? 0), size, search, undefined)),
    initialPageParam: 0,
    getNextPageParam: (lastPage, _pages, lastPageParam) => {
      const hasMore = lastPage.last === false
        || (lastPage.last !== true && (lastPage.content?.length ?? 0) >= size)
      return hasMore ? Number(lastPageParam ?? 0) + 1 : undefined
    },
    placeholderData: keepPreviousData,
    enabled,
  })

  const churches = useMemo(
    () => result.data?.pages.flatMap((page) => page.content ?? []) ?? [],
    [result.data],
  )

  return {
    ...result,
    search,
    churches,
    allPages: result.data?.pages ?? [],
    totalElements: result.data?.pages[0]?.totalElements ?? 0,
  }
}

export function useChurch(id: number | null) {
  return useQuery<Church>({
    queryKey: ['church', id],
    queryFn: () => unwrap(churchApi.get(id!)),
    enabled: id !== null,
  })
}

export function useCreateChurch() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (data: ChurchRequest) => unwrap(churchApi.create(data)),
    onSuccess: () => {
      // The page-1 cache is updated by prependCreatedChurch in the create flow,
      // so leave it alone; a refetch under the default sort could hide the card.
      invalidateChurchQueries(qc, { preserveDefaultPageOne: true })
      invalidateSearchQueries(qc)
      invalidateDashboardCounters(qc)
    },
  })
}

export function useUpdateChurch() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: ({ id, data }: { id: number; data: ChurchRequest }) => unwrap(churchApi.update(id, data)),
    onSuccess: () => {
      invalidateChurchQueries(qc)
      invalidateSearchQueries(qc)
      invalidateDashboardCounters(qc)
    },
  })
}

export function useDeleteChurch() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (id: number) => unwrap(churchApi.delete(id)),
    onSuccess: () => {
      invalidateChurchQueries(qc)
      invalidateSearchQueries(qc)
      invalidateDashboardCounters(qc)
    },
  })
}

export function useSubChurches(id: number | null) {
  return useQuery<Church[]>({
    queryKey: ['sub-churches', id],
    queryFn: async () => {
      const result = await unwrap(churchApi.getSubChurches(id!));
      if (Array.isArray(result)) {
        return result;
      }
      if (result && (result as any).content) {
        return (result as any).content;
      }
      if (result && (result as any).data) {
        const inner = (result as any).data;
        if (Array.isArray(inner)) {
          return inner;
        }
        if (inner && (inner as any).content) {
          return (inner as any).content;
        }
      }
      return [];
    },
    enabled: id !== null,
  })
}

export function useChurchesAdminStatus(churchIds: number[]) {
  const results = useQueries({
    queries: churchIds.map((id) => ({
      queryKey: ['church-admin-status', id],
      queryFn: async () => {
        const res = await peopleApi.hasChurchAdmin(id)
        return { id, hasAdmin: res.data ?? false }
      },
      staleTime: 30_000,
    })),
  })
  const map = new Map<number, boolean>()
  results.forEach((r) => {
    if (r.data) map.set(r.data.id, r.data.hasAdmin)
  })
  return map
}


export function useSubChurchAdminAssignments(churchId: number | null, enabled = true) {
  return useQuery<SubChurchAdminAssignmentResponse[]>({
    queryKey: ['subchurch-admin-assignments', churchId],
    queryFn: () => unwrap(churchApi.listAdminAssignments(churchId!)),
    enabled: enabled && churchId !== null,
  })
}

function invalidateHierarchyAfterAssignment(qc: ReturnType<typeof useQueryClient>, churchId: number) {
  qc.invalidateQueries({ queryKey: ['subchurch-admin-assignments', churchId] })
  qc.invalidateQueries({ queryKey: ['church-admin-status'] })
  invalidateChurchQueries(qc)
  invalidateSearchQueries(qc)
  invalidateDashboardCounters(qc)
}

export function useAssignSubChurchAdmin(churchId: number) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (data: SubChurchAdminAssignmentRequest) => unwrap(churchApi.assignAdmin(churchId, data)),
    onSuccess: () => invalidateHierarchyAfterAssignment(qc, churchId),
  })
}

export function useChangeSubChurchAdmin(churchId: number) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: ({ assignmentId, data }: { assignmentId: number; data: SubChurchAdminAssignmentRequest }) => unwrap(churchApi.changeAdminAssignment(churchId, assignmentId, data)),
    onSuccess: () => invalidateHierarchyAfterAssignment(qc, churchId),
  })
}

export function useRemoveSubChurchAdmin(churchId: number) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (assignmentId: number) => unwrap(churchApi.removeAdminAssignment(churchId, assignmentId)),
    onSuccess: () => invalidateHierarchyAfterAssignment(qc, churchId),
  })
}
