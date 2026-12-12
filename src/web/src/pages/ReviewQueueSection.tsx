import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { showErrorToast } from '../shared/utils/swal'
import DataTable from '../shared/components/DataTable'
import { ADMIN_PAGE_SIZE, dayBoundISO, sectionFetch, withPaging } from './contributionsAdminApi'
import { AdminPager, paginate } from './contributionsAdminPager'

interface ReconciliationRow {
  id: string
  contributionId?: string
  gatewayReference?: string
  gatewayEventId?: string
  matchResult?: string
  createdAt?: string
  updatedAt?: string
}

interface Filters { matchResult: string; from: string; to: string }

const EMPTY: Filters = { matchResult: '', from: '', to: '' }
const MATCH_RESULTS = ['MISMATCHED', 'UNMATCHED']

function when(value?: string) {
  return value ? new Date(value).toLocaleString() : ''
}

/**
 * Reconciliation review queue: gateway events whose match result needs an
 * admin decision. Reads GET /admin/reconciliations with optional filters.
 */
export function ReviewQueueSection() {
  const { t } = useTranslation()
  const [rows, setRows] = useState<ReconciliationRow[]>([])
  const [page, setPage] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [dateError, setDateError] = useState<string | null>(null)
  const [denied, setDenied] = useState(false)
  const [filters, setFilters] = useState<Filters>(EMPTY)

  const load = useCallback(async (fv: Filters, p = 0) => {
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
      if (res.error) {
        if (res.status === 403) { setDenied(true); return }
        setError(res.error); showErrorToast(res.error); return
      }
      setRows(Array.isArray(res.data) ? (res.data as ReconciliationRow[]) : [])
      setPage(p)
    } catch { const m = t('common.error'); setError(m); showErrorToast(m) } finally { setLoading(false) }
  }, [t])

  useEffect(() => { void load(EMPTY, 0) }, [load])

  function submit(e: FormEvent) { e.preventDefault(); void load(filters, 0) }

  if (denied) return <div role="alert" className="rounded-card border border-line bg-surface p-8 text-center text-sm text-ink-secondary">{t('contributions.accessDenied', 'Access denied. Reconciliation review requires a church admin role.')}</div>

  const visible = paginate(rows, page)
  return (
    <section aria-label={t('contributions.reconciliations', 'Reconciliation review')} className="space-y-4">
      <h2 className="text-lg font-semibold text-ink">{t('contributions.reconciliations', 'Reconciliation review')}</h2>
      <form onSubmit={submit} className="grid min-w-0 grid-cols-1 gap-3 sm:grid-cols-2">
        <div className="flex min-w-0 flex-col gap-1.5">
          <label htmlFor="admin-rec-match">{t('contributions.matchResult', 'Match result')}</label>
          <select id="admin-rec-match" value={filters.matchResult} onChange={(e) => setFilters({ ...filters, matchResult: e.target.value })}>
            <option value="">{t('common.all', 'All')}</option>
            {MATCH_RESULTS.map((m) => <option key={m} value={m}>{m}</option>)}
          </select>
        </div>
        <div className="flex min-w-0 flex-col gap-1.5">
          <label htmlFor="admin-rec-from">{t('contributions.from', 'From')}</label>
          <input id="admin-rec-from" className="min-w-0" type="date" value={filters.from} onChange={(e) => setFilters({ ...filters, from: e.target.value })} aria-invalid={dateError != null} />
        </div>
        <div className="flex min-w-0 flex-col gap-1.5">
          <label htmlFor="admin-rec-to">{t('contributions.to', 'To')}</label>
          <input id="admin-rec-to" className="min-w-0" type="date" value={filters.to} onChange={(e) => setFilters({ ...filters, to: e.target.value })} aria-invalid={dateError != null} />
        </div>
        {dateError && <p role="alert" className="text-sm text-danger sm:col-span-2">{dateError}</p>}
        <div className="flex items-end">
          <button type="submit" className="rounded-md bg-accent px-4 py-2 text-sm font-medium text-on-accent">{t('common.apply', 'Apply')}</button>
        </div>
      </form>
      {error && <div role="alert" className="rounded-md border border-line bg-surface p-4 text-sm text-ink-secondary">{error} <button className="ml-2 underline" onClick={() => void load(filters, page)}>Retry</button></div>}
      <DataTable
        columns={[
          { key: 'gatewayReference', header: t('contributions.reference', 'Reference') },
          { key: 'contributionId', header: t('contributions.contributionId', 'Contribution') },
          { key: 'matchResult', header: t('contributions.matchResult', 'Match result') },
          { key: 'createdAt', header: t('contributions.createdAt', 'Created'), render: (r: ReconciliationRow) => when(r.createdAt) },
          { key: 'updatedAt', header: t('contributions.updatedAt', 'Updated'), render: (r: ReconciliationRow) => when(r.updatedAt) },
        ]}
        data={visible}
        loading={loading}
        emptyMessage={t('contributions.noReconciliations', 'No reconciliations found')}
      />
      <AdminPager total={rows.length} page={page} size={ADMIN_PAGE_SIZE} onPage={(p) => void load(filters, p)} />
    </section>
  )
}
