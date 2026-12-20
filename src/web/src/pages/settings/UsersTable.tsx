import { useTranslation } from 'react-i18next'
import { ClearIcon } from '../../components/icons'
import type { RoleLike } from './permissionModel'
import type { UserRow } from './userModel'

interface UsersTableProps {
  users: UserRow[]
  roles: RoleLike[]
  canManageUsers: boolean
  canAssignRoles: boolean
  /** GET /roles authority (ROLES:VIEW). Without it the assign select has no options. */
  canListRoles: boolean
  canManageUserAccounts: boolean
  assignPending: boolean
  resetPending: boolean
  onAssign: (user: any, role: string) => void
  onRevoke: (user: any, role: string) => void
  onStatus: (user: any, status: string) => void
  onResetCredential: (user: any) => void
}

export default function UsersTable({ users, roles, canManageUsers, canAssignRoles, canListRoles, canManageUserAccounts, assignPending, resetPending, onAssign, onRevoke, onStatus, onResetCredential }: UsersTableProps) {
  const { t } = useTranslation()
  return (
    <div className="min-w-0 max-w-full overflow-x-auto settings-table-wrap">
      <table className="w-full border-collapse text-sm settings-table">
        <thead>
          <tr>
            <th>User</th>
            <th>Roles</th>
            <th>Status</th>
            <th className="text-right settings-th-actions">Actions</th>
          </tr>
        </thead>
        <tbody>
          {users.length === 0 && (
            <tr><td colSpan={4} className="text-center p-8! text-ink-muted!" >{t('churchUsers.noUsers')}</td></tr>
          )}
          {users.map((u) => {
            const { isSuperAdmin, isRoot } = u
            return (
              <tr key={u.id}>
                <td>
                  <div className="flex items-center gap-2 settings-user-cell">
                    <span className="flex h-8 w-8 items-center justify-center rounded-full bg-accent/10 text-xs font-bold text-accent-strong settings-user-avatar">{u.initial}</span>
                    <div>
                      <div>{u.username}</div>
                      {isSuperAdmin && <div className="text-note text-warning">{isRoot ? 'Root Super Admin (immutable)' : 'Super Admin - safeguards apply'}</div>}
                    </div>
                  </div>
                </td>
                <td>
                  <div className="flex gap-1 flex-wrap">
                    {(u.roles).map((r) => (
                      <span key={r} className="inline-flex items-center gap-1 rounded-pill px-2.5 py-0.5 text-xs font-semibold whitespace-nowrap border border-line bg-surface-muted text-ink-secondary inline-flex! gap-1! items-center!" >
                        {r}
                        {canManageUsers && !isRoot && <button type="button" className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 size-4.5!"  title={`Revoke ${r}`} aria-label={`Revoke ${r}`} disabled={!canAssignRoles} onClick={() => onRevoke(u, r)}><ClearIcon size={12} /></button>}
                      </span>
                    ))}
                  </div>
                </td>
                <td><span className={`settings-status inline-flex items-center rounded-pill px-2 py-0.5 text-xs font-semibold ${u.isActive ? 'is-active bg-success-surface text-success' : 'is-inactive bg-surface-muted text-ink-muted'}`}>{u.status}</span></td>
                <td className="text-right settings-td-actions">
                  <div className="flex min-w-0 max-w-full flex-wrap gap-2">
                    <select className="min-w-0 max-w-full rounded-md border border-line-strong bg-surface px-2 py-1.5 text-xs text-ink focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25" aria-label={`Assign role to ${u.username}`} defaultValue="" onChange={(e) => { const v=e.target.value; if(v){ onAssign(u,v); e.currentTarget.value=''} }} disabled={!canAssignRoles || !canListRoles || isRoot || assignPending} title={!canListRoles ? 'Role list requires ROLES:VIEW' : undefined}>
                      <option value="">Assign role…</option>
                      {roles.map(r => <option key={String(r.id ?? r.name)} value={r.name}>{r.displayName || r.name}</option>)}
                    </select>
                    {u.isActive ? (
                      <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" disabled={!canManageUserAccounts || isRoot} onClick={() => onStatus(u, 'DISABLED')}>Disable</button>
                    ) : (
                      <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" disabled={!canManageUserAccounts || isRoot} onClick={() => onStatus(u, 'ACTIVE')}>Enable</button>
                    )}
                    <button
                      className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted"
                      disabled={!canManageUserAccounts || isRoot || resetPending}
                      title="Issue a fresh one-time temporary credential"
                      onClick={() => onResetCredential(u)}
                    >
                      Reset Credential
                    </button>
                  </div>
                </td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}
