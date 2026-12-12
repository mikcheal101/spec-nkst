import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { showErrorToast } from '../shared/utils/swal'
import DataTable from '../shared/components/DataTable'
import { ADMIN_PAGE_SIZE, dayBoundISO, sectionFetch, withPaging } from './contributionsAdminApi'
import { AdminPager, paginate } from './contributionsAdminPager'

interface AuditEvent {
  id?: string
  actorId?: string
  action?: string
  entityType?: string
  entityId?: string
  reasonCode?: string
  occurredAt?: string
}

interface AuditFilters { entityType: string; action: string; from: string; to: string }
const EMPTY_FILTERS: AuditFilters = { entityType: '', action: '', from: '', to: '' }

/** Admin audit trail: entity/action/date filters over the audit-events endpoint. */
export function AuditTrailSection() {
  const { t } = useTranslation()
  const [rows, setRows] = useState<AuditEvent[]>([])
  const [page, setPage] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [dateError, setDateError] = useState<string | null>(null)
  const [denied, setDenied] = useState(false)
  const [f, setF] = useState<AuditFilters>(EMPTY_FILTERS)
  const load = useCallback(async (fv: AuditFilters, p = 0) => {
    setLoading(true); setError(null); setDenied(false); setDateError(null)
    const from = dayBoundISO(fv.from, false)
    const to = dayBoundISO(fv.to, true)
    const bad = from.error ?? to.error
    if (bad) { setDateError(bad); setLoading(false); return }
    try {
      const q = new URLSearchParams()
      if (fv.entityType) q.set('entity_type', fv.entityType)
      if (fv.action.trim()) q.set('action', fv.action.trim())
      if (from.iso) q.set('from', from.iso)
      if (to.iso) q.set('to', to.iso)
      withPaging(q, p)
      const qs = q.toString() ? `?${q}` : ''
      const res = await sectionFetch(`/admin/audit-events${qs}`)
      if (res.error) {
        if (res.status === 403) { setDenied(true); return }
        setError(res.error); showErrorToast(res.error); return
      }
      setRows(Array.isArray(res.data) ? (res.data as AuditEvent[]) : [])
      setPage(p)
    } catch { const m = t('common.error'); setError(m); showErrorToast(m) } finally { setLoading(false) }
  }, [t])
  useEffect(() => { void load(EMPTY_FILTERS, 0) }, [load])
  function submit(e: FormEvent) { e.preventDefault(); void load(f, 0) }
  function clear() { setF(EMPTY_FILTERS); void load(EMPTY_FILTERS, 0) }
  if (denied) return <div role="alert" className="rounded-card border border-line bg-surface p-8 text-center text-sm text-ink-secondary">{t('contributions.accessDenied', 'Access denied. Audit trail requires a church admin role.')}</div>
  const visible = paginate(rows, page)
  return (
    <section aria-label={t('contributions.auditTrail', 'Audit trail')} className="space-y-4">
      <h2 className="text-lg font-semibold text-ink">{t('contributions.auditTrail', 'Audit trail')}</h2>
      <form onSubmit={submit} className="grid min-w-0 grid-cols-1 gap-3 sm:grid-cols-2">
        <div className="flex min-w-0 flex-col gap-1.5"><label htmlFor="admin-audit-entity">{t('contributions.entityType', 'Entity type')}</label><select id="admin-audit-entity" value={f.entityType} onChange={(e) => setF({ ...f, entityType: e.target.value })}><option value="">{t('common.all', 'All')}</option><option value="CATEGORY">CATEGORY</option><option value="CONTRIBUTION">CONTRIBUTION</option></select></div>
        <div className="flex min-w-0 flex-col gap-1.5"><label htmlFor="admin-audit-action">{t('contributions.action', 'Action')}</label><input id="admin-audit-action" className="min-w-0" value={f.action} onChange={(e) => setF({ ...f, action: e.target.value })} /></div>
        <div className="flex min-w-0 flex-col gap-1.5"><label htmlFor="admin-audit-from">{t('contributions.from', 'From')}</label><input id="admin-audit-from" className="min-w-0" type="date" value={f.from} onChange={(e) => setF({ ...f, from: e.target.value })} aria-invalid={dateError != null} /></div>
        <div className="flex min-w-0 flex-col gap-1.5"><label htmlFor="admin-audit-to">{t('contributions.to', 'To')}</label><input id="admin-audit-to" className="min-w-0" type="date" value={f.to} onChange={(e) => setF({ ...f, to: e.target.value })} aria-invalid={dateError != null} /></div>
        {dateError && <p role="alert" className="text-sm text-danger sm:col-span-2">{dateError}</p>}
        <div className="flex flex-wrap gap-2 sm:col-span-2"><button type="submit" className="rounded-md bg-accent px-4 py-2 text-sm font-medium text-on-accent">{t('common.apply', 'Apply')}</button><button type="button" className="rounded-md border border-line-strong px-4 py-2 text-sm" onClick={clear}>{t('common.clear', 'Clear')}</button></div>
      </form>
      {error && <div role="alert" className="rounded-md border border-line bg-surface p-4 text-sm text-ink-secondary">{error} <button className="ml-2 underline" onClick={() => void load(f, page)}>{t('common.retry', 'Retry')}</button></div>}
      <DataTable columns={[{ key: 'id', header: 'ID' }, { key: 'actorId', header: t('contributions.actor', 'Actor') }, { key: 'action', header: t('contributions.action', 'Action') }, { key: 'entityType', header: t('contributions.entityType', 'Entity type') }, { key: 'entityId', header: t('contributions.entityId', 'Entity ID') }, { key: 'reasonCode', header: t('contributions.reasonCode', 'Reason') }, { key: 'occurredAt', header: t('contributions.date'), render: (r: AuditEvent) => (r.occurredAt ? new Date(r.occurredAt).toLocaleDateString() : '') }]} data={visible as unknown as Record<string, never>[]} loading={loading} emptyMessage={t('contributions.noAuditEvents', 'No audit events found')} />
      <AdminPager total={rows.length} page={page} size={ADMIN_PAGE_SIZE} onPage={(p) => void load(f, p)} />
    </section>
  )
}
