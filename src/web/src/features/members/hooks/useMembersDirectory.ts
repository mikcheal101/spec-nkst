import { useEffect, useMemo, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { usePeopleList } from '../../../hooks/usePeople'
import { useChurches } from '../../../hooks/useChurches'
import { MEMBER_PAGE_SIZE } from '../types'
import { applyClientFilters, buildChurchAdminMap } from '../logic/memberUtils'

function readPageParam(params: URLSearchParams): number {
  const parsed = Number(params.get('page') ?? '0')
  return Number.isFinite(parsed) && parsed >= 0 ? parsed : 0
}

export interface MembersDirectory {
  query: string
  position: string
  genderFilter: string
  statusFilter: string
  sort: string
  page: number
  safePage: number
  totalPages: number
  totalElements: number
  isLoading: boolean
  filtered: ReturnType<typeof applyClientFilters>
  churchHasAdmin: Map<number, boolean>
  hasNoManagedScope: boolean
  hasAnyFilter: boolean
  refetch: (() => void) | undefined
  setPosition: (v: string) => void
  setGenderFilter: (v: string) => void
  setStatusFilter: (v: string) => void
  setSort: (v: string) => void
  setPage: (v: number) => void
  handleSearch: (val: string) => void
  clearFilters: () => void
}

/** URL-synced directory state: filters, paging, list query, client filters. */
export function useMembersDirectory(): MembersDirectory {
  const [searchParams, setSearchParams] = useSearchParams()
  const [query, setQuery] = useState(() => searchParams.get('q') ?? '')
  const [page, setPage] = useState(() => readPageParam(searchParams))
  const [position, setPosition] = useState(() => searchParams.get('position') ?? '')
  const [genderFilter, setGenderFilter] = useState(() => searchParams.get('gender') ?? '')
  const [statusFilter, setStatusFilter] = useState(() => searchParams.get('status') ?? '')
  const [sort, setSort] = useState(() => searchParams.get('sort') ?? '')

  useEffect(() => {
    const next = new URLSearchParams()
    if (query) next.set('q', query)
    if (page > 0) next.set('page', String(page))
    if (position) next.set('position', position)
    if (genderFilter) next.set('gender', genderFilter)
    if (statusFilter) next.set('status', statusFilter)
    if (sort) next.set('sort', sort)
    setSearchParams(next, { replace: true })
  }, [query, page, position, genderFilter, statusFilter, sort, setSearchParams])

  const { data: scopeProbe } = useChurches(0, 1)
  const hasNoManagedScope = !!scopeProbe && scopeProbe.totalElements === 0

  const { data: pageResponse, isLoading, refetch } = usePeopleList({
    search: query || undefined,
    position: position || undefined,
    sort: sort || undefined,
    baptised: statusFilter === 'Communicant' ? 'true' : statusFilter === 'Non-communicant' ? 'false' : undefined,
    page,
    size: MEMBER_PAGE_SIZE,
  })

  const serverData = pageResponse?.content ?? []
  const totalPages = pageResponse?.totalPages ?? 1
  const totalElements = pageResponse?.totalElements ?? 0

  const filtered = useMemo(
    () => applyClientFilters(serverData, genderFilter, statusFilter),
    [serverData, genderFilter, statusFilter],
  )
  const churchHasAdmin = useMemo(() => buildChurchAdminMap(serverData), [serverData])

  function handleSearch(val: string) {
    setQuery(val)
    setPage(0)
  }

  function clearFilters() {
    setPosition('')
    setGenderFilter('')
    setStatusFilter('')
    setQuery('')
    setPage(0)
  }

  const safePage = Math.min(page, totalPages - 1)
  const hasAnyFilter = !!((query || position) || genderFilter || statusFilter)

  return {
    query, position, genderFilter, statusFilter, sort, page,
    safePage, totalPages, totalElements, isLoading,
    filtered, churchHasAdmin, hasNoManagedScope, hasAnyFilter,
    refetch: refetch ? () => void refetch() : undefined,
    setPosition: (v) => { setPosition(v); setPage(0) },
    setGenderFilter,
    setStatusFilter,
    setSort: (v) => { setSort(v); setPage(0) },
    setPage,
    handleSearch,
    clearFilters,
  }
}
