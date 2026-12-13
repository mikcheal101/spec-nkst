// Priority selector and expiry input for the announcement form.
import type { AnnouncementFormState } from './AnnouncementDialogs'

const PRIORITIES = ['LOW', 'MEDIUM', 'HIGH', 'URGENT']

interface AnnouncementScheduleFieldsProps {
  form: AnnouncementFormState
  setForm: (form: AnnouncementFormState) => void
}

export default function AnnouncementScheduleFields({ form, setForm }: AnnouncementScheduleFieldsProps) {
  return (
    <div className="grid min-w-0 gap-4 sm:grid-cols-5">
      <div className="flex min-w-0 flex-col gap-1.5 sm:col-span-3">
        <span className="text-sm font-medium text-ink">Priority</span>
        <div className="flex min-w-0 flex-wrap gap-1 rounded-md border border-line bg-surface-muted p-0.5" role="radiogroup" aria-label="Priority">
          {PRIORITIES.map((p) => (
            <button
              type="button"
              key={p}
              role="radio"
              aria-checked={form.priority === p}
              className={`min-w-0 shrink-0 whitespace-nowrap rounded px-2.5 py-1 text-xs font-medium seg-btn ${p === 'URGENT' ? 'text-danger' : p === 'HIGH' ? 'text-warning' : 'text-ink-secondary'} ${form.priority === p ? 'bg-accent text-on-accent active' : ''}`}
              onClick={() => setForm({ ...form, priority: p })}
            >
              {p}
            </button>
          ))}
        </div>
      </div>
      <div className="flex min-w-0 flex-col gap-1.5 sm:col-span-2">
        <label htmlFor="ann-expires">Expires At</label>
        <input id="ann-expires" type="datetime-local" value={form.expiresAt} onChange={(e) => setForm({ ...form, expiresAt: e.target.value })} />
      </div>
    </div>
  )
}
