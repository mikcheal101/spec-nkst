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
                className={`inline-flex items-center gap-1 rounded-pill bg-info-surface px-2.5 py-1 text-xs font-medium text-info role-chip ${active ? ' bg-accent text-on-accent active' : ''}`}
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
