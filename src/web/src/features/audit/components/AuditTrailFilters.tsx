import type { FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import type { AuditTrailFilters as Filters } from '../types'

function TrailSelect({
  id,
  label,
  value,
  onChange,
}: {
  id: string
  label: string
  value: string
  onChange: (value: string) => void
}) {
  const { t } = useTranslation()
  return (
    <div className="flex min-w-0 flex-col gap-1.5">
      <label htmlFor={id}>{label}</label>
      <select id={id} value={value} onChange={(e) => onChange(e.target.value)}>
        <option value="">{t('common.all', 'All')}</option>
        <option value="CATEGORY">CATEGORY</option>
        <option value="CONTRIBUTION">CONTRIBUTION</option>
      </select>
    </div>
  )
}

function TrailInput({
  id,
  label,
  type,
  value,
  invalid,
  onChange,
}: {
  id: string
  label: string
  type?: string
  value: string
  invalid: boolean
  onChange: (value: string) => void
}) {
  return (
    <div className="flex min-w-0 flex-col gap-1.5">
      <label htmlFor={id}>{label}</label>
      <input id={id} className="min-w-0" type={type} value={value} onChange={(e) => onChange(e.target.value)} aria-invalid={invalid || undefined} />
    </div>
  )
}

function FilterActions({ onClear }: { onClear: () => void }) {
  const { t } = useTranslation()
  return (
    <div className="flex flex-wrap gap-2 sm:col-span-2">
      <button type="submit" className="rounded-md bg-accent px-4 py-2 text-sm font-medium text-on-accent">{t('common.apply', 'Apply')}</button>
      <button type="button" className="rounded-md border border-line-strong px-4 py-2 text-sm" onClick={onClear}>{t('common.clear', 'Clear')}</button>
    </div>
  )
}

export interface AuditTrailFiltersProps {
  filters: Filters
  dateError: string | null
  onChange: (filters: Filters) => void
  onSubmit: (e: FormEvent) => void
  onClear: () => void
}

/** Entity/action/date filter form for the admin audit trail. */
export function AuditTrailFilters({ filters, dateError, onChange, onSubmit, onClear }: AuditTrailFiltersProps) {
  const { t } = useTranslation()
  const set = (patch: Partial<Filters>) => onChange({ ...filters, ...patch })
  return (
    <form onSubmit={onSubmit} className="grid min-w-0 grid-cols-1 gap-3 sm:grid-cols-2">
      <TrailSelect id="admin-audit-entity" label={t('contributions.entityType', 'Entity type')} value={filters.entityType} onChange={(entityType) => set({ entityType })} />
      <TrailInput id="admin-audit-action" label={t('contributions.action', 'Action')} value={filters.action} invalid={dateError != null} onChange={(action) => set({ action })} />
      <TrailInput id="admin-audit-from" label={t('contributions.from', 'From')} type="date" value={filters.from} invalid={dateError != null} onChange={(from) => set({ from })} />
      <TrailInput id="admin-audit-to" label={t('contributions.to', 'To')} type="date" value={filters.to} invalid={dateError != null} onChange={(to) => set({ to })} />
      {dateError && <p role="alert" className="text-sm text-danger sm:col-span-2">{dateError}</p>}
      <FilterActions onClear={onClear} />
    </form>
  )
}
