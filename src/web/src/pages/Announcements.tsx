import { useState, useEffect, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { showSuccessToast, showErrorToast, showConfirm } from '../shared/utils/swal'
import { useAuth } from '../context/AuthContext'
import { useAnnouncementsList, useCreateAnnouncement, useUpdateAnnouncement, useDeleteAnnouncement } from '../hooks/useAnnouncements'
import { useRolesList } from '../hooks/useRoles'
import Skeleton from '../shared/components/Skeleton'


interface Announcement {
  id: string
  title: string
  content: string
  priority: string
  expiresAt: string
  rolesAllowed: string[]
}

const PRIORITIES = ['LOW', 'MEDIUM', 'HIGH', 'URGENT']

const IconSearch = () => (
  <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><circle cx="11" cy="11" r="8"/><line x1="21" y1="21" x2="16.65" y2="16.65"/></svg>
)
const IconX = () => (
  <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>
)
const IconEye = () => (
  <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/></svg>
)
const IconEdit = () => (
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M17 3a2.828 2.828 0 1 1 4 4L7.5 20.5 2 22l1.5-5.5L17 3z"/></svg>
)
const IconTrash = () => (
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><polyline points="3 6 5 6 21 6"/><path d="M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6m3 0V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2"/><line x1="10" y1="11" x2="10" y2="17"/><line x1="14" y1="11" x2="14" y2="17"/></svg>
)
const IconMegaphone = () => (
  <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M3 11l18-5v12L3 14v-3z"/><path d="M11.6 16.8a3 3 0 1 1-5.8-1.6"/></svg>
)
const IconClose = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>
)

function formatDate(value?: string) {
  if (!value) return '—'
  const d = new Date(value)
  return isNaN(d.getTime()) ? value : d.toLocaleDateString()
}

export default function Announcements() {
  const { t } = useTranslation()
  const { hasPermission } = useAuth()
  const canCreate = hasPermission(['ANNOUNCEMENTS:CREATE'])
  const canView = hasPermission(['ANNOUNCEMENTS:READ','ANNOUNCEMENTS:VIEW'])
  const canUpdate = hasPermission(['ANNOUNCEMENTS:UPDATE'])
  const canDelete = hasPermission(['ANNOUNCEMENTS:DELETE'])

  const { data: announcementsData, isLoading: aLoading } = useAnnouncementsList()
  const { data: rolesData } = useRolesList()
  const createAnnMut = useCreateAnnouncement()
  const updateAnnMut = useUpdateAnnouncement()
  const deleteAnnMut = useDeleteAnnouncement()

  const announcements = Array.isArray(announcementsData) ? announcementsData as unknown as Announcement[] : []
  const roles = Array.isArray(rolesData) ? (rolesData as { name: string }[]).map((r) => r.name) : []
  const loading = aLoading

  const [query, setQuery] = useState('')
  const [showForm, setShowForm] = useState(false)
  const [editing, setEditing] = useState<Announcement | null>(null)
  const [viewing, setViewing] = useState<Announcement | null>(null)
  const [form, setForm] = useState({ title: '', content: '', priority: 'LOW', expiresAt: '', rolesAllowed: [] as string[] })
  const saving = createAnnMut.isPending || updateAnnMut.isPending

  useEffect(() => {
    if (!showForm && !viewing) return
    function onKeyDown(e: KeyboardEvent) {
      if (e.key === 'Escape') { closeForm(); closeView() }
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [showForm, viewing])

  function closeForm() {
    setShowForm(false)
    setEditing(null)
  }

  function openView(a: Announcement) {
    setViewing(a)
  }

  function closeView() {
    setViewing(null)
  }

  function openCreate() {
    setEditing(null)
    setForm({ title: '', content: '', priority: 'LOW', expiresAt: '', rolesAllowed: [] })
    setShowForm(true)
  }

  function openEdit(a: Announcement) {
    setEditing(a)
    setForm({
      title: a.title,
      content: a.content,
      priority: a.priority || 'LOW',
      expiresAt: a.expiresAt ? a.expiresAt.slice(0, 16) : '',
      rolesAllowed: a.rolesAllowed ?? [],
    })
    setShowForm(true)
  }

  function toggleRole(role: string) {
    setForm((prev) => ({
      ...prev,
      rolesAllowed: prev.rolesAllowed.includes(role)
        ? prev.rolesAllowed.filter((r) => r !== role)
        : [...prev.rolesAllowed, role],
    }))
  }

  async function handleSubmit(e: FormEvent) {
    e.preventDefault()
    if (!form.title.trim()) { showErrorToast(t('validation.requiredFields')); return }
    try {
      const payload = { title: form.title, content: form.content, priority: form.priority, expiresAt: form.expiresAt, rolesAllowed: form.rolesAllowed }
      if (editing) {
        await updateAnnMut.mutateAsync({ id: editing.id, data: payload })
        showSuccessToast('Announcement updated')
      } else {
        await createAnnMut.mutateAsync(payload)
        showSuccessToast('Announcement created')
      }
      closeForm()
    } catch (err) {
      showErrorToast(err instanceof Error ? err.message : 'Operation failed')
    }
  }

  async function handleDelete(a: Announcement) {
    const ok = await showConfirm({ title: 'Delete?', text: 'This cannot be undone.', danger: true })
    if (!ok) return
    try {
      await deleteAnnMut.mutateAsync(a.id)
      showSuccessToast('Announcement deleted')
    } catch (err) {
      showErrorToast(err instanceof Error ? err.message : 'Delete failed')
    }
  }

  const filtered = query.trim()
    ? announcements.filter((a) =>
        `${a.title} ${a.content} ${a.priority}`.toLowerCase().includes(query.toLowerCase()),
      )
    : announcements

  const priorityBadge = (priority: string) => (
    <span className={`inline-flex items-center gap-1 rounded-pill px-2.5 py-0.5 text-xs font-semibold whitespace-nowrap ${priority === 'HIGH' || priority === 'URGENT' ? ' bg-warning-surface text-warning' : ' border border-line bg-surface-muted text-ink-secondary'}`}>{priority}</span>
  )

  return (
    <div className="page space-y-6">
      <div className="page-header flex flex-wrap items-start justify-between gap-4">
        <div>
          <h2 className="page-title text-2xl font-semibold tracking-tight text-ink">Announcements</h2>
          <p className="mt-1 text-sm text-ink-secondary page-subtitle">Manage church announcements</p>
        </div>
        {canCreate && (
          <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-accent bg-accent text-on-accent shadow-sm hover:bg-accent-hover" onClick={openCreate}>
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round"><line x1="12" y1="5" x2="12" y2="19"/><line x1="5" y1="12" x2="19" y2="12"/></svg>
            <span>New Announcement</span>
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
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search announcements..." className="w-full pt-1.75 pr-8 pb-1.75 pl-8 border border-line rounded-[6px] bg-surface text-ink text-[0.8125rem] outline-none font-[inherit] transition-colors duration-150"onFocus={(e) => e.currentTarget.style.borderColor = 'var(--color-accent-strong)'}
            onBlur={(e) => e.currentTarget.style.borderColor = 'var(--color-line)'}
          />
          {query && (
            <button className="absolute right-1.5 top-1/2 -translate-y-1/2 flex items-center justify-center w-4.5 h-4.5 border-0 rounded-full bg-page text-ink-muted cursor-pointer p-0"onClick={() => setQuery('')}
              aria-label="Clear search"
            >
              <IconX />
            </button>
          )}
        </div>
        <span className="text-xs text-ink-muted whitespace-nowrap ml-auto">
          {filtered.length} announcement{filtered.length !== 1 ? 's' : ''}
        </span>
      </div>

      {loading && (
        <div className="overflow-x-auto settings-table-wrap">
          <Skeleton.Table rows={5} cols={5} />
        </div>
      )}

      {!loading && filtered.length === 0 && (
        <div className="text-center px-4 py-16 text-ink-muted text-sm">
          {query ? 'No announcements match your search' : 'No announcements found'}
        </div>
      )}

      {!loading && filtered.length > 0 && (
        <div className="overflow-x-auto settings-table-wrap overflow-x-auto!" >
          <table className="w-full border-collapse text-sm settings-table">
            <thead>
              <tr>
                <th>Title</th>
                <th>Content</th>
                <th>Priority</th>
                <th>Expires</th>
                <th className="text-right settings-th-actions">Actions</th>
              </tr>
            </thead>
            <tbody>
              {filtered.map((a) => (
                <tr key={a.id}>
                  <td>
                    <div className="flex items-center gap-2.5">
                      <div className="flex items-center justify-center w-[34px] h-[34px] rounded-full bg-[linear-gradient(135deg,var(--color-accent-strong),#5c0e0e)] text-white shrink-0">
                        <IconMegaphone />
                      </div>
                      <div className="font-semibold text-sm">{a.title}</div>
                    </div>
                  </td>
                  <td className="text-[0.8125rem] text-ink-secondary">
                    <span className="max-w-[16rem] truncate max-w-[340px]!"  title={a.content}>
                      {a.content.length > 80 ? a.content.slice(0, 80) + '…' : a.content}
                    </span>
                  </td>
                  <td className="text-[0.8125rem]">{priorityBadge(a.priority)}</td>
                  <td className="text-[0.8125rem] text-ink-secondary whitespace-nowrap">{formatDate(a.expiresAt)}</td>
                  <td className="text-right settings-td-actions">
                    <div className="flex items-center gap-1">
                      {canView && (
                        <button className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink" data-tooltip="View" aria-label="View" onClick={() => openView(a)}>
                          <IconEye />
                        </button>
                      )}
                      {canUpdate && (
                        <button className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink" data-tooltip="Edit" aria-label="Edit" onClick={() => openEdit(a)}>
                          <IconEdit />
                        </button>
                      )}
                      {canDelete && (
                        <button className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink border-danger/30 text-danger hover:bg-danger-surface" data-tooltip="Delete" aria-label="Delete" onClick={() => handleDelete(a)}>
                          <IconTrash />
                        </button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {showForm && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/50 p-4 dialog-overlay" onClick={closeForm}>
          <div className="w-full max-w-lg rounded-card border border-line bg-surface p-6 shadow-overlay max-w-3xl max-w-2xl announcement-dialog" role="dialog" aria-modal="true" aria-label={editing ? 'Edit Announcement' : 'New Announcement'} onClick={(e) => e.stopPropagation()}>
            <header className="flex items-start justify-between gap-4 border-b border-line px-6 py-4">
              <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-accent/10 text-accent-strong">
                <IconMegaphone />
              </div>
              <div className="text-sm text-ink-secondary">
                <h3>{editing ? 'Edit Announcement' : 'New Announcement'}</h3>
                <p className="text-xs text-ink-muted">
                  {editing ? 'Update the announcement details below.' : 'Share an update with your congregation.'}
                </p>
              </div>
              <button type="button" className="inline-flex h-8 w-8 items-center justify-center rounded-md text-ink-muted hover:bg-surface-muted hover:text-ink" onClick={closeForm} aria-label="Close"><IconClose /></button>
            </header>

            <form onSubmit={handleSubmit}>
              <div className="space-y-4 px-6 py-5">
                <div className="flex flex-col gap-1.5">
                  <label htmlFor="ann-title">Title <span className="text-danger">*</span></label>
                  <input id="ann-title" value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} placeholder="e.g. Christmas Carol Service" autoFocus />
                </div>

                <div className="flex flex-col gap-1.5">
                  <label htmlFor="ann-content">Content <span className="text-danger">*</span></label>
                  <textarea id="ann-content" value={form.content} onChange={(e) => setForm({ ...form, content: e.target.value })} rows={4} placeholder="Write the announcement message…" />
                </div>

                <div className="grid gap-4 sm:grid-cols-2">
                  <div className="flex flex-col gap-1.5">
                    <span className="text-sm font-medium text-ink">Priority</span>
                    <div className="inline-flex rounded-md border border-line bg-surface-muted p-0.5" role="radiogroup" aria-label="Priority">
                      {PRIORITIES.map((p) => (
                        <button
                          type="button"
                          key={p}
                          role="radio"
                          aria-checked={form.priority === p}
                          className={`rounded px-2.5 py-1 text-xs font-medium seg-btn ${p === 'URGENT' ? 'text-danger' : p === 'HIGH' ? 'text-warning' : 'text-ink-secondary'} ${form.priority === p ? 'bg-accent text-on-accent active' : ''}`}
                          onClick={() => setForm({ ...form, priority: p })}
                        >
                          {p}
                        </button>
                      ))}
                    </div>
                  </div>
                  <div className="flex flex-col gap-1.5">
                    <label htmlFor="ann-expires">Expires At</label>
                    <input id="ann-expires" type="datetime-local" value={form.expiresAt} onChange={(e) => setForm({ ...form, expiresAt: e.target.value })} />
                  </div>
                </div>

                <div className="flex flex-col gap-1.5">
                  <span className="text-sm font-medium text-ink">Visible to Roles</span>
                  {roles.length === 0 ? (
                    <p className="text-xs text-ink-muted">No roles available.</p>
                  ) : (
                    <div className="flex flex-wrap items-center gap-2">
                      {roles.map((role) => {
                        const active = form.rolesAllowed.includes(role)
                        return (
                          <button
                            type="button"
                            key={role}
                            aria-pressed={active}
                            className={`inline-flex items-center gap-1 rounded-pill bg-info-surface px-2.5 py-1 text-xs font-medium text-info role-chip ${active ? ' bg-accent text-on-accent active' : ''}`}
                            onClick={() => toggleRole(role)}
                          >
                            {role}
                          </button>
                        )
                      })}
                    </div>
                  )}
                </div>
              </div>

              <footer className="flex justify-end gap-2 border-t border-line px-6 py-4">
                <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={closeForm} disabled={saving}>{t('common.cancel')}</button>
                <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" disabled={saving}>
                  {saving && <span className="inline-block h-4 w-4 animate-spin rounded-full border-2 border-current border-t-transparent mf-spinner mr-1.5!"  />}
                  {saving ? t('common.loading') : (editing ? 'Save Changes' : t('common.save'))}
                </button>
              </footer>
            </form>
          </div>
        </div>
      )}

      {viewing && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/50 p-4 dialog-overlay" onClick={closeView}>
          <div className="w-full max-w-lg rounded-card border border-line bg-surface p-6 shadow-overlay max-w-3xl max-w-2xl announcement-dialog" role="dialog" aria-modal="true" aria-label={viewing.title} onClick={(e) => e.stopPropagation()}>
            <header className="flex items-start justify-between gap-4 border-b border-line px-6 py-4">
              <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-accent/10 text-accent-strong">
                <IconMegaphone />
              </div>
              <div className="text-sm text-ink-secondary">
                <h3>{viewing.title}</h3>
                <p className="text-xs text-ink-muted">Announcement details</p>
              </div>
              <button type="button" className="inline-flex h-8 w-8 items-center justify-center rounded-md text-ink-muted hover:bg-surface-muted hover:text-ink" onClick={closeView} aria-label="Close"><IconClose /></button>
            </header>

            <div className="space-y-4 px-6 py-5">
              <div className="text-xs text-ink-muted">{priorityBadge(viewing.priority)}</div>

              <div className="space-y-2">
                <span className="text-sm font-medium text-ink">Content</span>
                <p className="whitespace-pre-wrap text-sm text-ink-secondary">{viewing.content}</p>
              </div>

              <div className="space-y-2">
                <span className="text-sm font-medium text-ink">Expires</span>
                <p className="whitespace-pre-wrap text-sm text-ink-secondary">{formatDate(viewing.expiresAt)}</p>
              </div>

              <div className="space-y-2">
                <span className="text-sm font-medium text-ink">Visible to Roles</span>
                {viewing.rolesAllowed?.length ? (
                  <div className="flex flex-wrap items-center gap-2">
                    {viewing.rolesAllowed.map((r) => <span key={r} className="inline-flex items-center rounded-pill bg-surface-muted px-2.5 py-0.5 text-xs font-medium text-ink-secondary">{r}</span>)}
                  </div>
                ) : (
                  <p className="text-xs text-ink-muted">All roles</p>
                )}
              </div>
            </div>

            <footer className="flex justify-end gap-2 border-t border-line px-6 py-4">
              <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" onClick={closeView}>Done</button>
            </footer>
          </div>
        </div>
      )}
    </div>
  )
}
