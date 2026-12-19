import type { FormEvent } from 'react'
import { ArrowLeftIcon } from '../../components/icons'
import PermissionToggles from './PermissionToggles'
import type { RoleLike } from './permissionModel'

interface RoleEditFormProps {
  role: RoleLike
  roleName: string
  roleDesc: string
  selectedPerms: string[]
  canUpdate: boolean
  updatePending: boolean
  onTogglePerm: (perm: string) => void
  onSubmit: (e: FormEvent) => void
  onClose: () => void
}

export default function RoleEditForm({ role, roleName, roleDesc, selectedPerms, canUpdate, updatePending, onTogglePerm, onSubmit, onClose }: RoleEditFormProps) {
  return (
    <div className="rounded-card border border-line bg-surface shadow-card settings-panel">
      <div className="flex min-w-0 max-w-full flex-wrap items-center justify-between gap-3 border-b border-line px-5 py-4 settings-panel-header">
        <div className="flex min-w-0 items-center gap-3">
          <button type="button" className="inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2" onClick={onClose} title="Back" aria-label="Back">
            <ArrowLeftIcon size={18} />
          </button>
          <div>
            <h2 className="text-title-sm font-semibold tracking-title m-0">{role.name.replace(/_/g, ' ')}</h2>
            <p className="text-sm text-ink-secondary settings-panel-desc m-0!" >Edit role permissions</p>
          </div>
        </div>
        <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={onClose}>Cancel</button>
      </div>

      <form onSubmit={onSubmit} className="space-y-4 settings-edit-form">
        <div className="space-y-3 settings-edit-section">
          <div className="text-sm font-semibold text-ink settings-edit-section-title">Details</div>
          <div className="grid gap-4 sm:grid-cols-2 settings-edit-fields">
            <div className="flex flex-col gap-1.5">
              <label htmlFor="settings-role-name">Role Name <span className="text-danger">*</span></label>
              <input id="settings-role-name" value={roleName} disabled />
            </div>
            <div className="flex flex-col gap-1.5">
              <label htmlFor="settings-role-description">Description</label>
              <textarea id="settings-role-description" value={roleDesc} disabled rows={2} placeholder="Optional description" />
            </div>
          </div>
        </div>

        <div className="space-y-3 settings-edit-section">
          <div className="text-sm font-semibold text-ink settings-edit-section-title">Permissions</div>
          <div className="max-h-96 min-w-0 max-w-full overflow-y-auto perm-scroll max-h-perm!" >
            <PermissionToggles selected={selectedPerms} onToggle={onTogglePerm} />
          </div>
        </div>

        <div className="flex min-w-0 max-w-full flex-wrap justify-end gap-2 pt-2 settings-edit-bar">
          <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" disabled={updatePending || !canUpdate} title={!canUpdate ? 'No permission to update roles' : ''}>
            {updatePending ? 'Saving…' : 'Save Changes'}
          </button>
          <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={onClose}>Cancel</button>
        </div>
      </form>
    </div>
  )
}
