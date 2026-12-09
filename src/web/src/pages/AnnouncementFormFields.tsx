// Title and content inputs for the announcement form.
import type { AnnouncementFormState } from './AnnouncementDialogs'

interface AnnouncementFormFieldsProps {
  form: AnnouncementFormState
  setForm: (form: AnnouncementFormState) => void
}

export default function AnnouncementFormFields({ form, setForm }: AnnouncementFormFieldsProps) {
  return (
    <>
      <div className="flex flex-col gap-1.5">
        <label htmlFor="ann-title">Title <span className="text-danger">*</span></label>
        <input id="ann-title" value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} placeholder="e.g. Christmas Carol Service" autoFocus />
      </div>
      <div className="flex flex-col gap-1.5">
        <label htmlFor="ann-content">Content <span className="text-danger">*</span></label>
        <textarea id="ann-content" value={form.content} onChange={(e) => setForm({ ...form, content: e.target.value })} rows={4} placeholder="Write the announcement message…" />
      </div>
    </>
  )
}
