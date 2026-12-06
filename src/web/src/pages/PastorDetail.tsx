import { useState, useRef, useEffect } from 'react'
import { useParams, useNavigate } from 'react-router-dom'
import toast from 'react-hot-toast'
import { usePastor, useUpdatePastor, useDeletePastor, usePastorRoles, usePeopleList } from '../hooks/usePeople'
import { useAllChurches } from '../hooks/useChurches'
import ConfirmDialog from '../shared/components/ConfirmDialog'
import Skeleton from '../shared/components/Skeleton'
import type { Person } from '../services/api'
import {
  SearchIcon,
  XIcon,
  CheckIcon,
  EditIcon,
  TrashIcon,
  ArrowLeftIcon,
  MailIcon,
  PhoneIcon,
  UserIcon,
  FacebookBrandIcon,
  PagingPrevIcon,
  PagingNextIcon,
} from '../components/icons'

interface EditForm {
  pastorRoleId: number | ''; churchId: number | ''; memberId: number | ''
}

export default function PastorDetail() {
  const { id } = useParams<{ id: string }>()
  const navigate = useNavigate()

  const { data: pastor, isLoading } = usePastor(id)
  const { data: roles = [] } = usePastorRoles()
  const { data: churchPage } = useAllChurches()
  const churches = churchPage?.content ?? []
  const updateMut = useUpdatePastor()
  const deleteMut = useDeletePastor()

  const [showEdit, setShowEdit] = useState(false)
  const [editForm, setEditForm] = useState<EditForm>({
    pastorRoleId: '', churchId: '', memberId: '',
  })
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

  function selectMember(m: Person) {
    setEditForm({ ...editForm, memberId: Number(m.id) })
    setMemberSearch(`${m.firstName} ${m.lastName}`)
    setShowMemberDropdown(false)
  }

  function openEdit() {
    if (!pastor) return
    setEditForm({
      pastorRoleId: pastor.pastorRoleId ?? '',
      churchId: pastor.church?.id ? Number(pastor.church.id) : '',
      memberId: Number(pastor.id),
    })
    setMemberSearch(`${pastor.firstName} ${pastor.lastName}`)
    setShowEdit(true)
  }

  async function handleEdit(e: React.FormEvent) {
    e.preventDefault()
    if (!pastor) return
    try {
      const payload = {
        memberId: editForm.memberId !== '' ? Number(editForm.memberId) : undefined,
        pastorRoleId: editForm.pastorRoleId !== '' ? Number(editForm.pastorRoleId) : undefined,
        churchId: editForm.churchId !== '' ? Number(editForm.churchId) : undefined,
      }
      if (!payload.memberId) { toast.error('Please select a member'); return }
      if (!payload.pastorRoleId) { toast.error('Pastor role is required'); return }
      if (!payload.churchId) { toast.error('Church is required'); return }
      await updateMut.mutateAsync({
        id: String(pastor.id),
        data: payload as { memberId: number; pastorRoleId: number; churchId: number },
      })
      toast.success('Pastor updated')
      setShowEdit(false)
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Failed to update')
    }
  }

  const [deleteTarget, setDeleteTarget] = useState(false)
  async function handleDelete() {
    if (!pastor) return
    try {
      await deleteMut.mutateAsync(String(pastor.id))
      toast.success('Pastor deleted')
      navigate('/pastors', { replace: true })
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Failed to delete')
    }
    setDeleteTarget(false)
  }

  if (isLoading) {
    return (
      <div className="page space-y-6">
        <div className="rounded-card border border-line bg-surface p-6 shadow-card cd-hero">
          <div className="flex flex-wrap items-start justify-between gap-4 cd-hero-top">
            <Skeleton.Circle size={64} />
            <div className="flex-1">
              <Skeleton width="200px" height={24} className="mb-2"/>
              <Skeleton width="120px" height={16} />
            </div>
          </div>
          <div className="h-px bg-line my-5 mx-0"/>
          <div className="grid gap-3 sm:grid-cols-2">
            {[1,2,3,4,5].map((i) => (
              <div key={i} className="rounded-md border border-line bg-surface-muted p-3">
                <Skeleton width="100%" height={14} />
              </div>
            ))}
          </div>
        </div>
        <Skeleton.Table rows={5} cols={3} />
      </div>
    )
  }

  if (!pastor) {
    return (
      <div className="space-y-6">
        <div className="p-6 text-center text-sm text-ink-muted cd-empty">
          <h1>Pastor not found</h1>
          <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={() => navigate('/pastors')}>
            <ArrowLeftIcon size={16} /> Back to Pastors
          </button>
        </div>
      </div>
    )
  }

  const initials = `${pastor.firstName.charAt(0)}${pastor.lastName.charAt(0)}`

  return (
    <div className="space-y-6">
      <nav aria-label="Breadcrumb" className="flex flex-wrap items-center gap-2 text-xs text-ink-muted cd-breadcrumb">
        <button className="text-info hover:underline cd-breadcrumb-link" onClick={() => navigate('/pastors')}>
          <ArrowLeftIcon size={16} /> Pastors
        </button>
        <span className="text-line-strong cd-breadcrumb-sep">/</span>
        <span className="font-medium text-ink cd-breadcrumb-current">{pastor.firstName} {pastor.lastName}</span>
      </nav>

      <div className="rounded-card border border-line bg-surface p-6 shadow-card cd-hero">
        <div className="flex flex-wrap items-start justify-between gap-4 cd-hero-top">
          <div className="flex h-12 w-12 items-center justify-center rounded-full bg-accent/10 text-xl text-accent-strong cd-hero-avatar">
            {initials}
          </div>
          <div className="flex-1">
            <h1 className="text-xl font-semibold text-ink cd-hero-title">
              {pastor.firstName} {pastor.middleName ? `${pastor.middleName} ` : ''}{pastor.lastName}
            </h1>
            <span className="inline-flex items-center rounded-pill bg-info-surface px-2.5 py-0.5 text-xs font-semibold text-info cd-hero-badge">{pastor.position || 'Pastor'}</span>
          </div>
          <div className="flex flex-wrap gap-2 cd-hero-actions">
            <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted px-3 py-1.5 text-xs" onClick={openEdit}>
              <EditIcon size={14} /> Edit
            </button>
            <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted px-3 py-1.5 text-xs text-danger!"  onClick={() => setDeleteTarget(true)}>
              <TrashIcon size={14} /> Delete
            </button>
          </div>
        </div>

        <div className="h-px bg-line my-5 mx-0"/>

        <div className="grid gap-3 sm:grid-cols-2">
          <div className="rounded-md border border-line bg-surface-muted p-3">
            <div className="mb-1 text-ink-muted"><MailIcon size={14} /></div>
            <div>
              <div className="text-label font-semibold uppercase tracking-wide text-ink-muted cd-hero-meta-label">Email</div>
              <div className="mt-0.5 text-sm font-medium text-ink cd-hero-meta-value">{pastor.email || '—'}</div>
            </div>
          </div>
          <div className="rounded-md border border-line bg-surface-muted p-3">
            <div className="mb-1 text-ink-muted"><PhoneIcon size={14} /></div>
            <div>
              <div className="text-label font-semibold uppercase tracking-wide text-ink-muted cd-hero-meta-label">Phone</div>
              <div className="mt-0.5 text-sm font-medium text-ink cd-hero-meta-value">{pastor.phoneNumber || '—'}</div>
            </div>
          </div>
          <div className="rounded-md border border-line bg-surface-muted p-3">
            <div className="mb-1 text-ink-muted"><UserIcon size={14} /></div>
            <div>
              <div className="text-label font-semibold uppercase tracking-wide text-ink-muted cd-hero-meta-label">Gender</div>
              <div className="mt-0.5 text-sm font-medium text-ink cd-hero-meta-value">{pastor.gender || '—'}</div>
            </div>
          </div>
          <div className="rounded-md border border-line bg-surface-muted p-3">
            <div className="mb-1 text-ink-muted"><UserIcon size={14} /></div>
            <div>
              <div className="text-label font-semibold uppercase tracking-wide text-ink-muted cd-hero-meta-label">Role</div>
              <div className="mt-0.5 text-sm font-medium text-ink cd-hero-meta-value">{pastor.position || '—'}</div>
            </div>
          </div>
          <div className="rounded-md border border-line bg-surface-muted p-3">
            <div className="mb-1 text-ink-muted"><FacebookBrandIcon size={14} /></div>
            <div>
              <div className="text-label font-semibold uppercase tracking-wide text-ink-muted cd-hero-meta-label">Church</div>
              <div className="mt-0.5 text-sm font-medium text-ink cd-hero-meta-value">{pastor.church?.name || '—'}</div>
            </div>
          </div>
        </div>
      </div>

      {showEdit && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/60 p-4 backdrop-blur-sm mf-overlay" onClick={() => setShowEdit(false)}>
          <div className="flex max-h-dialog w-full min-w-0 max-w-3xl flex-col overflow-hidden rounded-card border border-line bg-surface shadow-overlay mf-dialog" role="dialog" aria-modal="true" aria-label="Edit Pastor" onClick={(e) => e.stopPropagation()}>
            <div className="flex items-start justify-between gap-4 border-b border-line px-6 py-4 mf-header">
              <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-accent/10 text-accent-strong"><UserIcon size={14} /></div>
              <div className="text-sm text-ink-secondary">
                <h2 className="text-lg font-semibold text-ink">Edit Pastor</h2>
                <p className="text-xs text-ink-muted">Update pastor information</p>
              </div>
              <button aria-label="Close" className="inline-flex h-8 w-8 items-center justify-center rounded-md text-ink-muted hover:bg-surface-muted hover:text-ink mf-close" onClick={() => setShowEdit(false)}><XIcon size={13} /></button>
            </div>
            <form className="mf-form flex min-h-0 flex-1 flex-col" onSubmit={handleEdit}>
              <div className="mf-body min-w-0 flex-1 overflow-y-auto px-6 py-5">
                <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
                  <h3 className="text-base font-semibold text-ink"><UserIcon size={14} /> Link to Member</h3>
                  <p className="text-xs text-ink-muted mb-3">
                    Search for a member to update this pastor&apos;s personal details.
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
                        <div className="absolute z-30 mt-1 max-h-60 w-full overflow-y-auto rounded-md border border-line bg-surface shadow-overlay">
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
                                  <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted text-compact! leading-none! px-1.5! py-0.5!"  disabled={memberPage === 0} onClick={(e) => { e.preventDefault(); setMemberPage(p => p - 1) }} aria-label="Previous page"><PagingPrevIcon size={14} /></button>
                                  <span className="text-compact text-ink-muted whitespace-nowrap">{memberPage + 1} / {memberTotalPages}</span>
                                  <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted text-compact! leading-none! px-1.5! py-0.5!"  disabled={memberPage >= memberTotalPages - 1} onClick={(e) => { e.preventDefault(); setMemberPage(p => p + 1) }} aria-label="Next page"><PagingNextIcon size={14} /></button>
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
                  <h3 className="text-base font-semibold text-ink">Pastor Details</h3>
                  <div className="grid gap-4 sm:grid-cols-2">
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label">Pastor Role</label>
                      <select className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" value={editForm.pastorRoleId} onChange={(e) => setEditForm({ ...editForm, pastorRoleId: e.target.value ? Number(e.target.value) : '' })}>
                        <option value="">Select role…</option>
                        {roles.map((r) => <option key={r.id} value={r.id}>{r.name}</option>)}
                      </select>
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label">Church</label>
                      <select className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" value={editForm.churchId} onChange={(e) => setEditForm({ ...editForm, churchId: e.target.value ? Number(e.target.value) : '' })}>
                        <option value="">Select church…</option>
                        {churches.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
                      </select>
                    </div>
                  </div>
                </div>
              </div>
              <div className="flex items-center justify-end gap-2 border-t border-line px-6 py-4 mf-footer">
                <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium mf-btn border-line-strong bg-surface text-ink-secondary hover:bg-surface-muted mf-btn-cancel" onClick={() => setShowEdit(false)}><XIcon size={13} /> Cancel</button>
                <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium mf-btn bg-accent text-on-accent hover:bg-accent-hover mf-btn-save" disabled={updateMut.isPending}>
                  {updateMut.isPending && <span className="inline-block h-4 w-4 animate-spin rounded-full border-2 border-current border-t-transparent mf-spinner" />}
                  {updateMut.isPending ? 'Saving...' : <><CheckIcon size={14} /> Save Changes</>}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      <ConfirmDialog
        open={deleteTarget}
        title="Delete this pastor?"
        message="This action cannot be undone. The pastor will be permanently removed from the system."
        onConfirm={handleDelete}
        onCancel={() => setDeleteTarget(false)}
        danger
        loading={deleteMut.isPending}
      />
    </div>
  )
}
