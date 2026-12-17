import { type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import DataTable from '../../../shared/components/DataTable'
import { useRecordsSection, useTotalsSection } from '../hooks/useContributionsAdmin'
import { ADMIN_PAGE_SIZE, formatAdminAmount, paginate, type RecordRow } from '../logic/contributionsAdmin'
import { AdminPager } from './contributionsAdminPager'

/** T042: admin records list with category/status/date filters. */
export function RecordsSection() {
  const { t } = useTranslation()
  const { rows, page, loading, error, dateError, denied, f, setF, load, clear } = useRecordsSection()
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
        <div className="flex flex-wrap gap-2 sm:col-span-2"><button type="submit" className="rounded-md bg-accent px-4 py-2 text-sm font-medium text-on-accent">{t('common.apply', 'Apply')}</button><button type="button" className="rounded-md border border-line-strong px-4 py-2 text-sm" onClick={clear}>{t('common.clear', 'Clear')}</button></div>
      </form>
      {error && <div role="alert" className="rounded-md border border-line bg-surface p-4 text-sm text-ink-secondary">{error} <button className="ml-2 underline" onClick={() => void load(f, page)}>Retry</button></div>}
      <DataTable columns={[{ key: 'id', header: 'ID' }, { key: 'amountMinor', header: t('contributions.amount'), render: (r: RecordRow) => (r.amountMinor != null ? formatAdminAmount(r.amountMinor, r.currency ?? '') : '') }, { key: 'currency', header: t('contributions.currency') }, { key: 'status', header: t('contributions.status', 'Status') }, { key: 'categoryId', header: t('contributions.category', 'Category') }, { key: 'createdAt', header: t('contributions.date'), render: (r: RecordRow) => (r.createdAt ? new Date(r.createdAt).toLocaleDateString() : '') }]} data={visible as unknown as Record<string, never>[]} loading={loading} emptyMessage={t('contributions.noRecords', 'No records found')} />
      <AdminPager total={rows.length} page={page} size={ADMIN_PAGE_SIZE} onPage={(p) => void load(f, p)} />
    </section>
  )
}

/** T042: per-currency settled subtotals, zero conversion display. */
export function TotalsSection() {
  const { t } = useTranslation()
  const { totals, loading, error, denied, load } = useTotalsSection()
  if (denied) return <div role="alert" className="rounded-card border border-line bg-surface p-8 text-center text-sm text-ink-secondary">{t('contributions.accessDenied', 'Access denied. Totals require a church admin role.')}</div>
  const entries = Object.entries(totals)
  return (
    <section aria-label={t('contributions.totals', 'Totals')} className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3"><h2 className="text-lg font-semibold text-ink">{t('contributions.totals', 'Totals')}</h2><button className="rounded-md border border-line-strong px-3 py-1 text-xs underline" onClick={() => void load()}>{t('common.retry', 'Refresh')}</button></div>
      {error && <div role="alert" className="rounded-md border border-line bg-surface p-4 text-sm text-ink-secondary">{error} <button className="ml-2 underline" onClick={() => void load()}>Retry</button></div>}
      <p className="text-xs text-ink-secondary">{t('contributions.totalsNote', 'Settled only. Shown per currency with no conversion.')}</p>
      <DataTable columns={[{ key: 'currency', header: t('contributions.currency') }, { key: 'total', header: t('contributions.total', 'Total'), render: (r: { currency: string; total: number }) => formatAdminAmount(r.total, r.currency) }]} data={entries.map(([currency, total]) => ({ currency, total }))} loading={loading} emptyMessage={t('contributions.noTotals', 'No settled totals yet')} />
    </section>
  )
}
