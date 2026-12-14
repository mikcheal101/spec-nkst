import { useState, useMemo, useId } from 'react'
import {
  SearchIcon,
  XIcon,
  EditIcon,
  TrashIcon,
  UserPlusIcon,
  PagingPrevIcon,
  PagingNextIcon,
  ChevronRightIcon,
} from '../components/icons'
import type { SubChurchAdminAssignmentResponse } from '../services/api'

export interface Column<T> {
  key: string
  header: string
  render?: (item: T) => React.ReactNode
}
export interface Action<T> {
  label: string
  icon: React.ReactNode
  onClick: (item: T) => void
}
export const pageBtn = 'inline-flex h-8 min-w-8 items-center justify-center rounded-md border border-line px-2 text-xs font-semibold text-ink-secondary hover:bg-surface-muted st-page-btn'

// Collapsible card frame for each detail table.
export function CollapsibleCard({ title, count, defaultOpen = false, onAdd, cardClass = '', children }: { title: string; count: number; defaultOpen?: boolean; onAdd?: () => void; cardClass?: string; children: React.ReactNode }) {
  const [open, setOpen] = useState(defaultOpen)
  const panelId = useId()
  return (
    <section className={`card-no-ring min-w-0 max-w-full rounded-card border border-line bg-surface shadow-card cd-card ${cardClass}`}>
      <header className="flex items-center justify-between gap-3 border-b border-line px-5 py-4 cd-card-header">
        <h2 className="text-base font-semibold text-ink cd-card-title">
          <button type="button" className="flex items-center gap-2" aria-expanded={open} aria-controls={panelId} onClick={() => setOpen(!open)}>
            <ChevronRightIcon size={16} className={`text-ink-muted cd-card-chevron${open ? ' rotate-90' : ''}`} />
            {title}
            <span className="rounded-pill bg-surface-muted px-2 py-0.5 text-xs font-semibold text-ink-secondary cd-card-badge">{count}</span>
          </button>
        </h2>
        {onAdd && (
          <button type="button" className="text-xs font-semibold text-accent-strong hover:underline cd-add-btn" onClick={() => onAdd()} title={`Assign ${title}`}>
            <SearchIcon size={16} />
          </button>
        )}
      </header>
      <div className="min-w-0 p-5 cd-card-body" id={panelId}>{children}</div>
    </section>
  )
}
function SearchField({ query, onQuery, placeholder }: { query: string; onQuery: (v: string) => void; placeholder: string }) {
  return (
    <div className="relative st-search mb-4">
      <span data-testid="search-icon" className="pointer-events-none absolute left-3 top-1/2 flex -translate-y-1/2 text-ink-muted">
        <SearchIcon size={16} />
      </span>
      <input className="w-full rounded-md border border-line-strong bg-surface py-2 pl-9 pr-8 text-sm st-search-input" type="text" value={query} onChange={(e) => onQuery(e.target.value)} placeholder={placeholder} />
      {query && <button aria-label="Clear search" className="absolute right-2 top-1/2 -translate-y-1/2 text-ink-muted st-search-clear" onClick={() => onQuery('')} tabIndex={-1}><XIcon size={14} /></button>}
    </div>
  )
}
// Shared pagination footer with shared spacing for tables and modals.
export function TablePages({ total, safe, onGo, label, disabled = false, frame = '' }: { total: number; safe: number; onGo: (p: number) => void; label: string; disabled?: boolean; frame?: string }) {
  return (
    <div className={`flex flex-wrap items-center justify-between gap-3 pt-4 st-pages ${frame}`}>
      <span className="text-xs text-ink-muted">{label}</span>
      <div className="flex flex-wrap items-center gap-1">
        <button className={pageBtn} disabled={disabled || total <= 1 || safe === 0} onClick={() => onGo(safe - 1)} aria-label="Previous page"><PagingPrevIcon size={14} /></button>
        {Array.from({ length: total }, (_, i) => i)
          .filter((i) => total <= 1 || i === 0 || i === total - 1 || Math.abs(i - safe) <= 1)
          .map((i, idx, arr) => (
            <span key={i} className="contents">
              {total > 1 && idx > 0 && arr[idx - 1] !== i - 1 && <span className="px-2 text-xs text-ink-muted">…</span>}
              <button className={`${pageBtn}${i === safe ? ' border-accent bg-accent text-on-accent' : ''}`} disabled={disabled || total <= 1} onClick={() => onGo(i)}>{i + 1}</button>
            </span>
          ))}
        <button className={pageBtn} disabled={disabled || total <= 1 || safe >= total - 1} onClick={() => onGo(safe + 1)} aria-label="Next page"><PagingNextIcon size={14} /></button>
      </div>
    </div>
  )
}
function TableBody<T extends Record<string, any>>({ paged, columns, actions }: { paged: T[]; columns: Column<T>[]; actions?: Action<T>[] }) {
  if (paged.length === 0) return null
  return (
    <tbody>
      {paged.map((item, i) => (
        <tr key={String(item.id ?? item.assignmentId ?? i)}>
          {columns.map((col) => <td key={col.key} className="break-words text-left">{col.render ? col.render(item) : String(item[col.key] ?? '—')}</td>)}
          {actions && (
            <td className="w-24 text-right">
              <div className="cd-row-actions flex items-center justify-end gap-1">
                {actions.map((a) => (
                  <button key={a.label} className="inline-flex h-7 w-7 items-center justify-center rounded-md text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink" onClick={() => a.onClick(item)} title={a.label}>
                    {a.icon}
                  </button>
                ))}
              </div>
            </td>
          )}
        </tr>
      ))}
    </tbody>
  )
}
// Searchable table with shared spacing for search and pagination.
export function SearchableTable<T extends Record<string, any>>({ data, columns, searchKeys, searchPlaceholder = 'Search…', emptyMessage = 'No data', pageSize = 8, actions, scrollClass = '' }: { data: T[]; columns: Column<T>[]; searchKeys: (keyof T)[]; searchPlaceholder?: string; emptyMessage?: string; pageSize?: number; actions?: Action<T>[]; scrollClass?: string }) {
  const [query, setQuery] = useState('')
  const [page, setPage] = useState(0)
  const safeData = Array.isArray(data) ? data : []
  const filtered = useMemo(() => {
    if (!query.trim()) return safeData
    const q = query.toLowerCase()
    return safeData.filter((item) => searchKeys.some((key) => item[key] != null && String(item[key]).toLowerCase().includes(q)))
  }, [safeData, query, searchKeys])
  const totalPages = Math.max(1, Math.ceil(filtered.length / pageSize))
  const safePage = Math.min(page, totalPages - 1)
  const paged = filtered.slice(safePage * pageSize, (safePage + 1) * pageSize)
  return (
    <div className="w-full min-w-0 max-w-full border-collapse text-sm">
      <SearchField query={query} onQuery={setQuery} placeholder={searchPlaceholder} />
      <div className={`min-w-0 max-w-full overflow-x-auto ${scrollClass}`}>
        <table className="w-full table-fixed border-collapse text-sm st-grid">
          <thead>
            <tr>
              {columns.map((col) => <th key={col.key} className="sticky top-0 z-10 bg-surface text-left">{col.header}</th>)}
              {actions && <th className="sticky top-0 z-10 w-24 bg-surface text-right">Actions</th>}
            </tr>
          </thead>
          {paged.length === 0 ? (
            <tbody><tr><td colSpan={columns.length + (actions ? 1 : 0)} className="p-8 text-center text-sm text-ink-muted">{emptyMessage}</td></tr></tbody>
          ) : (
            <TableBody paged={paged} columns={columns} actions={actions} />
          )}
        </table>
      </div>
      <TablePages total={totalPages} safe={safePage} onGo={setPage} label={`${filtered.length} of ${safeData.length}`} />
    </div>
  )
}
// Admin card spans the summary content width. Its table scrolls inside a responsive wrapper at narrow widths.
const adminColumns = [
  { key: 'assigneeUserId', header: 'Assignee User ID' },
  { key: 'status', header: 'Status' },
  { key: 'scopeType', header: 'Scope', render: (a: any) => (a.scopeIncludesDescendants ? 'Sub-church + descendants' : String(a.scopeType)) },
  { key: 'createdAt', header: 'Assigned At', render: (a: any) => (a.createdAt ? new Date(a.createdAt).toLocaleString() : '—') },
]
export function AdminAssignmentsCard({ assignments, loading, onAssign, onChange, onRemove }: { assignments: SubChurchAdminAssignmentResponse[]; loading: boolean; onAssign: () => void; onChange: (a: SubChurchAdminAssignmentResponse) => void; onRemove: (a: SubChurchAdminAssignmentResponse) => void }) {
  return (
    <CollapsibleCard title="Sub-Church Administrators" count={assignments.length} cardClass="cd-admin-card w-full lg:col-span-2">
      {loading && <p role="status" className="p-8 text-center text-sm text-ink-muted">Loading...</p>}
      <div className="flex justify-end mb-3">
        <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong px-3 py-1.5 text-xs" onClick={onAssign}><UserPlusIcon size={15} /> Assign Admin</button>
      </div>
      <SearchableTable
        data={(loading ? [] : assignments) as any[]}
        columns={adminColumns as any}
        searchKeys={['assigneeUserId', 'status', 'scopeType']}
        searchPlaceholder="Search assignments…"
        emptyMessage={loading ? 'Loading...' : 'No admin assignments'}
        scrollClass="cd-admin-scroll"
        actions={[
          { label: 'Change', icon: <EditIcon size={15} />, onClick: (a: any) => onChange(a as SubChurchAdminAssignmentResponse) },
          { label: 'Remove', icon: <TrashIcon size={15} />, onClick: (a: any) => onRemove(a as SubChurchAdminAssignmentResponse) },
        ]}
      />
    </CollapsibleCard>
  )
}
