import { useState, useCallback, useEffect } from 'react'
import { useNavigate } from 'react-router-dom'
import toast from 'react-hot-toast'
import { useDeaconsList, useCreateDeacon, useDeleteDeacon } from '../hooks/usePeople'
import { useAuth } from '../context/AuthContext'
import { deaconsApi, mapDeaconToPerson, type DeaconResponse, type Person } from '../services/api'
import { unwrap } from '../hooks/useApi'
import ConfirmDialog from '../shared/components/ConfirmDialog'
import Skeleton from '../shared/components/Skeleton'

const IconSearch = () => (
  <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><circle cx="11" cy="11" r="8"/><line x1="21" y1="21" x2="16.65" y2="16.65"/></svg>
)
const IconX = () => (
  <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>
)
const IconEye = () => (
  <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/></svg>
)
const IconTrash = () => (
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><polyline points="3 6 5 6 21 6"/><path d="M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6m3 0V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2"/><line x1="10" y1="11" x2="10" y2="17"/><line x1="14" y1="11" x2="14" y2="17"/></svg>
)
const IconClose = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>
)
const IconCheck = () => (
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round"><polyline points="20 6 9 17 4 12"/></svg>
)

const PAGE_SIZE = 10

export default function Deacons() {
  const navigate = useNavigate()
  const { user } = useAuth()
  const allPerms = (user?.permissions ?? []).map((p) => p.toLowerCase())
  const canCreate = allPerms.includes('can_create_deacons')
  const canRead = allPerms.includes('can_read_deacons')
  const canDelete = allPerms.includes('can_delete_deacons')
  const { data: deacons = [], isLoading, refetch } = useDeaconsList()
  const deleteMut = useDeleteDeacon()

  const [query, setQuery] = useState('')
  const [page, setPage] = useState(0)
  const [showAdd, setShowAdd] = useState(false)
  const [deleteTarget, setDeleteTarget] = useState<Person | null>(null)
  const filtered = query.trim()
    ? deacons.filter((p) =>
        `${p.firstName} ${p.lastName} ${p.emailAddress ?? ''} ${p.tel ?? ''}`.toLowerCase().includes(query.toLowerCase()),
      )
    : deacons
  const totalPages = Math.max(1, Math.ceil(filtered.length / PAGE_SIZE))
  const safePage = Math.min(page, totalPages - 1)
  const paged = filtered.slice(safePage * PAGE_SIZE, (safePage + 1) * PAGE_SIZE)

  async function handleDelete() {
    if (!deleteTarget) return
    try {
      await deleteMut.mutateAsync(String(deleteTarget.id))
      toast.success('Deacon removed')
      setDeleteTarget(null)
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Delete failed')
    }
  }

  return (
    <div className="page space-y-6">
      <div className="page-header flex flex-wrap items-start justify-between gap-4">
        <div>
          <h2 className="page-title text-2xl font-semibold tracking-tight text-ink">Deacons</h2>
          <p className="mt-1 text-sm text-ink-secondary page-subtitle">Manage church deacons</p>
        </div>
        {canCreate && (
          <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-accent bg-accent text-on-accent shadow-sm hover:bg-accent-hover" onClick={() => setShowAdd(true)}>
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round"><line x1="12" y1="5" x2="12" y2="19"/><line x1="5" y1="12" x2="19" y2="12"/></svg>
            Add Deacon
          </button>
        )}
      </div>

      <div className="flex items-center gap-2.5 mb-4 flex-wrap">
        <div className="relative flex-1 min-w-[200px] max-w-[320px]">
          <span className="absolute left-2.5 top-1/2 -translate-y-1/2 text-ink-muted pointer-events-none flex">
            <IconSearch />
          </span>
          <input
            type="text"
            value={query}
            onChange={(e) => { setQuery(e.target.value); setPage(0) }}
            placeholder="Search deacons..." className="w-full pt-1.75 pr-8 pb-1.75 pl-8 border border-line rounded-[6px] bg-surface text-ink text-[0.8125rem] outline-none font-[inherit] transition-colors duration-150"onFocus={(e) => e.currentTarget.style.borderColor = 'var(--color-accent-strong)'}
            onBlur={(e) => e.currentTarget.style.borderColor = 'var(--color-line)'}
          />
          {query && (
            <button className="absolute right-1.5 top-1/2 -translate-y-1/2 flex items-center justify-center w-4.5 h-4.5 border-0 rounded-full bg-page text-ink-muted cursor-pointer p-0"onClick={() => setQuery('')}
            >
              <IconX />
            </button>
          )}
        </div>
        <span className="text-xs text-ink-muted whitespace-nowrap ml-auto">
          {filtered.length} deacon{filtered.length !== 1 ? 's' : ''}
        </span>
      </div>

      {isLoading && (
        <div className="overflow-x-auto settings-table-wrap">
          <Skeleton.Table rows={5} cols={5} />
        </div>
      )}

      {!isLoading && paged.length === 0 && (
        <div className="text-center px-4 py-16 text-ink-muted text-sm">
          {query ? 'No deacons match your search' : 'No deacons found'}
        </div>
      )}

      {!isLoading && paged.length > 0 && (
        <>
          <div className="overflow-x-auto settings-table-wrap overflow-x-auto!" >
            <table className="w-full border-collapse text-sm settings-table">
              <thead>
                <tr>
                  <th>Deacon</th>
                  <th>User ID</th>
                  <th>Phone</th>
                  <th>Email</th>
                  <th>Gender</th>
                  <th className="text-right settings-th-actions">Actions</th>
                </tr>
              </thead>
              <tbody>
                {paged.map((p) => {
                  const initials = `${(p.firstName || '')[0] || ''}${(p.lastName || '')[0] || ''}`.toUpperCase()
                  const fullName = [p.firstName, p.middleName, p.lastName].filter(Boolean).join(' ')
                  return (
                    <tr key={p.id} className="cursor-pointer"onClick={() => navigate(`/deacons/${p.id}`)}>
                      <td>
                        <div className="flex items-center gap-2.5">
                          <div className="flex items-center justify-center w-[34px] h-[34px] rounded-full bg-[linear-gradient(135deg,var(--color-accent-strong),#5c0e0e)] text-white text-xs font-bold shrink-0">
                            {initials}
                          </div>
                          <div>
                            <div className="font-semibold text-sm">{fullName}</div>
                            {p.emailAddress && <div className="text-xs text-ink-muted">{p.emailAddress}</div>}
                          </div>
                        </div>
                      </td>
                      <td className="text-[0.8125rem] text-ink-secondary">
                        <div>{p.userId || '—'}</div>
                        {p.roleAuditProvenance && (
                          <span
                            className={`inline-flex items-center gap-1 rounded-pill px-2.5 py-0.5 text-xs font-semibold whitespace-nowrap ${p.roleAuditProvenance === 'VERIFIED' ? ' bg-success-surface text-success' : ' border border-line bg-surface-muted text-ink-secondary'}`}
                            title="Whether an independent actor recorded this role assignment in the audit trail"
                          >
                            {p.roleAuditProvenance === 'VERIFIED' ? 'Verified' : 'Unverified'}
                          </span>
                        )}
                      </td>
                      <td className="text-[0.8125rem] text-ink-secondary">{p.tel || '—'}</td>
                      <td className="text-[0.8125rem] text-ink-secondary">{p.emailAddress || '—'}</td>
                      <td className="text-[0.8125rem]">{p.gender || '—'}</td>
                      <td className="text-right settings-td-actions">
                        <div className="flex items-center gap-1">
                          {canRead && (
                            <button className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink" data-tooltip="View" onClick={(e) => { e.stopPropagation(); navigate(`/deacons/${p.id}`) }}>
                              <IconEye />
                            </button>
                          )}
                          {canDelete && (
                            <button
                              className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink border-danger/30 text-danger hover:bg-danger-surface"
                              data-tooltip="Remove"
                              onClick={(e) => { e.stopPropagation(); setDeleteTarget(p) }}
                            >
                              <IconTrash />
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          </div>

          <div className="flex flex-wrap items-center gap-1 pt-4 justify-end pagination pagination-right mt-5!" >
            <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted btn btn-sm btn-outline" disabled={totalPages <= 1 || safePage === 0} onClick={() => setPage(0)}>«</button>
            <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted btn btn-sm btn-outline" disabled={totalPages <= 1 || safePage === 0} onClick={() => setPage(safePage - 1)}>‹</button>
            {Array.from({ length: totalPages }, (_, i) => i)
              .filter((i) => totalPages <= 1 || i === 0 || i === totalPages - 1 || Math.abs(i - safePage) <= 1)
              .map((i, idx, arr) => (
                <span key={i} className="contents">
                  {totalPages > 1 && idx > 0 && arr[idx - 1] !== i - 1 && <span className="px-2 text-xs text-ink-muted pagination-ellipsis">…</span>}
                  <button className={`inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs btn btn-sm ${i === safePage ? ' bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong btn-primary' : ' bg-transparent text-ink-secondary border-line-strong btn-outline'}`} disabled={totalPages <= 1} onClick={() => setPage(i)}>{i + 1}</button>
                </span>
              ))}
            <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted btn btn-sm btn-outline" disabled={totalPages <= 1 || safePage >= totalPages - 1} onClick={() => setPage(safePage + 1)}>›</button>
            <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted btn btn-sm btn-outline" disabled={totalPages <= 1 || safePage >= totalPages - 1} onClick={() => setPage(totalPages - 1)}>»</button>
          </div>
        </>
      )}

      {showAdd && (
        <AddDeaconModal onClose={() => setShowAdd(false)} onAdded={() => { setShowAdd(false); refetch() }} />
      )}

      <ConfirmDialog
        open={!!deleteTarget}
        title="Remove Deacon"
        message={deleteTarget ? `Are you sure you want to remove ${deleteTarget.firstName} ${deleteTarget.lastName} as deacon?` : ''}
        confirmLabel="Remove"
        onConfirm={handleDelete}
        onCancel={() => setDeleteTarget(null)}
        danger
        loading={deleteMut.isPending}
      />
    </div>
  )
}

function AddDeaconModal({ onClose, onAdded }: { onClose: () => void; onAdded: () => void }) {
  const [search, setSearch] = useState('')
  const [results, setResults] = useState<Person[]>([])
  const [searched, setSearched] = useState(false)
  const [searching, setSearching] = useState(false)
  const [assigningId, setAssigningId] = useState<number | null>(null)
  const createMut = useCreateDeacon()

  const doSearch = useCallback(async (query: string) => {
    setSearching(true)
    try {
      const data = await unwrap(deaconsApi.search(query.trim()))
      const list = 'content' in data ? data.content : (data as unknown as DeaconResponse[])
      setResults(list.map(mapDeaconToPerson))
      setSearched(true)
    } catch {
      toast.error('Search failed')
    } finally {
      setSearching(false)
    }
  }, [])

  useEffect(() => { doSearch('') }, [doSearch])

  const handleSearch = useCallback(async (e?: React.FormEvent) => {
    e?.preventDefault()
    doSearch(search)
  }, [search, doSearch])

  async function handleMakeDeacon(person: Person) {
    setAssigningId(person.id)
    try {
      await createMut.mutateAsync({ memberId: person.id })
      toast.success(`${person.firstName} ${person.lastName} is now a deacon`)
      onAdded()
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Failed')
    } finally {
      setAssigningId(null)
    }
  }

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/60 p-4 backdrop-blur-sm mf-overlay" onClick={onClose}>
      <div className="flex max-h-[90vh] w-full min-w-0 max-w-3xl flex-col overflow-hidden rounded-card border border-line bg-surface shadow-overlay mf-dialog max-w-[800px]!" onClick={(e) => e.stopPropagation()} >
        <div className="flex items-start justify-between gap-4 border-b border-line px-6 py-4 mf-header">
          <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-accent/10 text-accent-strong">
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"/><circle cx="12" cy="7" r="4"/></svg>
          </div>
          <div className="text-sm text-ink-secondary">
            <h3 className="text-lg font-semibold text-ink">Add Deacon</h3>
            <p className="text-xs text-ink-muted">Search for a member to assign as deacon</p>
          </div>
          <button className="inline-flex h-8 w-8 items-center justify-center rounded-md text-ink-muted hover:bg-surface-muted hover:text-ink mf-close" onClick={onClose}><IconClose /></button>
        </div>

        <div className="mf-body min-w-0 flex-1 overflow-y-auto px-6 py-5">
          <form onSubmit={handleSearch} className="flex gap-2 mb-4">
            <div className="relative flex-1">
              <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none">
                <IconSearch />
              </span>
              <input
                className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"
                
                type="text"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Search by name, email, or phone..."
                autoFocus
              />
            </div>
            <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong px-3 py-1.5 text-xs min-w-[70px]! inline-flex! items-center! justify-center! gap-1.5!" disabled={searching} >
              {searching ? (
                <span className="inline-block w-[14px] h-[14px] border-2 border-[color:rgba(255,255,255,0.3)] border-t-white rounded-full animate-[spin_0.6s_linear_infinite]"/>
              ) : 'Search'}
            </button>
          </form>

          {!searched && !searching && (
            <div className="text-center px-4 py-8">
              <Skeleton.Table rows={3} cols={3} />
            </div>
          )}

          {searching && (
            <div className="text-center px-4 py-8">
              <Skeleton.Table rows={3} cols={3} />
            </div>
          )}

          {searched && !searching && results.length === 0 && (
            <div className="text-center px-4 py-8 text-ink-muted text-[0.8125rem]">
              No members found matching your search
            </div>
          )}

          {searched && !searching && results.length > 0 && (
            <div className="overflow-x-auto settings-table-wrap overflow-x-auto!" >
              <table className="w-full border-collapse text-sm settings-table">
                <thead>
                  <tr>
                    <th>Member</th>
                    <th>Phone</th>
                    <th>Email</th>
                    <th className="text-right settings-th-actions">Action</th>
                  </tr>
                </thead>
                <tbody>
                  {results.map((p) => {
                    const initials = `${(p.firstName || '')[0] || ''}${(p.lastName || '')[0] || ''}`.toUpperCase()
                    const fullName = [p.firstName, p.middleName, p.lastName].filter(Boolean).join(' ')
                    return (
                      <tr key={p.id}>
                        <td>
                          <div className="flex items-center gap-2">
                            <div className="flex items-center justify-center w-[30px] h-[30px] rounded-full bg-[linear-gradient(135deg,var(--color-accent-strong),#5c0e0e)] text-white text-[0.6875rem] font-bold shrink-0">
                              {initials}
                            </div>
                            <span className="font-medium text-[0.8125rem]">{fullName}</span>
                          </div>
                        </td>
                        <td className="text-[0.8125rem] text-ink-secondary">{p.tel || '—'}</td>
                        <td className="text-[0.8125rem] text-ink-secondary">{p.emailAddress || '—'}</td>
                        <td className="text-right settings-td-actions">
                          <button
                            className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong px-3 py-1.5 text-xs gap-1.5!"
                            
                            disabled={assigningId === p.id || createMut.isPending}
                            onClick={() => handleMakeDeacon(p)}
                          >
                            {assigningId === p.id ? (
                              <span className="inline-block w-[12px] h-[12px] border-2 border-[color:rgba(255,255,255,0.3)] border-t-white rounded-full animate-[spin_0.6s_linear_infinite]"/>
                            ) : (
                              <IconCheck />
                            )}
                            Make Deacon
                          </button>
                        </td>
                      </tr>
                    )
                  })}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </div>
    </div>
  )
}
