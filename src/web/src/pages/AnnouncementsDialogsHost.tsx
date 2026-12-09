import type { Dispatch, FormEvent, SetStateAction } from 'react'
import { AnnouncementFormDialog, AnnouncementViewDialog, type AnnouncementFormState } from './AnnouncementDialogs'
import type { Announcement } from './AnnouncementsTable'

interface AnnouncementsDialogsHostProps {
  showForm: boolean
  editing: Announcement | null
  form: AnnouncementFormState
  roles: string[]
  saving: boolean
  viewing: Announcement | null
  setForm: Dispatch<SetStateAction<AnnouncementFormState>>
  onToggleRole: (role: string) => void
  onSubmit: (e: FormEvent) => void
  onCloseForm: () => void
  onCloseView: () => void
}

export default function AnnouncementsDialogsHost({
  showForm,
  editing,
  form,
  roles,
  saving,
  viewing,
  setForm,
  onToggleRole,
  onSubmit,
  onCloseForm,
  onCloseView,
}: AnnouncementsDialogsHostProps) {
  return (
    <>
      {showForm && (
        <AnnouncementFormDialog
          editing={editing}
          form={form}
          roles={roles}
          saving={saving}
          setForm={setForm}
          onToggleRole={onToggleRole}
          onSubmit={onSubmit}
          onClose={onCloseForm}
        />
      )}
      {viewing && (
        <AnnouncementViewDialog announcement={viewing} onClose={onCloseView} />
      )}
    </>
  )
}
