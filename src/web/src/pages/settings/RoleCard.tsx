import { EditIcon, LockIcon, TrashIcon } from '../../components/icons'
import { ACTION_ORDER, groupRolePermissions, permActionColor, type RoleLike } from './permissionModel'

interface RoleCardProps {
  role: RoleLike
  canUpdate: boolean
  canDelete: boolean
  onEdit: (role: RoleLike) => void
  onDelete: (role: RoleLike) => void
}

export default function RoleCard({ role, canUpdate, canDelete, onEdit, onDelete }: RoleCardProps) {
  const grouped = groupRolePermissions(role.permissions)
  return (
    <div className="rounded-card min-w-0 max-w-full border border-line bg-surface p-4 shadow-card settings-card">
      <div className="flex min-w-0 max-w-full flex-wrap items-start justify-between gap-2 settings-card-head">
        <div>
          <h2 className="text-sm font-semibold text-ink settings-card-name">{role.name.replace(/_/g, ' ')}</h2>
          {role.description && <p className="mt-1 text-xs text-ink-secondary settings-card-desc">{role.description}</p>}
        </div>
        <div className="mt-3 flex min-w-0 flex-wrap gap-2 settings-card-actions">
          {canUpdate && (
            <button type="button" className="inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2" onClick={() => onEdit(role)} title="Edit" aria-label="Edit">
              <EditIcon size={15} />
            </button>
          )}
          {canDelete && (
            <button type="button" className="inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 border-danger/30 text-danger hover:bg-danger-surface" onClick={() => onDelete(role)} title="Delete" aria-label="Delete">
              <TrashIcon size={15} />
            </button>
          )}
          {!canUpdate && !canDelete && (
            <span className="mt-3 text-xs font-medium text-warning settings-card-locked" title="No edit permissions">
              <LockIcon size={14} />
            </span>
          )}
        </div>
      </div>
      <div className="grid gap-4 grid-cols-perm-grid">
        {ACTION_ORDER.map((action) => {
          const resources = grouped[action]
          if (!resources?.length) return null
          return (
            <div key={action} className="flex min-w-0 flex-col gap-1.5">
              <div className="mb-0.5 border-b-heavy border-current/25 pb-1.5 text-label font-bold uppercase tracking-section" style={{ color: permActionColor[action] || 'var(--color-ink-secondary)' }}>
                {action.charAt(0).toUpperCase() + action.slice(1)}
              </div>
              <div className="flex flex-col gap-1">
                {resources.map((r) => <span key={r} className="break-words text-xs leading-snug text-ink-secondary">{r}</span>)}
              </div>
            </div>
          )
        })}
      </div>
    </div>
  )
}
