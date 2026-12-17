import { useMemo, useState, type FormEvent } from 'react'
import { useAuth } from '../../../context/AuthContext'
import { ActionBar } from '../../../components/ui/ActionBar'
import { Badge, type BadgeTone } from '../../../components/ui/Badge'
import { FormField } from '../../../components/ui/FormField'
import { StatusState } from '../../../components/ui/StatusState'
import { Table, type TableColumn } from '../../../components/ui/Table'
import { filterAuditEvents, useAuditEvents } from '../hooks/useAuditEvents'
import type { AuditEventRow } from '../types'

function outcomeTone(outcome?: string): BadgeTone {
  if (outcome === 'SUCCESS') return 'success'
  if (outcome === 'DENIED') return 'warning'
  return 'danger'
}

function resourceLabel(row: AuditEventRow): string {
  if (!row.resourceType) return '—'
  return row.resourceId ? `${row.resourceType}:${row.resourceId}` : row.resourceType
}

const COLUMNS: TableColumn<AuditEventRow>[] = [
  {
    key: 'occurredAt',
    header: 'Time',
    render: (row) => (row.occurredAt ? new Date(row.occurredAt).toLocaleString() : '—'),
  },
  { key: 'actor', header: 'Actor', render: (row) => row.actorUsername ?? row.actorUserId ?? '—' },
  { key: 'action', header: 'Action', render: (row) => <code>{row.action}</code> },
  { key: 'resource', header: 'Resource', render: (row) => resourceLabel(row) },
  {
    key: 'outcome',
    header: 'Outcome',
    render: (row) => <Badge tone={outcomeTone(row.outcome)}>{row.outcome ?? '—'}</Badge>,
  },
]

function FilterField({
  label,
  value,
  placeholder,
  onChange,
}: {
  label: string
  value: string
  placeholder: string
  onChange: (value: string) => void
}) {
  return (
    <FormField label={label}>
      {(control) => (
        <input {...control} value={value} onChange={(e) => onChange(e.target.value)} placeholder={placeholder} />
      )}
    </FormField>
  )
}

function AuditLogFilters({
  draft,
  onDraft,
  onApply,
}: {
  draft: { action: string; actor: string }
  onDraft: (draft: { action: string; actor: string }) => void
  onApply: () => void
}) {
  function submit(e: FormEvent) {
    e.preventDefault()
    onApply()
  }
  return (
    <form onSubmit={submit} className="grid min-w-0 max-w-full gap-4 sm:grid-cols-2">
      <FilterField label="Action" value={draft.action} placeholder="Filter action" onChange={(action) => onDraft({ ...draft, action })} />
      <FilterField label="Actor" value={draft.actor} placeholder="Filter actor" onChange={(actor) => onDraft({ ...draft, actor })} />
      <ActionBar label="Audit filters" align="start" className="sm:col-span-2">
        <button type="submit" className="rounded-md bg-accent px-4 py-2 text-sm font-medium text-on-accent">
          Apply Filters
        </button>
      </ActionBar>
    </form>
  )
}

function AuditPanelHeader({ loading, onRefresh }: { loading: boolean; onRefresh: () => void }) {
  return (
    <div className="flex min-w-0 max-w-full flex-wrap items-center justify-between gap-3">
      <p className="text-sm text-ink-secondary">Security audit events.</p>
      <button
        type="button"
        className="rounded-md border border-line-strong bg-transparent px-3 py-1.5 text-xs text-ink-secondary"
        onClick={onRefresh}
        disabled={loading}
      >
        {loading ? 'Loading…' : 'Refresh'}
      </button>
    </div>
  )
}

/**
 * Settings audit tab. Reads the canonical ledger endpoint (`GET /api/v1/audit`)
 * through the gateway; never the auth-local alias. Only scalar display fields
 * render — no raw payloads, secrets, or correlation ids.
 */
export function AuditLogPanel() {
  const { hasPermission } = useAuth()
  const canRead =
    hasPermission(['AUDIT:READ']) ||
    hasPermission(['SETTINGS:READ']) ||
    hasPermission(['ROLES:READ']) ||
    hasPermission(['SETTINGS:VIEW'])
  const { events, loading, error, reload } = useAuditEvents(canRead)
  const [draft, setDraft] = useState({ action: '', actor: '' })
  const [applied, setApplied] = useState({ action: '', actor: '' })
  const rows = useMemo(() => filterAuditEvents(events, applied), [events, applied])
  if (!canRead) {
    return <StatusState title="You don't have permission to view audit logs." />
  }
  return (
    <div className="rounded-card space-y-4 border border-line bg-surface p-4 shadow-card settings-panel">
      <AuditPanelHeader loading={loading} onRefresh={() => void reload()} />
      <AuditLogFilters draft={draft} onDraft={setDraft} onApply={() => setApplied(draft)} />
      {error && <StatusState tone="error" title={error} />}
      <Table<AuditEventRow>
        caption="Audit log"
        columns={COLUMNS}
        rows={rows}
        rowKey={(row) => String(row.id)}
        empty="No audit logs found"
        loading={loading}
      />
    </div>
  )
}
