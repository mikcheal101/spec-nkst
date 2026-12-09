import type { FormEvent } from 'react'
import type { Announcement } from './AnnouncementsTable'
import AnnouncementDialogShell from './AnnouncementDialogShell'
import AnnouncementFormFields from './AnnouncementFormFields'
import AnnouncementFormFooter from './AnnouncementFormFooter'
import AnnouncementRolesField from './AnnouncementRolesField'
import AnnouncementScheduleFields from './AnnouncementScheduleFields'
import AnnouncementViewBody from './AnnouncementViewBody'

export interface AnnouncementFormState {
  title: string
  content: string
  priority: string
  expiresAt: string
  rolesAllowed: string[]
}

interface AnnouncementFormDialogProps {
  editing: Announcement | null
  form: AnnouncementFormState
  roles: string[]
  saving: boolean
  setForm: (form: AnnouncementFormState) => void
  onToggleRole: (role: string) => void
  onSubmit: (e: FormEvent) => void
  onClose: () => void
}

export function AnnouncementFormDialog({
  editing,
  form,
  roles,
  saving,
  setForm,
  onToggleRole,
  onSubmit,
  onClose,
}: AnnouncementFormDialogProps) {
  return (
    <AnnouncementDialogShell
      label={editing ? 'Edit Announcement' : 'New Announcement'}
      title={editing ? 'Edit Announcement' : 'New Announcement'}
      subtitle={editing ? 'Update the announcement details below.' : 'Share an update with your congregation.'}
      onClose={onClose}
    >
      <form onSubmit={onSubmit}>
        <div className="space-y-4 px-6 py-5">
          <AnnouncementFormFields form={form} setForm={setForm} />
          <AnnouncementScheduleFields form={form} setForm={setForm} />
          <AnnouncementRolesField form={form} roles={roles} onToggleRole={onToggleRole} />
        </div>
        <AnnouncementFormFooter editing={editing} saving={saving} onClose={onClose} />
      </form>
    </AnnouncementDialogShell>
  )
}

interface AnnouncementViewDialogProps {
  announcement: Announcement
  onClose: () => void
}

export function AnnouncementViewDialog({ announcement: viewing, onClose }: AnnouncementViewDialogProps) {
  return (
    <AnnouncementDialogShell
      label={viewing.title}
      title={viewing.title}
      subtitle="Announcement details"
      onClose={onClose}
    >
      <AnnouncementViewBody announcement={viewing} />
      <footer className="flex justify-end gap-2 border-t border-line px-6 py-4">
        <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" onClick={onClose}>Done</button>
      </footer>
    </AnnouncementDialogShell>
  )
}
