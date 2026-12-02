import { useEffect, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { searchApi, type SearchResponse, type SearchResultType } from '../services/api'
import { unwrap } from './useApi'

export function useDebouncedValue<T>(value: T, delay = 250): T {
  const [debounced, setDebounced] = useState(value)
  useEffect(() => {
    if (delay <= 0) {
      setDebounced(value)
      return
    }
    const timer = setTimeout(() => setDebounced(value), delay)
    return () => clearTimeout(timer)
  }, [value, delay])
  return delay <= 0 ? value : debounced
}

export interface UseGlobalSearchOptions {
  q: string
  types?: SearchResultType[]
  limit?: number
  page?: number
  includeEmpty?: boolean
  debounceMs?: number
}

/** Shared search hook for suggestions (250 ms debounce) and the results page (no debounce). */
export function useGlobalSearch({
  q,
  types,
  limit = 5,
  page = 0,
  includeEmpty,
  debounceMs = 250,
}: UseGlobalSearchOptions) {
  const trimmed = q.trim()
  const debouncedQuery = useDebouncedValue(trimmed, debounceMs)
  const tooLong = Array.from(trimmed).length > 200
  const enabled = !tooLong && debouncedQuery.length >= 2
  const query = useQuery<SearchResponse>({
    queryKey: ['search', debouncedQuery, types ?? [], limit, page, includeEmpty ?? false],
    queryFn: () => unwrap(searchApi.search({ q: debouncedQuery, types, limit, page, includeEmpty })),
    enabled,
    staleTime: 0,
    retry: false,
    refetchOnWindowFocus: true,
  })

  return {
    ...query,
    debouncedQuery,
    enabled,
    tooShort: trimmed.length > 0 && trimmed.length < 2,
    isBlank: trimmed.length === 0,
    tooLong,
  }
}
