// Priority selector and expiry input for the announcement form.
import type { AnnouncementFormState } from './AnnouncementDialogs'

const PRIORITIES = ['LOW', 'MEDIUM', 'HIGH', 'URGENT']

interface AnnouncementScheduleFieldsProps {
  form: AnnouncementFormState
  setForm: (form: AnnouncementFormState) => void
}

export default function AnnouncementScheduleFields({ form, setForm }: AnnouncementScheduleFieldsProps) {
  return (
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
  )
}
