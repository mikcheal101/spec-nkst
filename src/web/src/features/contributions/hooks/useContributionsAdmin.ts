import { useCallback, useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { showErrorToast } from '../../../shared/utils/swal'
import { sectionFetch } from '../api/contributionsAdminApi'
import { dayBoundISO, withPaging, type ReconciliationRow, type RecordRow } from '../logic/contributionsAdmin'

// Admin data hooks: views render state from these hooks and never call API
// adapters directly (one-way layer flow: views -> hooks -> api/logic).

interface SectionSink<T> {
  setRows: (rows: T[]) => void
  setPage: (p: number) => void
  setDenied: (v: boolean) => void
  setError: (msg: string | null) => void
  notifyError: (msg: string) => void
}

/** Apply a sectionFetch result: denial, error toast, or stored rows. */
function applySectionResult<T>(
  res: { data: unknown; error: string | null; status: number },
  p: number,
  sink: SectionSink<T>,
): void {
  if (res.error) {
    if (res.status === 403) { sink.setDenied(true); return }
    sink.setError(res.error); sink.notifyError(res.error); return
  }
  sink.setRows(Array.isArray(res.data) ? (res.data as T[]) : [])
  sink.setPage(p)
}


export interface RecordsFilters { categoryId: string; status: string; from: string; to: string }

const EMPTY_RECORDS: RecordsFilters = { categoryId: '', status: '', from: '', to: '' }

/** T042: admin records list with category/status/date filters. */
export function useRecordsSection() {
  const { t } = useTranslation()
  const [rows, setRows] = useState<RecordRow[]>([])
  const [page, setPage] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [dateError, setDateError] = useState<string | null>(null)
  const [denied, setDenied] = useState(false)
  const [f, setF] = useState(EMPTY_RECORDS)
  const load = useCallback(async (fv: RecordsFilters, p = 0) => {
    setLoading(true); setError(null); setDenied(false); setDateError(null)
    const from = dayBoundISO(fv.from, false)
    const to = dayBoundISO(fv.to, true)
    const bad = from.error ?? to.error
    if (bad) { setDateError(bad); setLoading(false); return }
    try {
      const q = new URLSearchParams()
      if (fv.categoryId.trim()) q.set('category_id', fv.categoryId.trim())
      if (fv.status) q.set('status', fv.status)
      if (from.iso) q.set('from', from.iso)
      if (to.iso) q.set('to', to.iso)
      withPaging(q, p)
      const qs = q.toString() ? `?${q}` : ''
      const res = await sectionFetch(`/admin/contributions${qs}`)
      applySectionResult<RecordRow>(res, p, { setRows, setPage, setDenied, setError, notifyError: showErrorToast })
    } catch { const m = t('common.error'); setError(m); showErrorToast(m) } finally { setLoading(false) }
  }, [t])
  useEffect(() => { void load(EMPTY_RECORDS, 0) }, [load])
  function clear() { const r = { categoryId: '', status: '', from: '', to: '' }; setF(r); void load(r, 0) }
  return { rows, page, loading, error, dateError, denied, f, setF, load, clear }
}

/** T042: per-currency settled subtotals, zero conversion display. */
export function useTotalsSection() {
  const { t } = useTranslation()
  const [totals, setTotals] = useState<Record<string, number>>({})
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [denied, setDenied] = useState(false)
  const load = useCallback(async () => {
    setLoading(true); setError(null); setDenied(false)
    try {
      const res = await sectionFetch('/admin/contributions/totals')
      if (res.error) {
        if (res.status === 403) { setDenied(true); return }
        setError(res.error); showErrorToast(res.error); return
      }
      setTotals((res.data as Record<string, number>) ?? {})
    } catch { const m = t('common.error'); setError(m); showErrorToast(m) } finally { setLoading(false) }
  }, [t])
  useEffect(() => { void load() }, [load])
  return { totals, loading, error, denied, load }
}

export interface ReviewFilters { matchResult: string; from: string; to: string }

const EMPTY_REVIEW: ReviewFilters = { matchResult: '', from: '', to: '' }

/**
 * Reconciliation review queue: gateway events whose match result needs an
 * admin decision. Reads GET /admin/reconciliations with optional filters.
 */
export function useReviewQueueSection() {
  const { t } = useTranslation()
  const [rows, setRows] = useState<ReconciliationRow[]>([])
  const [page, setPage] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [dateError, setDateError] = useState<string | null>(null)
  const [denied, setDenied] = useState(false)
  const [filters, setFilters] = useState<ReviewFilters>(EMPTY_REVIEW)

  const load = useCallback(async (fv: ReviewFilters, p = 0) => {
    setLoading(true); setError(null); setDenied(false); setDateError(null)
    const from = dayBoundISO(fv.from, false)
    const to = dayBoundISO(fv.to, true)
    const bad = from.error ?? to.error
    if (bad) { setDateError(bad); setLoading(false); return }
    try {
      const q = new URLSearchParams()
      if (fv.matchResult) q.set('match_result', fv.matchResult)
      if (from.iso) q.set('from', from.iso)
      if (to.iso) q.set('to', to.iso)
      withPaging(q, p)
      const qs = q.toString() ? `?${q}` : ''
      const res = await sectionFetch(`/admin/reconciliations${qs}`)
      applySectionResult<ReconciliationRow>(res, p, { setRows, setPage, setDenied, setError, notifyError: showErrorToast })
    } catch { const m = t('common.error'); setError(m); showErrorToast(m) } finally { setLoading(false) }
  }, [t])

  useEffect(() => { void load(EMPTY_REVIEW, 0) }, [load])

  return { rows, page, loading, error, dateError, denied, filters, setFilters, load }
}

