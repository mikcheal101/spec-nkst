import { useTranslation } from 'react-i18next'
import type { TFunction } from 'i18next'
import DataTable from '../../../shared/components/DataTable'
import { useAuditTrail } from '../hooks/useAuditTrail'
import type { AuditTrailEvent } from '../types'
import { AuditTrailFilters } from './AuditTrailFilters'
import { AuditTrailPager } from './AuditTrailPager'

function sectionColumns(t: TFunction) {
  return [
    { key: 'id', header: 'ID' },
    { key: 'actorId', header: t('contributions.actor', 'Actor') },
    { key: 'action', header: t('contributions.action', 'Action') },
    { key: 'entityType', header: t('contributions.entityType', 'Entity type') },
    { key: 'entityId', header: t('contributions.entityId', 'Entity ID') },
    { key: 'reasonCode', header: t('contributions.reasonCode', 'Reason') },
    {
      key: 'occurredAt',
      header: t('contributions.date'),
      render: (r: AuditTrailEvent) => (r.occurredAt ? new Date(r.occurredAt).toLocaleDateString() : ''),
    },
  ]
}

function TrailError({ message, onRetry }: { message: string; onRetry: () => void }) {
  const { t } = useTranslation()
  return (
    <div role="alert" className="rounded-md border border-line bg-surface p-4 text-sm text-ink-secondary">
      {message}{' '}
      <button className="ml-2 underline" onClick={onRetry}>
        {t('common.retry', 'Retry')}
      </button>
    </div>
  )
}

/** Admin audit trail: entity/action/date filters over the audit-events endpoint. */
export function AuditTrailSection() {
  const { t } = useTranslation()
  const trail = useAuditTrail()
  if (trail.denied) {
    return (
      <div role="alert" className="rounded-card border border-line bg-surface p-8 text-center text-sm text-ink-secondary">
        {t('contributions.accessDenied', 'Access denied. Audit trail requires a church admin role.')}
      </div>
    )
  }
  return (
    <section aria-label={t('contributions.auditTrail', 'Audit trail')} className="space-y-4">
      <h2 className="text-lg font-semibold text-ink">{t('contributions.auditTrail', 'Audit trail')}</h2>
      <AuditTrailFilters
        filters={trail.filters}
        dateError={trail.dateError}
        onChange={trail.setFilters}
        onSubmit={trail.submit}
        onClear={trail.clear}
      />
      {trail.error && <TrailError message={trail.error} onRetry={trail.retry} />}
      <DataTable
        columns={sectionColumns(t)}
        data={trail.visible as unknown as Record<string, never>[]}
        loading={trail.loading}
        emptyMessage={t('contributions.noAuditEvents', 'No audit events found')}
      />
      <AuditTrailPager total={trail.total} page={trail.page} size={trail.pageSize} onPage={trail.goPage} />
    </section>
  )
}
