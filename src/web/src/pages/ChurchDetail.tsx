import { useState, useMemo, useCallback, useEffect, useRef, useId } from 'react'
import { useParams, useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { showSuccessToast, showErrorToast } from '../shared/utils/swal'
import { useAuth } from '../context/AuthContext'
import { useChurch, useUpdateChurch, useSubChurches, useSubChurchAdminAssignments, useAssignSubChurchAdmin, useChangeSubChurchAdmin, useRemoveSubChurchAdmin } from '../hooks/useChurches'
import { useChurchMembers } from '../hooks/usePeople'
import { unwrap } from '../hooks/useApi'
import { type PositionHolder, type Church, type Person, type SubChurchAdminAssignmentResponse, peopleApi, ChurchRequest } from '../services/api'
import { getActionableErrorMessage } from '../shared/utils/error'
import Skeleton from '../shared/components/Skeleton'
import ConfirmDialog from '../shared/components/ConfirmDialog'
import {
  SearchIcon,
  XIcon,
  CheckIcon,
  EyeIcon,
  EditIcon,
  TrashIcon,
  ShieldIcon,
  ChevronRightIcon,
  ArrowLeftIcon,
  UserPlusIcon,
  PagingPrevIcon,
  PagingNextIcon,
} from '../components/icons'

// ─── Inline SVG icons ───

// ─── Collapsible card ───

function CollapsibleCard({ title, count, defaultOpen = false, onAdd, children }: { title: string; count: number; defaultOpen?: boolean; onAdd?: () => void; children: React.ReactNode }) {
  const [open, setOpen] = useState(defaultOpen)
  const panelId = useId()
  return (
    <section className={`min-w-0 max-w-full rounded-card border border-line bg-surface shadow-card cd-card ${open ? '' : ''}`}>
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

// ─── Searchable table with actions ───

interface Column<T> {
  key: string
  header: string
  render?: (item: T) => React.ReactNode
}

interface Action<T> {
  label: string
  icon: React.ReactNode
  onClick: (item: T) => void
}

function SearchableTable<T extends Record<string, any>>({
  data,
  columns,
  searchKeys,
  searchPlaceholder = 'Search…',
  emptyMessage = 'No data',
  pageSize = 8,
  actions,
}: {
  data: T[]
  columns: Column<T>[]
  searchKeys: (keyof T)[]
  searchPlaceholder?: string
  emptyMessage?: string
  pageSize?: number
  actions?: Action<T>[]
}) {
  const [query, setQuery] = useState('')
  const [page, setPage] = useState(0)

  const safeData = Array.isArray(data) ? data : [];
  const filtered = useMemo(() => {
    if (query.trim()) {
      const q = query.toLowerCase()
      return safeData.filter((item) =>
        searchKeys.some((key) => {
          const val = item[key]
          return val != null && String(val).toLowerCase().includes(q)
        }),
      )
    }
    return safeData
  }, [safeData, query, searchKeys])

  const totalPages = Math.max(1, Math.ceil(filtered.length / pageSize))
  const safePage = Math.min(page, totalPages - 1)
  const paged = filtered.slice(safePage * pageSize, (safePage + 1) * pageSize)
  const colCount = columns.length + (actions ? 1 : 0)

  return (
    <div className="w-full min-w-0 max-w-full border-collapse text-sm">
      <div className="relative st-search">
        <SearchIcon size={16} />
        <input className="w-full rounded-md border border-line-strong bg-surface py-2 pl-3 pr-8 text-sm st-search-input" type="text" value={query} onChange={(e) => setQuery(e.target.value)} placeholder={searchPlaceholder} />
        {query && <button aria-label="Clear search" className="absolute right-2 top-1/2 -translate-y-1/2 text-ink-muted st-search-clear" onClick={() => setQuery('')} tabIndex={-1}><XIcon size={14} /></button>}
      </div>
      <div className="min-w-0 max-w-full overflow-x-auto">
        <table className="w-full table-fixed border-collapse text-sm st-grid">
          <thead>
            <tr>
              {columns.map((col) => <th key={col.key} className="sticky top-0 z-10 bg-surface text-left">{col.header}</th>)}
              {actions && <th className="sticky top-0 z-10 w-24 bg-surface text-right">Actions</th>}
            </tr>
          </thead>
          <tbody>
            {paged.length === 0 && (
              <tr><td colSpan={colCount} className="p-8 text-center text-sm text-ink-muted">{emptyMessage}</td></tr>
            )}
            {paged.map((item, i) => (
              <tr key={(item as any).id ?? (item as any).assignmentId ?? i}>
                {columns.map((col) => <td key={col.key} className="break-words text-left">{col.render ? col.render(item) : String(item[col.key] ?? '—')}</td>)}
                {actions && (
                  <td className="w-24 text-right">
                    <div className="flex items-center gap-1">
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
        </table>
      </div>
      <div className="flex flex-wrap items-center justify-between gap-3 pt-4">
        <span className="text-xs text-ink-muted">{filtered.length} of {data.length}</span>
        <div className="flex flex-wrap items-center gap-1">
          <button className="inline-flex h-8 min-w-8 items-center justify-center rounded-md border border-line px-2 text-xs font-semibold text-ink-secondary hover:bg-surface-muted st-page-btn" disabled={totalPages <= 1 || safePage === 0} onClick={() => setPage(safePage - 1)} aria-label="Previous page"><PagingPrevIcon size={14} /></button>
          {Array.from({ length: totalPages }, (_, i) => i)
            .filter((i) => totalPages <= 1 || i === 0 || i === totalPages - 1 || Math.abs(i - safePage) <= 1)
            .map((i, idx, arr) => (
              <span key={i} className="contents">
                {totalPages > 1 && idx > 0 && arr[idx - 1] !== i - 1 && <span className="px-2 text-xs text-ink-muted">…</span>}
                <button className={`inline-flex h-8 min-w-8 items-center justify-center rounded-md border border-line px-2 text-xs font-semibold text-ink-secondary hover:bg-surface-muted st-page-btn ${i === safePage ? ' border-accent bg-accent text-on-accent disabled:cursor-not-allowed disabled:opacity-55' : ''}`} disabled={totalPages <= 1} onClick={() => setPage(i)}>{i + 1}</button>
              </span>
            ))}
          <button className="inline-flex h-8 min-w-8 items-center justify-center rounded-md border border-line px-2 text-xs font-semibold text-ink-secondary hover:bg-surface-muted st-page-btn" disabled={totalPages <= 1 || safePage >= totalPages - 1} onClick={() => setPage(safePage + 1)} aria-label="Next page"><PagingNextIcon size={14} /></button>
        </div>
      </div>
    </div>
  )
}

// ─── Assign-person modal (filter + search + paginated table) ───

const PAGE_SIZE = 6

/**
 * Modal focus management: move initial focus into the dialog, keep Tab/Shift+Tab
 * contained while it is open, close on Escape and restore focus afterwards.
 */
function useModalFocus(onClose: () => void) {
  const dialogRef = useRef<HTMLDivElement>(null)
  const onCloseRef = useRef(onClose)
  onCloseRef.current = onClose

  useEffect(() => {
    const previouslyFocused = document.activeElement as HTMLElement | null
    const firstFocusable = dialogRef.current?.querySelector<HTMLElement>(
      'input:not([disabled]), button:not([disabled]), select:not([disabled]), textarea:not([disabled]), a[href], [tabindex]:not([tabindex="-1"])',
    )
    if (firstFocusable) firstFocusable.focus()
    else dialogRef.current?.focus()

    function handleKeyDown(e: KeyboardEvent) {
      if (e.key === 'Escape') {
        e.preventDefault()
        e.stopPropagation()
        onCloseRef.current()
        return
      }
      if (e.key !== 'Tab') return
      const focusable = Array.from(
        dialogRef.current?.querySelectorAll<HTMLElement>(
          'input:not([disabled]), button:not([disabled]), select:not([disabled]), textarea:not([disabled]), a[href], [tabindex]:not([tabindex="-1"])',
        ) ?? [],
      )
      if (focusable.length === 0) {
        e.preventDefault()
        dialogRef.current?.focus()
        return
      }
      const first = focusable[0]
      const last = focusable[focusable.length - 1]
      if (!dialogRef.current?.contains(document.activeElement)) {
        e.preventDefault()
        first.focus()
      } else if (e.shiftKey && document.activeElement === first) {
        e.preventDefault()
        last.focus()
      } else if (!e.shiftKey && document.activeElement === last) {
        e.preventDefault()
        first.focus()
      }
    }

    // WebKit commits focus before the Tab keydown reaches the document
    // listener; guard the focusin target so focus never leaves the modal.
    function handleFocusIn(e: FocusEvent) {
      const dialog = dialogRef.current
      if (!dialog || (e.target instanceof Node && dialog.contains(e.target))) return
      const focusable = Array.from(
        dialog.querySelectorAll<HTMLElement>(
          'input:not([disabled]), button:not([disabled]), select:not([disabled]), textarea:not([disabled]), a[href], [tabindex]:not([tabindex="-1"])',
        ),
      )
      ;(focusable[0] ?? dialog).focus()
    }

    function handleFocusOut(e: FocusEvent) {
      const dialog = dialogRef.current
      if (!dialog) return
      const next = e.relatedTarget as Node | null
      if (next && dialog.contains(next)) return
      const focusable = Array.from(
        dialog.querySelectorAll<HTMLElement>(
          'input:not([disabled]), button:not([disabled]), select:not([disabled]), textarea:not([disabled]), a[href], [tabindex]:not([tabindex="-1"])',
        ),
      )
      ;(focusable[0] ?? dialog).focus()
    }

    document.addEventListener('keydown', handleKeyDown)
    document.addEventListener('focusin', handleFocusIn)
    document.addEventListener('focusout', handleFocusOut)
    return () => {
      document.removeEventListener('keydown', handleKeyDown)
      document.removeEventListener('focusin', handleFocusIn)
      document.removeEventListener('focusout', handleFocusOut)
      previouslyFocused?.focus?.()
    }
  }, [])

  return dialogRef
}

function AssignPersonModal({
  title,
  excludeIds,
  onAssign,
  onClose,
  requireLinkedUser = false,
  toastOnAssign = true,
}: {
  title: string
  excludeIds: Set<number>
  onAssign: (person: Person) => void | Promise<void>
  onClose: () => void
  requireLinkedUser?: boolean
  toastOnAssign?: boolean
}) {
  const [filters, setFilters] = useState({ name: '', email: '', phone: '' })
  const [results, setResults] = useState<Person[]>([])
  const [searched, setSearched] = useState(false)
  const [searching, setSearching] = useState(false)
  const [assigning, setAssigning] = useState<number | null>(null)
  const [page, setPage] = useState(0)
  const [pageCount, setPageCount] = useState(1)
  const [totalElements, setTotalElements] = useState(0)
  const [activeSearch, setActiveSearch] = useState('')
  const dialogRef = useModalFocus(onClose)

  function setFilter(field: string, value: string) {
    setFilters((prev) => ({ ...prev, [field]: value }))
  }

  async function fetchPeople(nextPage: number, searchStr: string) {
    setSearching(true)
    try {
      const data = await unwrap(peopleApi.list({ search: searchStr || undefined, page: nextPage, size: PAGE_SIZE }))
      const peopleList = 'content' in data ? data.content : data
      const visiblePeople = peopleList.filter((p) => {
        const linkedUserId = Number((p as any).userId)
        const excludeKey = requireLinkedUser && Number.isFinite(linkedUserId) && linkedUserId > 0 ? linkedUserId : Number(p.id)
        return !excludeIds.has(excludeKey)
      })
      setResults(visiblePeople)
      setPage(nextPage)
      setPageCount(Math.max(1, data.totalPages ?? 1))
      // Real paged responses carry the server total; legacy fixtures without
      // totals fall back to the visible (post-exclusion) count.
      setTotalElements(data.totalElements ?? visiblePeople.length)
      setSearched(true)
    } catch (err) {
      showErrorToast(err instanceof Error ? err.message : 'Search failed')
    } finally {
      setSearching(false)
    }
  }

  async function handleSearch(e?: React.FormEvent) {
    e?.preventDefault()
    const trimmed = Object.fromEntries(
      Object.entries(filters).map(([k, v]) => [k, v.trim()]),
    ) as typeof filters
    const searchStr = [trimmed.name, trimmed.email, trimmed.phone].filter(Boolean).join(' ')
    setActiveSearch(searchStr)
    await fetchPeople(0, searchStr)
  }

  const totalPages = pageCount
  const safePage = Math.min(page, totalPages - 1)
  const paged = results

  async function goToPage(nextPage: number) {
    if (nextPage < 0 || nextPage >= totalPages || nextPage === safePage) return
    await fetchPeople(nextPage, activeSearch)
  }

  async function handleAssign(person: Person) {
    const linkedUserId = Number((person as any).userId)
    if (requireLinkedUser && (!Number.isFinite(linkedUserId) || linkedUserId <= 0)) {
      showErrorToast('Selected member has no linked user account. Link a user before assigning admin access.')
      return
    }
    setAssigning(person.id)
    try {
      await onAssign(person)
      if (toastOnAssign) showSuccessToast(`${person.firstName} ${person.lastName} assigned`)
      onClose()
    } catch (err) {
      const message = err instanceof Error ? err.message : 'Failed to assign'
      if (toastOnAssign && message !== 'ASSIGNEE_USER_LINK_REQUIRED') showErrorToast(message)
    } finally {
      setAssigning(null)
    }
  }

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/50 p-4 dialog-overlay" onClick={onClose}>
      <div className="w-full max-w-lg rounded-card border border-line bg-surface p-6 shadow-overlay max-w-3xl dialog dialog-lg" role="dialog" aria-modal="true" aria-label={`Assign ${title}`} tabIndex={-1} ref={dialogRef} onClick={(e) => e.stopPropagation()}>
        <h3>Assign {title}</h3>

        <form onSubmit={handleSearch} className="mb-4 space-y-3">
          <div className="flex flex-wrap gap-3">
            <div className="flex flex-col gap-1.5">
              <label>Name</label>
              <input type="text" value={filters.name} onChange={(e) => setFilter('name', e.target.value)} placeholder="Filter by name" />
            </div>
            <div className="flex flex-col gap-1.5">
              <label>Email</label>
              <input type="text" value={filters.email} onChange={(e) => setFilter('email', e.target.value)} placeholder="Filter by email" />
            </div>
            <div className="flex flex-col gap-1.5">
              <label>Phone</label>
              <input type="text" value={filters.phone} onChange={(e) => setFilter('phone', e.target.value)} placeholder="Filter by phone" />
            </div>
          </div>
          <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" disabled={searching}>
            {searching ? '…' : <><SearchIcon size={16} /> Search</>}
          </button>
        </form>

        <div className="min-w-0 max-w-full overflow-x-auto rounded-card border border-line bg-surface shadow-card">
          {!searched ? (
            <p className="text-xs text-ink-muted">Enter search criteria above and click Search to find people.</p>
          ) : paged.length === 0 ? (
            <table className="w-full table-fixed border-collapse text-sm st-grid">
              <thead>
                <tr>
                  <th className="text-left">Name</th>
                  <th className="text-left">Email</th>
                  <th className="text-left">Phone</th>
                  <th className="text-right w-24!" >Action</th>
                </tr>
              </thead>
              <tbody>
                <tr><td colSpan={4} className="p-8 text-center text-sm text-ink-muted">No matching people found</td></tr>
              </tbody>
            </table>
          ) : (
            <table className="w-full table-fixed border-collapse text-sm st-grid">
              <thead>
                <tr>
                  <th className="text-left">Name</th>
                  <th className="text-left">Email</th>
                  <th className="text-left">Phone</th>
                  <th className="text-right w-24!" >Action</th>
                </tr>
              </thead>
              <tbody>
                {paged.map((p) => (
                  <tr key={p.id}>
                    <td className="text-left">{p.firstName} {p.lastName}{requireLinkedUser && !((p as any).userId) ? <span className="ml-2 text-xs text-ink-muted">(no linked user)</span> : null}</td>
                    <td className="text-left">{p.email || p.emailAddress || '—'}</td>
                    <td className="text-left">{p.phoneNumber || p.tel || '—'}</td>
                    <td className="text-right">
                      <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong px-3 py-1.5 text-xs btn btn-sm" onClick={() => handleAssign(p)} disabled={assigning === p.id || (requireLinkedUser && !((p as any).userId))}>
                        {assigning === p.id ? '…' : <><UserPlusIcon size={15} /> Assign</>}
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>

        {searched && totalElements > 0 && (
          <div className="flex flex-wrap items-center justify-between gap-3 pt-4 border-t! border-line! pt-3! mt-1!" >
            <span className="text-xs text-ink-muted">{totalElements} total</span>
            <div className="flex flex-wrap items-center gap-1">
              <button className="inline-flex h-8 min-w-8 items-center justify-center rounded-md border border-line px-2 text-xs font-semibold text-ink-secondary hover:bg-surface-muted st-page-btn" disabled={searching || totalPages <= 1 || safePage === 0} onClick={() => goToPage(safePage - 1)} aria-label="Previous page"><PagingPrevIcon size={14} /></button>
              {Array.from({ length: totalPages }, (_, i) => i)
                .filter((i) => totalPages <= 1 || i === 0 || i === totalPages - 1 || Math.abs(i - safePage) <= 1)
                .map((i, idx, arr) => (
                  <span key={i} className="contents">
                    {totalPages > 1 && idx > 0 && arr[idx - 1] !== i - 1 && <span className="px-2 text-xs text-ink-muted">…</span>}
                    <button className={`inline-flex h-8 min-w-8 items-center justify-center rounded-md border border-line px-2 text-xs font-semibold text-ink-secondary hover:bg-surface-muted st-page-btn ${i === safePage ? ' border-accent bg-accent text-on-accent disabled:cursor-not-allowed disabled:opacity-55' : ''}`} disabled={searching || totalPages <= 1} onClick={() => goToPage(i)}>{i + 1}</button>
                  </span>
                ))}
              <button className="inline-flex h-8 min-w-8 items-center justify-center rounded-md border border-line px-2 text-xs font-semibold text-ink-secondary hover:bg-surface-muted st-page-btn" disabled={searching || totalPages <= 1 || safePage >= totalPages - 1} onClick={() => goToPage(safePage + 1)} aria-label="Next page"><PagingNextIcon size={14} /></button>
            </div>
          </div>
        )}

        <div className="mt-6 flex justify-end gap-2 mt-4!" >
          <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={onClose}>Cancel</button>
        </div>
      </div>
    </div>
  )
}

// ─── Edit position holder modal ───

function EditPositionModal({
  holder,
  onSave,
  onClose,
}: {
  holder: PositionHolder
  onSave: (updated: PositionHolder) => Promise<void>
  onClose: () => void
}) {
  const [name, setName] = useState(holder.name)
  const [phoneNumber, setPhoneNumber] = useState(holder.phoneNumber ?? '')
  const [email, setEmail] = useState(holder.email ?? '')
  const [saving, setSaving] = useState(false)
  const dialogRef = useModalFocus(onClose)

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    if (!name.trim()) { showErrorToast('Name is required'); return }
    setSaving(true)
    try {
      await onSave({ ...holder, name: name.trim(), phoneNumber: phoneNumber || undefined, email: email || undefined })
      showSuccessToast('Updated')
      onClose()
    } catch (err) {
      showErrorToast(err instanceof Error ? err.message : 'Failed to update')
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/50 p-4 dialog-overlay" onClick={onClose}>
      <div className="w-full max-w-lg rounded-card border border-line bg-surface p-6 shadow-overlay" role="dialog" aria-modal="true" aria-label={`Edit ${holder.name}`} tabIndex={-1} ref={dialogRef} onClick={(e) => e.stopPropagation()}>
        <h3>Edit {holder.name}</h3>
        <form onSubmit={handleSubmit} className="space-y-4">
          <div className="flex flex-col gap-1.5">
            <label>Name <span className="text-danger">*</span></label>
            <input value={name} onChange={(e) => setName(e.target.value)} />
          </div>
          <div className="flex flex-col gap-1.5">
            <label>Phone</label>
            <input type="tel" value={phoneNumber} onChange={(e) => setPhoneNumber(e.target.value)} />
          </div>
          <div className="flex flex-col gap-1.5">
            <label>Email</label>
            <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} />
          </div>
          <div className="mt-6 flex justify-end gap-2">
            <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={onClose}>Cancel</button>
            <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" disabled={saving}>
              {saving ? '…' : <><CheckIcon size={15} /> Save</>}
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}

// ─── Page ───

type PositionKey = 'pastors' | 'elders' | 'deacons'

export default function ChurchDetail() {
  const { t } = useTranslation()
  const { user, hasPermission } = useAuth()
  const { id } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const churchId = id ? Number(id) : null

  const { data: church, isLoading: churchLoading } = useChurch(churchId)
  const { data: subChurches = [] } = useSubChurches(churchId)
  const updateMut = useUpdateChurch()

  const { data: membersPage } = useChurchMembers(churchId)
  const membersList = membersPage?.content ?? []
  const churchAdmin = useMemo(() => membersList.find((m) => m.admin), [membersList])

  const [assignTarget, setAssignTarget] = useState<PositionKey | null>(null)
  const [editHolder, setEditHolder] = useState<{ holder: PositionHolder; key: PositionKey } | null>(null)
  const [showAssignAdmin, setShowAssignAdmin] = useState(false)
  const [changeTarget, setChangeTarget] = useState<SubChurchAdminAssignmentResponse | null>(null)
  const [removeTarget, setRemoveTarget] = useState<SubChurchAdminAssignmentResponse | null>(null)

  const canManageAssignments = hasPermission(['CHURCHES:UPDATE','CHURCH:UPDATE'])
  const { data: adminAssignments = [], isLoading: assignmentsLoading } = useSubChurchAdminAssignments(churchId, canManageAssignments)
  const assignAdminMut = useAssignSubChurchAdmin(churchId ?? 0)
  const changeAdminMut = useChangeSubChurchAdmin(churchId ?? 0)
  const removeAdminMut = useRemoveSubChurchAdmin(churchId ?? 0)

  const buildUpdate = useCallback(
    (overrides: Partial<ChurchRequest>) => {
      if (!church) throw new Error('No church')
      return {
        name: church.name,
        address: church.address,
        parentChurchId: church.parentChurch?.id ?? church.parentChurchId ?? null,
        pastors: church.pastors,
        elders: church.elders,
        deacons: church.deacons,
        ...overrides,
      }
    },
    [church],
  )

  async function handleAssign(key: PositionKey, person: Person) {
    if (!church) return
    const holder: PositionHolder = {
      id: Number(person.id),
      name: `${person.firstName} ${person.lastName}`.trim(),
      phoneNumber: person.tel || person.phoneNumber,
      email: person.emailAddress || person.email,
    }
    await updateMut.mutateAsync({
      id: church.id,
      data: buildUpdate({ [key]: [...(church[key] ?? []), holder] }),
    })
  }

  function getLinkedAssigneeUserId(person: Person): number | null {
    const raw = (person as any).userId
    if (raw === undefined || raw === null || raw === '') return null
    const n = Number(raw)
    return Number.isFinite(n) && n > 0 ? n : null
  }

  async function handleAssignAdmin(person: Person) {
    if (!churchId) return
    const assigneeUserId = getLinkedAssigneeUserId(person)
    if (!assigneeUserId) {
      showErrorToast('Selected member has no linked user account. Link a user before assigning admin access.')
      throw new Error('ASSIGNEE_USER_LINK_REQUIRED')
    }
    try {
      await assignAdminMut.mutateAsync({ assigneeUserId, reason: 'Assigned from ChurchDetail' })
      showSuccessToast('Administrator assigned')
      setShowAssignAdmin(false)
    } catch (err) {
      showErrorToast(getActionableErrorMessage(err, 'Failed to assign administrator'))
      throw err
    }
  }

  async function handleChangeAdmin(person: Person) {
    if (!churchId || !changeTarget) return
    const assigneeUserId = getLinkedAssigneeUserId(person)
    if (!assigneeUserId) {
      showErrorToast('Selected member has no linked user account. Link a user before assigning admin access.')
      throw new Error('ASSIGNEE_USER_LINK_REQUIRED')
    }
    try {
      await changeAdminMut.mutateAsync({ assignmentId: changeTarget.assignmentId, data: { assigneeUserId, reason: 'Reassigned from ChurchDetail' } })
      showSuccessToast('Administrator assignment updated')
      setChangeTarget(null)
    } catch (err) {
      showErrorToast(getActionableErrorMessage(err, 'Failed to change assignment'))
      throw err
    }
  }

  async function handleRemoveAdmin() {
    if (!churchId || !removeTarget) return
    try {
      await removeAdminMut.mutateAsync(removeTarget.assignmentId)
      showSuccessToast('Administrator assignment removed')
      setRemoveTarget(null)
    } catch (err) {
      showErrorToast(getActionableErrorMessage(err, 'Failed to remove assignment'))
    }
  }

  async function handleEdit(key: PositionKey, updated: PositionHolder) {
    if (!church) return
    const arr = [...(church[key] ?? [])]
    const idx = arr.findIndex((h) => h.id === updated.id)
    if (idx !== -1) arr[idx] = updated
    await updateMut.mutateAsync({
      id: church.id,
      data: buildUpdate({ [key]: arr }),
    })
  }

  async function handleRemove(key: PositionKey, holder: PositionHolder) {
    if (!window.confirm(`Remove ${holder.name} from ${key}?`)) return
    if (!church) return
    const arr = (church[key] ?? []).filter((h) => h.id !== holder.id)
    await updateMut.mutateAsync({
      id: church.id,
      data: buildUpdate({ [key]: arr }),
    })
    showSuccessToast(`${holder.name} removed`)
  }

  const positionExcludeIds = useMemo(() => {
    if (!assignTarget || !church) return new Set<number>()
    return new Set((church[assignTarget] ?? []).map((h) => h.id).filter(Boolean))
  }, [assignTarget, church])

  if (churchLoading) {
    return (
      <div className="tier-container min-w-0 max-w-full space-y-6 overflow-x-clip cd-page">
        <div className="p-6">
          <Skeleton.Card rows={2} />
          <div className="mt-6">
            <Skeleton.Table rows={4} cols={4} />
          </div>
        </div>
      </div>
    )
  }

  if (!church) {
    return (
      <div className="tier-container min-w-0 max-w-full space-y-6 overflow-x-clip cd-page">
        <div className="p-6 text-center text-sm text-ink-muted cd-empty">
          <h1>{t('churches.notFound')}</h1>
          <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={() => navigate('/churches')}>
            <ArrowLeftIcon size={14} /> {t('common.back')}
          </button>
        </div>
      </div>
    )
  }

  const c = church

  function parentName(): string {
    if (c.parentChurch) return c.parentChurch.name
    if (c.parentChurchId) return `#${c.parentChurchId}`
    return '—'
  }

  const positionPerms: Record<PositionKey, string> = {
    pastors: 'can_read_pastor',
    elders: 'can_read_elders',
    deacons: 'can_read_deacons',
  }

  const visiblePositions = (['pastors', 'elders', 'deacons'] as const).filter(
    (key) => user?.permissions?.includes(positionPerms[key]),
  )

  function renderActions(key: PositionKey): Action<PositionHolder>[] {
    return [
      {
        label: 'Edit',
        icon: <EditIcon size={15} />,
        onClick: (holder) => setEditHolder({ holder, key }),
      },
      {
        label: 'Remove',
        icon: <TrashIcon size={15} />,
        onClick: (holder) => handleRemove(key, holder),
      },
    ]
  }

  const nameCol: Column<PositionHolder> = { key: 'name', header: 'Name' }
  const phoneCol: Column<PositionHolder> = { key: 'phoneNumber', header: 'Phone' }
  const emailCol: Column<PositionHolder> = { key: 'email', header: 'Email' }

  const childChurchCols: Column<Church>[] = [
    { key: 'id', header: '#' },
    { key: 'name', header: 'Name' },
    { key: 'address', header: 'Address' },
  ]

  const childChurchActions: Action<Church>[] = [
    {
      label: 'View',
      icon: <EyeIcon size={16} />,
      onClick: (church) => navigate(`/churches/${church.id}`),
    },
  ]

  return (
    <div className="tier-container min-w-0 max-w-full space-y-6 overflow-x-clip cd-page">
      <nav aria-label="Breadcrumb" className="flex min-w-0 max-w-full flex-wrap items-center gap-2 text-xs text-ink-muted cd-breadcrumb">
        <button className="text-info hover:underline cd-breadcrumb-link" onClick={() => navigate('/churches')}>
          <ArrowLeftIcon size={14} /> Churches
        </button>
        <span className="text-line-strong cd-breadcrumb-sep">/</span>
        <span className="font-medium text-ink cd-breadcrumb-current">{c.name}</span>
      </nav>

      <div className="min-w-0 max-w-full rounded-card border border-line bg-surface p-6 shadow-card cd-hero">
        <div className="flex flex-wrap items-start justify-between gap-4 cd-hero-top">
          <h1 className="text-xl font-semibold text-ink cd-hero-title">{c.name}</h1>
          <span className="inline-flex items-center rounded-pill bg-info-surface px-2.5 py-0.5 text-xs font-semibold text-info cd-hero-badge">#{c.id}</span>
          {churchAdmin && (
            <span className="inline-flex items-center rounded-pill bg-warning-surface px-2.5 py-0.5 text-xs font-semibold text-warning cd-hero-admin-badge">
              <ShieldIcon filled size={11} />
              Admin: {churchAdmin.firstName} {churchAdmin.lastName}
            </span>
          )}
        </div>
        <p className="text-sm text-ink-secondary cd-hero-address">{c.address}</p>
        <div className="mt-4 grid min-w-0 max-w-full gap-3 sm:grid-cols-2 lg:grid-cols-4 cd-hero-meta">
          <div className="flex flex-col gap-1 rounded-md bg-surface-muted px-3 py-2 cd-hero-meta-item">
            <span className="text-label font-semibold uppercase tracking-wide text-ink-muted cd-hero-meta-label">Parent Church</span>
            <span className="text-sm font-medium text-ink cd-hero-meta-value">{parentName()}</span>
          </div>
          <div className="flex flex-col gap-1 rounded-md bg-surface-muted px-3 py-2 cd-hero-meta-item">
            <span className="text-label font-semibold uppercase tracking-wide text-ink-muted cd-hero-meta-label">Members</span>
            <span className="text-sm font-medium text-ink cd-hero-meta-value">{membersList.length}</span>
          </div>
          <div className="flex flex-col gap-1 rounded-md bg-surface-muted px-3 py-2 cd-hero-meta-item">
            <span className="text-label font-semibold uppercase tracking-wide text-ink-muted cd-hero-meta-label">Sub Churches</span>
            <span className="text-sm font-medium text-ink cd-hero-meta-value">{subChurches.length}</span>
          </div>
        </div>
      </div>

      <div className="grid min-w-0 max-w-full gap-4 lg:grid-cols-2 cd-tables">
        {visiblePositions.map((key) => (
          <CollapsibleCard key={key} title={key.charAt(0).toUpperCase() + key.slice(1)} count={c[key]?.length ?? 0} onAdd={() => setAssignTarget(key)}>
            <SearchableTable
              data={c[key] ?? []}
              columns={[nameCol, phoneCol, emailCol]}
              searchKeys={['name', 'phoneNumber', 'email']}
              searchPlaceholder={`Search ${key}…`}
              emptyMessage={`No ${key.slice(0, -1)} assigned`}
              actions={renderActions(key)}
            />
          </CollapsibleCard>
        ))}

        {user?.permissions?.includes('can_read_church') && (
        <CollapsibleCard title="Sub Churches" count={subChurches.length}>
          <SearchableTable
            data={subChurches}
            columns={childChurchCols}
            searchKeys={['name', 'address']}
            searchPlaceholder="Search sub churches…"
            emptyMessage="No sub churches"
            actions={childChurchActions}
          />
        </CollapsibleCard>
        )}

        {canManageAssignments && (
        <CollapsibleCard title="Sub-Church Administrators" count={adminAssignments.length}>
          {assignmentsLoading ? <p role="status" className="p-8 text-center text-sm text-ink-muted">Loading...</p> : (
          <>
          <div className="flex justify-end mb-3">
            <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong px-3 py-1.5 text-xs" onClick={() => setShowAssignAdmin(true)}><UserPlusIcon size={15} /> Assign Admin</button>
          </div>
          <SearchableTable
            data={adminAssignments as any[]}
            columns={[
              { key: 'assigneeUserId', header: 'Assignee User ID' },
              { key: 'status', header: 'Status' },
              { key: 'scopeType', header: 'Scope', render: (a: any) => a.scopeIncludesDescendants ? 'Sub-church + descendants' : a.scopeType },
              { key: 'createdAt', header: 'Assigned At', render: (a: any) => a.createdAt ? new Date(a.createdAt).toLocaleString() : '—' },
            ]}
            searchKeys={['assigneeUserId','status','scopeType']}
            searchPlaceholder="Search assignments…"
            emptyMessage="No admin assignments"
            actions={[
              { label: 'Change', icon: <EditIcon size={15} />, onClick: (a: any) => setChangeTarget(a as SubChurchAdminAssignmentResponse) },
              { label: 'Remove', icon: <TrashIcon size={15} />, onClick: (a: any) => setRemoveTarget(a as SubChurchAdminAssignmentResponse) },
            ]}
          />
          </>)}
        </CollapsibleCard>
        )}

        {user?.permissions?.includes('can_read_members') && (
        <CollapsibleCard title="Members" count={membersList.length}>
          <SearchableTable
            data={membersList}
            columns={[
              { key: 'name', header: 'Name', render: (p: Person) => (
                <span className="inline-flex items-center gap-2 font-medium">
                  <span className="flex h-8 w-8 items-center justify-center rounded-full bg-accent/10 text-xs font-bold text-accent-strong">{p.firstName?.charAt(0)}{p.lastName?.charAt(0)}</span>
                  {p.firstName} {p.lastName}
                </span>
              )},
              { key: 'emailAddress', header: 'Email', render: (p: Person) => p.emailAddress || '—' },
              { key: 'tel', header: 'Phone', render: (p: Person) => p.tel || '—' },
              { key: 'gender', header: 'Gender', render: (p: Person) => (
                <span className="text-xs text-ink-secondary">{p.gender}</span>
              )},
              { key: 'status', header: 'Status', render: (p: Person) => (
                <span className={`inline-flex items-center rounded-pill px-2.5 py-0.5 text-xs font-semibold ${(p.isBaptised ?? p.baptised) ? ' bg-success-surface text-success' : ' bg-surface-muted text-ink-muted'}`}>
                  {(p.isBaptised ?? p.baptised) ? 'Communicant Member' : 'Non Communicant Member'}
                </span>
              )},
            ]}
            searchKeys={['firstName', 'lastName', 'emailAddress', 'tel']}
            searchPlaceholder="Search members…"
            emptyMessage="No members in this church"
            pageSize={10}
            actions={[
              { label: 'View', icon: <EyeIcon size={16} />, onClick: (p: Person) => navigate(`/members/${p.id}`) },
            ]}
          />
        </CollapsibleCard>
        )}
      </div>

      {assignTarget && (
        <AssignPersonModal
          title={assignTarget.charAt(0).toUpperCase() + assignTarget.slice(1)}
          excludeIds={positionExcludeIds}
          onAssign={(person) => handleAssign(assignTarget, person)}
          onClose={() => setAssignTarget(null)}
        />
      )}

      {editHolder && (
        <EditPositionModal
          holder={editHolder.holder}
          onSave={(updated) => handleEdit(editHolder.key, updated)}
          onClose={() => setEditHolder(null)}
        />
      )}

      {showAssignAdmin && (
        <AssignPersonModal
          title="Sub-Church Administrator"
          excludeIds={new Set(adminAssignments.filter(a => a.status === 'ACTIVE').map(a => Number(a.assigneeUserId)).filter(Boolean))}
          onAssign={handleAssignAdmin}
          onClose={() => setShowAssignAdmin(false)}
          requireLinkedUser
          toastOnAssign={false}
        />
      )}

      {changeTarget && (
        <AssignPersonModal
          title={`Change Assignment #${changeTarget.assignmentId}`}
          excludeIds={new Set([Number(changeTarget.assigneeUserId)].filter(Boolean))}
          onAssign={handleChangeAdmin}
          onClose={() => setChangeTarget(null)}
          requireLinkedUser
          toastOnAssign={false}
        />
      )}

      <ConfirmDialog
        open={!!removeTarget}
        title="Remove Administrator Assignment"
        message={removeTarget ? `Remove assignment for user ${removeTarget.assigneeUserId} from this sub-church?` : ''}
        onConfirm={handleRemoveAdmin}
        onCancel={() => setRemoveTarget(null)}
        confirmLabel="Remove"
        danger
        loading={removeAdminMut.isPending}
      />
    </div>
  )
}
