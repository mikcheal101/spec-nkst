import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { showErrorToast } from '../../../shared/utils/swal'
import { ADMIN_PAGE_SIZE, paginate, requestTrailPage } from '../api/auditTrailApi'
import { EMPTY_TRAIL_FILTERS } from './trailFilters'
import type { AuditTrailEvent, AuditTrailFilters } from '../types'

interface TrailData {
  rows: AuditTrailEvent[]
  page: number
  loading: boolean
  error: string | null
  dateError: string | null
  denied: boolean
  load: (filters: AuditTrailFilters, page?: number) => void
}

/** Page fetch with denial, error toast, and date-guard states. */
function useTrailData(): TrailData {
  const { t } = useTranslation()
  const [rows, setRows] = useState<AuditTrailEvent[]>([])
  const [page, setPage] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [dateError, setDateError] = useState<string | null>(null)
  const [denied, setDenied] = useState(false)
  const load = useCallback(async (fv: AuditTrailFilters, p = 0) => {
    setLoading(true)
    setError(null)
    setDenied(false)
    setDateError(null)
    const res = await requestTrailPage(fv, p, t('common.error'))
    if (res.dateError) setDateError(res.dateError)
    else if (res.denied) setDenied(true)
    else if (res.error) {
      setError(res.error)
      showErrorToast(res.error)
    } else {
      setRows(res.rows)
      setPage(p)
    }
    setLoading(false)
  }, [t])
  return { rows, page, loading, error, dateError, denied, load }
}

export interface AuditTrailState extends TrailData {
  visible: AuditTrailEvent[]
  total: number
  pageSize: number
  filters: AuditTrailFilters
  setFilters: (filters: AuditTrailFilters) => void
  submit: (e: FormEvent) => void
  clear: () => void
  retry: () => void
  goPage: (page: number) => void
}

/**
 * Headless audit-trail read over the contributions admin audit-events
 * endpoint. Entity/action/date filters build the query; rows stay paged
 * client-side so the table never receives an unbounded array.
 */
export function useAuditTrail(): AuditTrailState {
  const data = useTrailData()
  const [filters, setFilters] = useState<AuditTrailFilters>(EMPTY_TRAIL_FILTERS)
  const initialLoad = data.load
  useEffect(() => {
    void initialLoad(EMPTY_TRAIL_FILTERS, 0)
  }, [initialLoad])
  function submit(e: FormEvent) {
    e.preventDefault()
    void data.load(filters, 0)
  }
  function clear() {
    setFilters(EMPTY_TRAIL_FILTERS)
    void data.load(EMPTY_TRAIL_FILTERS, 0)
  }
  return {
    ...data,
    visible: paginate(data.rows, data.page),
    total: data.rows.length,
    pageSize: ADMIN_PAGE_SIZE,
    filters,
    setFilters,
    submit,
    clear,
    retry: () => void data.load(filters, data.page),
    goPage: (p) => void data.load(filters, p),
  }
}
