import { useState, useRef, useEffect, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import toast from 'react-hot-toast'
import { usePastorsList, useCreatePastor, useUpdatePastor, useDeletePastor, usePastorRoles, usePeopleList } from '../hooks/usePeople'
import { useAllChurches } from '../hooks/useChurches'
import ConfirmDialog from '../shared/components/ConfirmDialog'
import Skeleton from '../shared/components/Skeleton'
import { assignmentOnlyNote, removalKeptToast, removalMessage, removalTitle } from './leadership/leadershipAssignmentCopy'
import type { Person } from '../services/api'
import {
  SearchIcon,
  XIcon,
  CheckIcon,
  EyeIcon,
  EditIcon,
  TrashIcon,
  PlusIcon,
  MapPinIcon,
  UserIcon,
  DownloadIcon,
  PagingFirstIcon,
  PagingPrevIcon,
  PagingNextIcon,
  PagingLastIcon,
} from '../components/icons'

const PAGE_SIZE = 15

interface FormData {
  pastorRoleId: number | ''; churchId: number | ''; memberId: number | ''
}
const emptyForm: FormData = {
  pastorRoleId: '', churchId: '', memberId: '',
}

export default function Pastors() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const { data: pastors = [], isLoading } = usePastorsList()
  const { data: roles = [] } = usePastorRoles()
  const { data: churchPage } = useAllChurches()
  const churches = churchPage?.content ?? []
  const createMut = useCreatePastor()
  const updateMut = useUpdatePastor()
  const deleteMut = useDeletePastor()

  const [query, setQuery] = useState('')
  const [roleFilter, setRoleFilter] = useState('')
  const [sortAsc, setSortAsc] = useState(true)
  const [page, setPage] = useState(0)
  const [showForm, setShowForm] = useState(false)
  const [editing, setEditing] = useState<Person | null>(null)
  const [form, setForm] = useState<FormData>(emptyForm)

  const [memberSearch, setMemberSearch] = useState('')
  const [debouncedMemberSearch, setDebouncedMemberSearch] = useState('')
  const [showMemberDropdown, setShowMemberDropdown] = useState(false)
  const [memberPage, setMemberPage] = useState(0)
  const memberRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    const timer = setTimeout(() => setDebouncedMemberSearch(memberSearch), 300)
    return () => clearTimeout(timer)
  }, [memberSearch])

  useEffect(() => {
    setMemberPage(0)
  }, [debouncedMemberSearch])

  const { data: memberPageData } = usePeopleList({
    search: debouncedMemberSearch || undefined,
    baptised: 'true',
    page: memberPage,
    size: 10,
  })
  const memberOptions = memberPageData?.content ?? []
  const memberTotalPages = memberPageData?.totalPages ?? 0

  useEffect(() => {
    function handleClickOutside(e: MouseEvent) {
      if (memberRef.current && !memberRef.current.contains(e.target as Node)) {
        setShowMemberDropdown(false)
      }
    }
    document.addEventListener('mousedown', handleClickOutside)
    return () => document.removeEventListener('mousedown', handleClickOutside)
  }, [])

  const allRoles = [...new Set(pastors.map((p) => p.position).filter(Boolean))] as string[]

  const filtered = pastors.filter((p) => {
    const matchSearch = !query.trim() || `${p.firstName} ${p.lastName} ${p.middleName ?? ''} ${p.email ?? ''} ${p.phoneNumber ?? ''} ${p.position ?? ''} ${p.church?.name ?? ''}`.toLowerCase().includes(query.toLowerCase())
    const matchRole = !roleFilter || p.position === roleFilter
    return matchSearch && matchRole
  })

  const sorted = [...filtered].sort((a, b) => {
    const cmp = a.firstName.localeCompare(b.firstName)
    return sortAsc ? cmp : -cmp
  })

  const totalPages = Math.max(1, Math.ceil(sorted.length / PAGE_SIZE))
  const safePage = Math.min(page, totalPages - 1)
  const paged = sorted.slice(safePage * PAGE_SIZE, (safePage + 1) * PAGE_SIZE)

  function selectMember(m: Person) {
    setForm({ ...form, memberId: Number(m.id) })
    setMemberSearch(`${m.firstName} ${m.lastName}`)
    setShowMemberDropdown(false)
  }

  function openCreate() { setEditing(null); setForm(emptyForm); setMemberSearch(''); setShowForm(true) }
  function openEdit(p: Person) {
    setEditing(p)
    setForm({
      pastorRoleId: p.pastorRoleId ?? '',
      churchId: p.church?.id ?? '',
      memberId: Number(p.id),
    })
    setMemberSearch(`${p.firstName} ${p.lastName}`)
    setShowForm(true)
  }

  async function handleSubmit(e: FormEvent) {
    e.preventDefault()
    try {
      const payload = {
        memberId: form.memberId !== '' ? Number(form.memberId) : undefined,
        pastorRoleId: form.pastorRoleId !== '' ? Number(form.pastorRoleId) : undefined,
        churchId: form.churchId !== '' ? Number(form.churchId) : undefined,
      }
      if (!payload.memberId) { toast.error('Please select a member'); return }
      if (!payload.pastorRoleId) { toast.error('Pastor role is required'); return }
      if (!payload.churchId) { toast.error('Church is required'); return }
      if (editing) {
        await updateMut.mutateAsync({ id: String(editing.id), data: payload as { memberId: number; pastorRoleId: number; churchId: number } })
        toast.success('Pastor updated')
      } else {
        await createMut.mutateAsync(payload as { memberId: number; pastorRoleId: number; churchId: number })
        toast.success('Pastor created')
      }
      setShowForm(false)
    } catch (err) { toast.error(err instanceof Error ? err.message : 'Operation failed') }
  }

  const [deleteTarget, setDeleteTarget] = useState<Person | null>(null)
  async function handleDelete() {
    if (!deleteTarget) return
    try {
      await deleteMut.mutateAsync(String(deleteTarget.id))
      toast.success(removalKeptToast(t, 'Pastor'))
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Delete failed')
    }
    setDeleteTarget(null)
  }

  function toggleSort() { setSortAsc(!sortAsc) }

  return (
    <div className="page space-y-6">
      <div className="page-header flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="page-title text-2xl font-semibold tracking-tight text-ink">Pastors</h1>
          <p className="mt-1 text-sm text-ink-secondary page-subtitle">
            <span className="font-medium text-accent-strong subtitle-count">{sorted.length}</span> {sorted.length === 1 ? 'pastor' : 'pastors'} · Manage church leadership
          </p>
        </div>
        <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-accent bg-accent text-on-accent shadow-sm hover:bg-accent-hover" onClick={openCreate}><PlusIcon size={15} /> Add Pastor</button>
      </div>

      {allRoles.length > 0 && (
        <div className="mb-4 flex flex-wrap gap-1.5">
          <button className={`inline-flex items-center rounded-pill border border-line bg-surface px-3.5 py-1.5 text-xs font-medium text-ink-secondary transition-colors hover:border-accent hover:text-accent-strong ${!roleFilter ? ' bg-accent text-on-accent' : ''}`} onClick={() => { setRoleFilter(''); setPage(0) }}>All</button>
          {allRoles.map((r) => (
            <button key={r} className={`inline-flex items-center rounded-pill border border-line bg-surface px-3.5 py-1.5 text-xs font-medium text-ink-secondary transition-colors hover:border-accent hover:text-accent-strong ${roleFilter === r ? ' bg-accent text-on-accent' : ''}`} onClick={() => { setRoleFilter(r); setPage(0) }}>{r}</button>
          ))}
        </div>
      )}

      <div className="mb-4 flex flex-wrap items-center gap-3">
        <div className="relative min-w-50 max-w-sm flex-1">
          <SearchIcon size={16} />
          <input type="text" value={query} onChange={(e) => { setQuery(e.target.value); setPage(0) }} placeholder="Search pastors…" />
          {query && <button className="absolute right-2 top-1/2 flex h-5 w-5 -translate-y-1/2 items-center justify-center rounded-full bg-surface-muted text-ink-muted hover:bg-line search-clear" onClick={() => setQuery('')} aria-label="Clear search"><XIcon size={13} /></button>}
        </div>
        <button className="inline-flex items-center gap-1.5 whitespace-nowrap rounded-md border border-line bg-surface px-3 py-2 text-xs font-medium text-ink-secondary hover:bg-surface-muted" onClick={toggleSort}>
          <DownloadIcon size={14} /> {sortAsc ? 'A–Z' : 'Z–A'}
        </button>
      </div>

      {isLoading ? (
        <div className="overflow-hidden rounded-card border border-line bg-surface shadow-card"><Skeleton.Table rows={5} cols={5} /></div>
      ) : paged.length === 0 ? (
        <div className="rounded-card border border-line bg-surface p-12 text-center shadow-card">
          <div className="mb-3 opacity-25"><UserIcon size={36} /></div>
          <h2>No pastors found</h2>
          <p>{query || roleFilter ? 'Try adjusting your search or filters' : 'Add your first pastor to get started'}</p>
        </div>
      ) : (
        <div className="overflow-hidden rounded-card border border-line bg-surface shadow-card">
          <table className="w-full border-collapse text-sm">
            <thead>
              <tr>
                <th>Pastor</th>
                <th>Role</th>
                <th>Church</th>
                <th>Gender</th>
                <th className="text-right">Actions</th>
              </tr>
            </thead>
            <tbody>
              {paged.map((p) => {
                const initials = `${p.firstName.charAt(0)}${p.lastName.charAt(0)}`
                return (
                  <tr key={p.id} onClick={() => navigate(`/pastors/${p.id}`)} className="cursor-pointer">
                    <td>
                      <div className="flex items-center gap-3">
                        <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-gradient-to-br from-accent to-info text-xs font-bold text-white">{initials}</div>
                        <div className="flex min-w-0 flex-col">
                          <span className="truncate text-sm font-semibold text-ink">{p.firstName} {p.lastName}</span>
                          {(p.email || p.phoneNumber) && (
                            <span className="truncate text-xs text-ink-muted">{p.email || p.phoneNumber}</span>
                          )}
                        </div>
                      </div>
                    </td>
                    <td><span className="inline-flex items-center rounded-pill border border-accent/20 bg-accent/10 px-2.5 py-0.5 text-label font-semibold text-accent-strong whitespace-nowrap role-badge">{p.position || 'Pastor'}</span></td>
                    <td>
                      {p.church?.name ? (
                        <span className="inline-flex items-center gap-1.5 text-xs text-ink-secondary"><MapPinIcon size={13} /> {p.church.name}</span>
                      ) : (
                        <span className="text-xs text-ink-secondary">&mdash;</span>
                      )}
                    </td>
                    <td><span className="text-xs text-ink-secondary">{p.gender || '—'}</span></td>
                    <td className="text-right">
                      <div className="flex items-center gap-1 justify-end!" >
                        <button className="inline-flex h-7 w-7 items-center justify-center rounded-md text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink"
                          onClick={(e) => { e.stopPropagation(); navigate(`/pastors/${p.id}`) }}
                          title="View"
                        ><EyeIcon size={15} /></button>
                        <button className="inline-flex h-7 w-7 items-center justify-center rounded-md text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink"
                          onClick={(e) => { e.stopPropagation(); openEdit(p) }}
                          title="Edit"
                        ><EditIcon size={14} /></button>
                        <button className="inline-flex h-7 w-7 items-center justify-center rounded-md text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink"
                          onClick={(e) => { e.stopPropagation(); setDeleteTarget(p) }}
                          title="Delete"
                          onMouseEnter={(e) => e.currentTarget.style.color = 'var(--color-danger)'}
                          onMouseLeave={(e) => e.currentTarget.style.color = ''}
                        ><TrashIcon size={14} /></button>
                      </div>
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      )}

      <div className="flex flex-wrap items-center gap-1 pt-4 justify-end pagination pagination-right">
        <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted btn-outline" disabled={totalPages <= 1 || safePage === 0} onClick={() => setPage(0)} aria-label="First page"><PagingFirstIcon size={14} /></button>
        <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted btn-outline" disabled={totalPages <= 1 || safePage === 0} onClick={() => setPage(safePage - 1)} aria-label="Previous page"><PagingPrevIcon size={14} /></button>
        {Array.from({ length: totalPages }, (_, i) => i)
          .filter((i) => totalPages <= 1 || i === 0 || i === totalPages - 1 || Math.abs(i - safePage) <= 1)
          .map((i, idx, arr) => (
            <span key={i} className="contents">
              {totalPages > 1 && idx > 0 && arr[idx - 1] !== i - 1 && <span className="px-2 text-xs text-ink-muted pagination-ellipsis">…</span>}
              <button className={`inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs btn btn-sm ${i === safePage ? ' bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong btn-primary' : ' bg-transparent text-ink-secondary border-line-strong btn-outline'}`} disabled={totalPages <= 1} onClick={() => setPage(i)}>{i + 1}</button>
            </span>
          ))}
        <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted btn-outline" disabled={totalPages <= 1 || safePage >= totalPages - 1} onClick={() => setPage(safePage + 1)} aria-label="Next page"><PagingNextIcon size={14} /></button>
        <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted btn-outline" disabled={totalPages <= 1 || safePage >= totalPages - 1} onClick={() => setPage(totalPages - 1)} aria-label="Last page"><PagingLastIcon size={14} /></button>
        <span className="ml-2 whitespace-nowrap text-xs text-ink-muted pagination-info">{sorted.length} record{sorted.length !== 1 ? 's' : ''}</span>
      </div>

      {showForm && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/60 p-4 backdrop-blur-sm mf-overlay" onClick={() => setShowForm(false)}>
          <div className="flex max-h-dialog w-full min-w-0 max-w-3xl flex-col overflow-hidden rounded-card border border-line bg-surface shadow-overlay mf-dialog" role="dialog" aria-modal="true" aria-label={editing ? 'Edit Pastor' : 'Add Pastor'} onClick={(e) => e.stopPropagation()}>
            <div className="flex items-start justify-between gap-4 border-b border-line px-6 py-4 mf-header">
              <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-accent/10 text-accent-strong"><UserIcon size={14} /></div>
              <div className="text-sm text-ink-secondary">
                <h3 className="text-lg font-semibold text-ink">{editing ? 'Edit Pastor' : 'Add Pastor'}</h3>
                <p className="text-xs text-ink-muted">{editing ? 'Update pastor information' : 'Add a new church pastor'}</p>
              </div>
              <button aria-label="Close" className="inline-flex h-8 w-8 items-center justify-center rounded-md text-ink-muted hover:bg-surface-muted hover:text-ink mf-close" onClick={() => setShowForm(false)}><XIcon size={13} /></button>
            </div>
            <form className="mf-form flex min-h-0 flex-1 flex-col" onSubmit={handleSubmit}>
              <div className="mf-body min-w-0 flex-1 overflow-y-auto px-6 py-5">
                <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
                  <h4 className="text-base font-semibold text-ink"><UserIcon size={14} /> Link to Member</h4>
                  <p className="text-xs text-ink-muted mb-3">
                    Search for a baptised member to link as a pastor. {assignmentOnlyNote(t)}
                  </p>
                  <div className="flex flex-col gap-1.5 mf-field sm:col-span-2" ref={memberRef}>
                    <div className="relative">
                      <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><SearchIcon size={16} /></span>
                      <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!" 
                        placeholder="Search members..."
                        value={memberSearch}
                        onChange={(e) => { setMemberSearch(e.target.value); setShowMemberDropdown(true) }}
                        onFocus={() => setShowMemberDropdown(true)}
                        autoComplete="off"
                      />
                      {showMemberDropdown && (
                        <div className="absolute z-30 mt-1 max-h-60 w-full overflow-y-auto rounded-md border border-line bg-surface shadow-overlay searchable-select-dropdown">
                          {memberOptions.length > 0 ? (
                            <>
                              {memberOptions.map((m) => (
                                <div key={m.id} className="cursor-pointer px-3 py-2 text-sm text-ink hover:bg-surface-muted"
                                  onClick={() => selectMember(m)}
                                  onMouseDown={(e) => e.preventDefault()}
                                >
                                  {m.firstName} {m.lastName}
                                  <span className="text-ink-muted text-xs ml-2">
                                    {m.email || ''}
                                  </span>
                                </div>
                              ))}
                              {memberTotalPages > 1 && (
                                <div className="flex justify-center items-center gap-1.5 p-1.5 border-t border-line">
                                  <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted btn-outline text-compact! leading-none! px-1.5! py-0.5!"  disabled={memberPage === 0} onClick={(e) => { e.preventDefault(); setMemberPage(p => p - 1) }} aria-label="Previous page"><PagingPrevIcon size={14} /></button>
                                  <span className="text-compact text-ink-muted whitespace-nowrap">{memberPage + 1} / {memberTotalPages}</span>
                                  <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted btn-outline text-compact! leading-none! px-1.5! py-0.5!"  disabled={memberPage >= memberTotalPages - 1} onClick={(e) => { e.preventDefault(); setMemberPage(p => p + 1) }} aria-label="Next page"><PagingNextIcon size={14} /></button>
                                </div>
                              )}
                            </>
                          ) : (
                            <div className="px-3 py-2 text-sm text-ink-muted">No matching members</div>
                          )}
                        </div>
                      )}
                    </div>
                  </div>
                </div>

                <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
                  <h4 className="text-base font-semibold text-ink">Pastor Details</h4>
                  <div className="grid gap-4 sm:grid-cols-2">
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label">Pastor Role</label>
                      <select className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" value={form.pastorRoleId} onChange={(e) => setForm({ ...form, pastorRoleId: e.target.value ? Number(e.target.value) : '' })}>
                        <option value="">Select role…</option>
                        {roles.map((r) => <option key={r.id} value={r.id}>{r.name}</option>)}
                      </select>
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label">Church</label>
                      <select className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" value={form.churchId} onChange={(e) => setForm({ ...form, churchId: e.target.value ? Number(e.target.value) : '' })}>
                        <option value="">Select church…</option>
                        {churches.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
                      </select>
                    </div>
                  </div>
                </div>
              </div>
              <div className="flex items-center justify-end gap-2 border-t border-line px-6 py-4 mf-footer">
                <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium mf-btn border-line-strong bg-surface text-ink-secondary hover:bg-surface-muted mf-btn-cancel" onClick={() => setShowForm(false)}><XIcon size={13} /> Cancel</button>
                <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium mf-btn bg-accent text-on-accent hover:bg-accent-hover mf-btn-save" disabled={createMut.isPending || updateMut.isPending}>
                  {(createMut.isPending || updateMut.isPending) && <span className="inline-block h-4 w-4 animate-spin rounded-full border-2 border-current border-t-transparent mf-spinner" />}
                  {createMut.isPending || updateMut.isPending ? 'Saving...' : <><CheckIcon size={14} /> Save</>}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      <ConfirmDialog
        open={!!deleteTarget}
        title={removalTitle(t, 'Pastor')}
        message={deleteTarget ? removalMessage(t, deleteTarget.firstName, deleteTarget.lastName, 'pastor') : ''}
        onConfirm={handleDelete}
        onCancel={() => setDeleteTarget(null)}
        danger
        loading={deleteMut.isPending}
      />
    </div>
  )
}
