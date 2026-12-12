import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { showErrorToast } from '../shared/utils/swal'
import DataTable from '../shared/components/DataTable'
import { ADMIN_PAGE_SIZE, dayBoundISO, sectionFetch, withPaging } from './contributionsAdminApi'
import { AdminPager, paginate } from './contributionsAdminPager'

interface RecordRow { id?: string; categoryId?: number; amountMinor?: number; currency?: string; status?: string; createdAt?: string }
function major(minor: number, currency: string) {
  return `${currency} ${(minor / 100).toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
}

/** T042: admin records list with category/status/date filters. */
export function RecordsSection() {
  const { t } = useTranslation()
  const [rows, setRows] = useState<RecordRow[]>([])
  const [page, setPage] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [dateError, setDateError] = useState<string | null>(null)
  const [denied, setDenied] = useState(false)
  const [f, setF] = useState({ categoryId: '', status: '', from: '', to: '' })
  const load = useCallback(async (fv: { categoryId: string; status: string; from: string; to: string }, p = 0) => {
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
      if (res.error) {
        if (res.status === 403) { setDenied(true); return }
        setError(res.error); showErrorToast(res.error); return
      }
      setRows(Array.isArray(res.data) ? (res.data as RecordRow[]) : [])
      setPage(p)
    } catch { const m = t('common.error'); setError(m); showErrorToast(m) } finally { setLoading(false) }
  }, [t])
  useEffect(() => { void load({ categoryId: '', status: '', from: '', to: '' }, 0) }, [load])
  function submit(e: FormEvent) { e.preventDefault(); void load(f, 0) }
  if (denied) return <div role="alert" className="rounded-card border border-line bg-surface p-8 text-center text-sm text-ink-secondary">{t('contributions.accessDenied', 'Access denied. Records require a church admin role.')}</div>
  const visible = paginate(rows, page)
  return (
    <section aria-label={t('contributions.records', 'Records')} className="space-y-4">
      <h2 className="text-lg font-semibold text-ink">{t('contributions.records', 'Records')}</h2>
      <form onSubmit={submit} className="grid min-w-0 grid-cols-1 gap-3 sm:grid-cols-2">
        <div className="flex min-w-0 flex-col gap-1.5"><label htmlFor="admin-rec-cat">{t('contributions.category', 'Category')}</label><input id="admin-rec-cat" className="min-w-0" value={f.categoryId} onChange={(e) => setF({ ...f, categoryId: e.target.value })} inputMode="numeric" placeholder="ID" /></div>
        <div className="flex min-w-0 flex-col gap-1.5"><label htmlFor="admin-rec-status">{t('contributions.status', 'Status')}</label><select id="admin-rec-status" value={f.status} onChange={(e) => setF({ ...f, status: e.target.value })}><option value="">{t('common.all', 'All')}</option>{['settled', 'pending', 'failed', 'refunded'].map((s) => <option key={s} value={s}>{s}</option>)}</select></div>
        <div className="flex min-w-0 flex-col gap-1.5"><label htmlFor="admin-rec-from">{t('contributions.from', 'From')}</label><input id="admin-rec-from" className="min-w-0" type="date" value={f.from} onChange={(e) => setF({ ...f, from: e.target.value })} aria-invalid={dateError != null} /></div>
        <div className="flex min-w-0 flex-col gap-1.5"><label htmlFor="admin-rec-to">{t('contributions.to', 'To')}</label><input id="admin-rec-to" className="min-w-0" type="date" value={f.to} onChange={(e) => setF({ ...f, to: e.target.value })} aria-invalid={dateError != null} /></div>
        {dateError && <p role="alert" className="text-sm text-danger sm:col-span-2">{dateError}</p>}
        <div className="flex flex-wrap gap-2 sm:col-span-2"><button type="submit" className="rounded-md bg-accent px-4 py-2 text-sm font-medium text-on-accent">{t('common.apply', 'Apply')}</button><button type="button" className="rounded-md border border-line-strong px-4 py-2 text-sm" onClick={() => { const r = { categoryId: '', status: '', from: '', to: '' }; setF(r); void load(r, 0) }}>{t('common.clear', 'Clear')}</button></div>
      </form>
      {error && <div role="alert" className="rounded-md border border-line bg-surface p-4 text-sm text-ink-secondary">{error} <button className="ml-2 underline" onClick={() => void load(f, page)}>Retry</button></div>}
      <DataTable columns={[{ key: 'id', header: 'ID' }, { key: 'amountMinor', header: t('contributions.amount'), render: (r: RecordRow) => (r.amountMinor != null ? major(r.amountMinor, r.currency ?? '') : '') }, { key: 'currency', header: t('contributions.currency') }, { key: 'status', header: t('contributions.status', 'Status') }, { key: 'categoryId', header: t('contributions.category', 'Category') }, { key: 'createdAt', header: t('contributions.date'), render: (r: RecordRow) => (r.createdAt ? new Date(r.createdAt).toLocaleDateString() : '') }]} data={visible as unknown as Record<string, never>[]} loading={loading} emptyMessage={t('contributions.noRecords', 'No records found')} />
      <AdminPager total={rows.length} page={page} size={ADMIN_PAGE_SIZE} onPage={(p) => void load(f, p)} />
    </section>
  )
}

/** T042: per-currency settled subtotals, zero conversion display. */
export function TotalsSection() {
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
  if (denied) return <div role="alert" className="rounded-card border border-line bg-surface p-8 text-center text-sm text-ink-secondary">{t('contributions.accessDenied', 'Access denied. Totals require a church admin role.')}</div>
  const entries = Object.entries(totals)
  return (
    <section aria-label={t('contributions.totals', 'Totals')} className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3"><h2 className="text-lg font-semibold text-ink">{t('contributions.totals', 'Totals')}</h2><button className="rounded-md border border-line-strong px-3 py-1 text-xs underline" onClick={() => void load()}>{t('common.retry', 'Refresh')}</button></div>
      {error && <div role="alert" className="rounded-md border border-line bg-surface p-4 text-sm text-ink-secondary">{error} <button className="ml-2 underline" onClick={() => void load()}>Retry</button></div>}
      <p className="text-xs text-ink-secondary">{t('contributions.totalsNote', 'Settled only. Shown per currency with no conversion.')}</p>
      <DataTable columns={[{ key: 'currency', header: t('contributions.currency') }, { key: 'total', header: t('contributions.total', 'Total'), render: (r: { currency: string; total: number }) => major(r.total, r.currency) }]} data={entries.map(([currency, total]) => ({ currency, total }))} loading={loading} emptyMessage={t('contributions.noTotals', 'No settled totals yet')} />
    </section>
  )
}
