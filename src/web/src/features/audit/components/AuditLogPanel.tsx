import { useState, type FormEvent } from 'react'
import { useAuth } from '../../../context/AuthContext'
import { ActionBar } from '../../../components/ui/ActionBar'
import { Badge, type BadgeTone } from '../../../components/ui/Badge'
import { FormField } from '../../../components/ui/FormField'
import { StatusState } from '../../../components/ui/StatusState'
import { Table, type TableColumn } from '../../../components/ui/Table'
import { useAuditEvents } from '../hooks/useAuditEvents'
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

function AuditPager({ page, size, total, loading, onPage }: {
  page: number
  size: number
  total: number
  loading: boolean
  onPage: (page: number) => void
}) {
  const pages = Math.max(1, Math.ceil(total / Math.max(1, size)))
  const buttonClass = 'rounded-md border border-line-strong bg-transparent px-3 py-1.5 text-xs text-ink-secondary disabled:cursor-not-allowed disabled:opacity-55'
  return (
    <div className="flex min-w-0 max-w-full flex-wrap items-center justify-between gap-3 text-sm text-ink-secondary" aria-label="Audit pagination">
      <span>Page {page} of {pages} · {total} events</span>
      <div className="flex gap-2">
        <button type="button" className={buttonClass} onClick={() => onPage(page - 1)} disabled={loading || page <= 1}>Previous</button>
        <button type="button" className={buttonClass} onClick={() => onPage(page + 1)} disabled={loading || page >= pages}>Next</button>
      </div>
    </div>
  )
}

/**
 * Settings audit tab. Reads the auth-owned audit endpoint
 * (`GET /api/v1/audit-logs`) through the gateway. The server pages are
 * zero-based and the hook exposes one-based display pages. Paging and
 * action/actor filtering are server-side so older events stay reachable.
 * Only scalar display fields render — no raw payloads, secrets, or
 * correlation ids.
 */
export function AuditLogPanel() {
  const { hasPermission } = useAuth()
  const canRead = hasPermission(['AUDIT:READ'])
  const [draft, setDraft] = useState({ action: '', actor: '' })
  const [applied, setApplied] = useState({ action: '', actor: '' })
  const { events, total, page, size, loading, error, reload, goPage } = useAuditEvents(canRead, applied)
  if (!canRead) {
    return <StatusState title="You don't have permission to view audit logs." />
  }
  function applyFilters() {
    setApplied(draft)
    // The display page is one-based; the hook converts it to the server page.
    goPage(1)
  }
  return (
    <div className="rounded-card space-y-4 border border-line bg-surface p-4 shadow-card settings-panel">
      <AuditPanelHeader loading={loading} onRefresh={() => void reload()} />
      <AuditLogFilters draft={draft} onDraft={setDraft} onApply={applyFilters} />
      {error && <StatusState tone="error" title={error} />}
      <Table<AuditEventRow>
        caption="Audit log"
        columns={COLUMNS}
        rows={events}
        rowKey={(row) => String(row.id)}
        empty="No audit logs found"
        loading={loading}
      />
      <AuditPager page={page} size={size} total={total} loading={loading} onPage={goPage} />
    </div>
  )
}
