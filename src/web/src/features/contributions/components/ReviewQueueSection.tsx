import { type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import DataTable from '../../../shared/components/DataTable'
import { useReviewQueueSection, type ReviewFilters } from '../hooks/useContributionsAdmin'
import { ADMIN_PAGE_SIZE, formatAdminWhen, paginate, type ReconciliationRow } from '../logic/contributionsAdmin'
import { AdminPager } from './contributionsAdminPager'

const MATCH_RESULTS = ['MISMATCHED', 'UNMATCHED']

function ReviewFilterForm({ filters, setFilters, dateError, onSubmit }: {
  filters: ReviewFilters
  setFilters: (f: ReviewFilters) => void
  dateError: string | null
  onSubmit: (e: FormEvent) => void
}) {
  const { t } = useTranslation()
  return (
    <form onSubmit={onSubmit} className="grid min-w-0 grid-cols-1 gap-3 sm:grid-cols-2">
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
  )
}

/**
 * Reconciliation review queue: gateway events whose match result needs an
 * admin decision. Reads GET /admin/reconciliations with optional filters.
 */
export function ReviewQueueSection() {
  const { t } = useTranslation()
  const { rows, page, loading, error, dateError, denied, filters, setFilters, load } = useReviewQueueSection()

  function submit(e: FormEvent) { e.preventDefault(); void load(filters, 0) }

  if (denied) return <div role="alert" className="rounded-card border border-line bg-surface p-8 text-center text-sm text-ink-secondary">{t('contributions.accessDenied', 'Access denied. Reconciliation review requires a church admin role.')}</div>

  const visible = paginate(rows, page)
  return (
    <section aria-label={t('contributions.reconciliations', 'Reconciliation review')} className="space-y-4">
      <h2 className="text-lg font-semibold text-ink">{t('contributions.reconciliations', 'Reconciliation review')}</h2>
      <ReviewFilterForm filters={filters} setFilters={setFilters} dateError={dateError} onSubmit={submit} />
      {error && <div role="alert" className="rounded-md border border-line bg-surface p-4 text-sm text-ink-secondary">{error} <button className="ml-2 underline" onClick={() => void load(filters, page)}>Retry</button></div>}
      <DataTable
        columns={[
          { key: 'gatewayReference', header: t('contributions.reference', 'Reference') },
          { key: 'contributionId', header: t('contributions.contributionId', 'Contribution') },
          { key: 'matchResult', header: t('contributions.matchResult', 'Match result') },
          { key: 'createdAt', header: t('contributions.createdAt', 'Created'), render: (r: ReconciliationRow) => formatAdminWhen(r.createdAt) },
          { key: 'updatedAt', header: t('contributions.updatedAt', 'Updated'), render: (r: ReconciliationRow) => formatAdminWhen(r.updatedAt) },
        ]}
        data={visible}
        loading={loading}
        emptyMessage={t('contributions.noReconciliations', 'No reconciliations found')}
      />
      <AdminPager total={rows.length} page={page} size={ADMIN_PAGE_SIZE} onPage={(p) => void load(filters, p)} />
    </section>
  )
}
