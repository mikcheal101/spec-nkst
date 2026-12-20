import { useState, useEffect, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { showSuccessToast, showErrorToast, showConfirm } from '../shared/utils/swal'
import { useAuth } from '../context/AuthContext'
import { useAnnouncementsList, useCreateAnnouncement, useUpdateAnnouncement, useDeleteAnnouncement } from '../hooks/useAnnouncements'
import { useMemberTier } from '../hooks/useMemberTier'
import { useRolesList } from '../hooks/useRoles'
import Skeleton from '../shared/components/Skeleton'
import AnnouncementsTable, { type Announcement } from './AnnouncementsTable'
import type { AnnouncementFormState } from './AnnouncementDialogs'
import AnnouncementsTierNotice from './AnnouncementsTierNotice'
import AnnouncementsToolbar from './AnnouncementsToolbar'
import AnnouncementsHeader from './AnnouncementsHeader'
import AnnouncementsDialogsHost from './AnnouncementsDialogsHost'

// Backend audiences: `all`, `targeted`, `communicant-only`. Missing
// audience backfills to `all`. Guest sees `all` only. Standard Member
// never sees `communicant-only`. Unknown tier shows server results.
function audienceVisible(audience: string | undefined, canSeeTargeted: boolean, canSeeCommunicantOnly: boolean, tierKnown: boolean): boolean {
  if (!tierKnown) return true
  const a = (audience ?? 'all').toLowerCase()
  if (a === 'communicant-only') return canSeeCommunicantOnly
  if (a === 'targeted') return canSeeTargeted
  return true
}

export default function Announcements() {
  const { t } = useTranslation()
  const { hasPermission } = useAuth()
  const canCreate = hasPermission(['ANNOUNCEMENTS:CREATE'])
  const canView = hasPermission(['ANNOUNCEMENTS:READ','ANNOUNCEMENTS:VIEW'])
  const canUpdate = hasPermission(['ANNOUNCEMENTS:UPDATE'])
  const canDelete = hasPermission(['ANNOUNCEMENTS:DELETE'])
  // GET /roles is authorized by can_view_roles (ROLES:VIEW); skip it otherwise.
  const canViewRoles = hasPermission('ROLES:VIEW')

  const { data: announcementsData, isLoading: aLoading } = useAnnouncementsList()
  const { data: rolesData } = useRolesList({ enabled: canViewRoles })
  const createAnnMut = useCreateAnnouncement()
  const updateAnnMut = useUpdateAnnouncement()
  const deleteAnnMut = useDeleteAnnouncement()

  const announcements = Array.isArray(announcementsData) ? announcementsData as unknown as Announcement[] : []
  // A cached QueryObserver still returns data after revocation: never consume
  // the role list without ROLES:VIEW, even when it is cached.
  const roles = canViewRoles && Array.isArray(rolesData) ? (rolesData as { name: string }[]).map((r) => r.name) : []
  const loading = aLoading
  const tier = useMemberTier()
  const tierKnown = tier.effectiveTier !== null
  const tierVisible = announcements.filter((a) => audienceVisible(a.audience, tier.canSeeTargeted, tier.canSeeCommunicantOnly, tierKnown))
  const hiddenCount = announcements.length - tierVisible.length

  const [query, setQuery] = useState('')
  const [showForm, setShowForm] = useState(false)
  const [editing, setEditing] = useState<Announcement | null>(null)
  const [viewing, setViewing] = useState<Announcement | null>(null)
  const [form, setForm] = useState<AnnouncementFormState>({ title: '', content: '', priority: 'LOW', expiresAt: '', rolesAllowed: [] })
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
    ? tierVisible.filter((a) =>
        `${a.title} ${a.content} ${a.priority}`.toLowerCase().includes(query.toLowerCase()),
      )
    : tierVisible

  return (
    <div className="page space-y-6">
      <AnnouncementsHeader canCreate={canCreate} onCreate={openCreate} />
      <AnnouncementsTierNotice tierKnown={tierKnown} tier={tier} hiddenCount={hiddenCount} />
      <AnnouncementsToolbar query={query} setQuery={setQuery} filteredCount={filtered.length} />

      {loading && (
        <div className="overflow-x-auto settings-table-wrap" tabIndex={0} role="region" aria-label="Announcements loading">
          <Skeleton.Table rows={5} cols={5} />
        </div>
      )}

      {!loading && filtered.length === 0 && (
        <div className="text-center px-4 py-16 text-ink-muted text-sm">
          {query ? 'No announcements match your search' : 'No announcements found'}
        </div>
      )}

      {!loading && filtered.length > 0 && (
        <AnnouncementsTable
          announcements={filtered}
          canView={canView}
          canUpdate={canUpdate}
          canDelete={canDelete}
          onView={openView}
          onEdit={openEdit}
          onDelete={(a) => { void handleDelete(a) }}
        />
      )}

      <AnnouncementsDialogsHost
        showForm={showForm}
        editing={editing}
        form={form}
        roles={roles}
        saving={saving}
        viewing={viewing}
        setForm={setForm}
        onToggleRole={toggleRole}
        onSubmit={(e) => { void handleSubmit(e) }}
        onCloseForm={closeForm}
        onCloseView={closeView}
      />
    </div>
  )
}
