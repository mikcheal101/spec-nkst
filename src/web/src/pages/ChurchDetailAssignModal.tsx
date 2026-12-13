import { useState } from 'react'
import { showSuccessToast, showErrorToast } from '../shared/utils/swal'
import { useModalFocus, usePersonSearch } from './useChurchDetail'
import { TablePages } from './ChurchDetailAdminTable'
import type { Person } from '../services/api'
import { ArrowLeftIcon, SearchIcon, UserPlusIcon } from '../components/icons'
import Skeleton from '../shared/components/Skeleton'

export const inputCls = 'flex flex-col gap-1.5'
export const primaryBtn = 'inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong'
export const ghostBtn = 'inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted'

function ModalFilters({ filters, onFilter, onSearch, searching }: { filters: { name: string; email: string; phone: string }; onFilter: (field: string, value: string) => void; onSearch: (e?: React.FormEvent) => void; searching: boolean }) {
  return (
    <form onSubmit={onSearch} className="mb-4 space-y-3">
      <div className="flex flex-wrap gap-3 st-filters mb-4">
        <div className={inputCls}>
          <label>Name</label>
          <input type="text" value={filters.name} onChange={(e) => onFilter('name', e.target.value)} placeholder="Filter by name" />
        </div>
        <div className={inputCls}>
          <label>Email</label>
          <input type="text" value={filters.email} onChange={(e) => onFilter('email', e.target.value)} placeholder="Filter by email" />
        </div>
        <div className={inputCls}>
          <label>Phone</label>
          <input type="text" value={filters.phone} onChange={(e) => onFilter('phone', e.target.value)} placeholder="Filter by phone" />
        </div>
      </div>
      <button type="submit" className={primaryBtn} disabled={searching}>
        {searching ? '…' : <><SearchIcon size={16} /> Search</>}
      </button>
    </form>
  )
}

function PersonRow({ person, assigning, requireLinkedUser, onAssign }: {
  person: Person
  assigning: number | null
  requireLinkedUser: boolean
  onAssign: (p: Person) => void
}) {
  const uid = (person as unknown as { userId?: unknown }).userId
  return (
    <tr key={person.id}>
      <td className="text-left">{person.firstName} {person.lastName}{requireLinkedUser && !uid ? <span className="ml-2 text-xs text-ink-muted">(no linked user)</span> : null}</td>
      <td className="text-left">{person.email || person.emailAddress || '—'}</td>
      <td className="text-left">{person.phoneNumber || person.tel || '—'}</td>
      <td className="text-right">
        <button className={`${primaryBtn} px-3 py-1.5 text-xs btn btn-sm`} onClick={() => onAssign(person)} disabled={assigning === person.id || (requireLinkedUser && !uid)}>
          {assigning === person.id ? '…' : <><UserPlusIcon size={15} /> Assign</>}
        </button>
      </td>
    </tr>
  )
}

function ModalResults({ searched, results, assigning, requireLinkedUser, onAssign }: {
  searched: boolean
  results: Person[]
  assigning: number | null
  requireLinkedUser: boolean
  onAssign: (p: Person) => void
}) {
  if (!searched) {
    return (
      <div className="min-w-0 max-w-full overflow-x-auto rounded-card border border-line bg-surface shadow-card">
        <p className="text-xs text-ink-muted">Enter search criteria above and click Search to find people.</p>
      </div>
    )
  }
  return (
    <div className="min-w-0 max-w-full overflow-x-auto rounded-card border border-line bg-surface shadow-card">
      <table className="w-full table-fixed border-collapse text-sm st-grid">
        <thead>
          <tr>
            <th className="text-left">Name</th>
            <th className="text-left">Email</th>
            <th className="text-left">Phone</th>
            <th className="text-right w-24!">Action</th>
          </tr>
        </thead>
        <tbody>
          {results.length === 0 && <tr><td colSpan={4} className="p-8 text-center text-sm text-ink-muted">No matching people found</td></tr>}
          {results.map((p) => <PersonRow key={p.id} person={p} assigning={assigning} requireLinkedUser={requireLinkedUser} onAssign={onAssign} />)}
        </tbody>
      </table>
    </div>
  )
}

async function runAssign(person: Person, requireLinkedUser: boolean, toastOnAssign: boolean, onAssign: (p: Person) => void | Promise<void>, onClose: () => void, setAssigning: (id: number | null) => void) {
  const modalUserId = Number((person as unknown as { userId?: unknown }).userId)
  if (requireLinkedUser && (!Number.isFinite(modalUserId) || modalUserId <= 0)) {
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

export function AssignPersonModal({ title, excludeIds, onAssign, onClose, requireLinkedUser = false, toastOnAssign = true }: {
  title: string
  excludeIds: Set<number>
  onAssign: (person: Person) => void | Promise<void>
  onClose: () => void
  requireLinkedUser?: boolean
  toastOnAssign?: boolean
}) {
  const search = usePersonSearch(excludeIds, requireLinkedUser)
  const [assigning, setAssigning] = useState<number | null>(null)
  const dialogRef = useModalFocus(onClose)
  const safePage = Math.min(search.page, search.pageCount - 1)
  function goToPage(next: number) {
    if (next < 0 || next >= search.pageCount || next === safePage) return
    search.fetchPeople(next, search.activeSearch)
  }
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/50 p-4 dialog-overlay" onClick={onClose}>
      <div className="w-full max-w-lg rounded-card border border-line bg-surface p-6 shadow-overlay max-w-3xl dialog dialog-lg" role="dialog" aria-modal="true" aria-label={`Assign ${title}`} tabIndex={-1} ref={dialogRef} onClick={(e) => e.stopPropagation()}>
        <h3>Assign {title}</h3>
        <ModalFilters filters={search.filters} onFilter={(f, v) => search.setFilters((prev) => ({ ...prev, [f]: v }))} onSearch={search.search} searching={search.searching} />
        <ModalResults searched={search.searched} results={search.results} assigning={assigning} requireLinkedUser={requireLinkedUser} onAssign={(p) => runAssign(p, requireLinkedUser, toastOnAssign, onAssign, onClose, setAssigning)} />
        {search.searched && search.total > 0 && (
          <TablePages total={search.pageCount} safe={safePage} onGo={goToPage} label={`${search.total} total`} disabled={search.searching} frame="border-t! border-line! pt-3! mt-1!" />
        )}
        <div className="mt-6 flex justify-end gap-2 mt-4!">
          <button className={ghostBtn} onClick={onClose}>Cancel</button>
        </div>
      </div>
    </div>
  )
}
export function Breadcrumb({ name, onBack }: { name: string; onBack: () => void }) {
  return (
    <nav aria-label="Breadcrumb" className="flex min-w-0 max-w-full flex-wrap items-center gap-2 text-xs text-ink-muted cd-breadcrumb">
      <button className="text-info hover:underline cd-breadcrumb-link" onClick={onBack}>
        <ArrowLeftIcon size={14} /> Churches
      </button>
      <span className="text-line-strong cd-breadcrumb-sep">/</span>
      <span className="font-medium text-ink cd-breadcrumb-current">{name}</span>
    </nav>
  )
}
export function LoadingView() {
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
export function NotFoundView({ onBack, title, label }: { onBack: () => void; title: string; label: string }) {
  return (
    <div className="tier-container min-w-0 max-w-full space-y-6 overflow-x-clip cd-page">
      <div className="p-6 text-center text-sm text-ink-muted cd-empty">
        <h1>{title}</h1>
        <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={onBack}>
          <ArrowLeftIcon size={14} /> {label}
        </button>
      </div>
    </div>
  )
}
