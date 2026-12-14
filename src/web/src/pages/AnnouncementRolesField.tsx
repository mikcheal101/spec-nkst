// Role visibility chips for the announcement form.
import type { AnnouncementFormState } from './AnnouncementDialogs'

interface AnnouncementRolesFieldProps {
  form: AnnouncementFormState
  roles: string[]
  onToggleRole: (role: string) => void
}

export default function AnnouncementRolesField({ form, roles, onToggleRole }: AnnouncementRolesFieldProps) {
  return (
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
                className={`inline-flex items-center gap-1 rounded-pill px-2.5 py-1 text-xs font-medium role-chip border ${active ? 'bg-accent-strong text-on-accent border-accent-strong active' : 'bg-info-surface text-info border-transparent'}`}
                onClick={() => onToggleRole(role)}
              >
                {role}
              </button>
            )
          })}
        </div>
      )}
    </div>
  )
}
