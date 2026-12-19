import type { FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import type { RoleLike } from './permissionModel'

interface AddUserDialogProps {
  canAssignRoles: boolean
  roles: RoleLike[]
  registerPending: boolean
  newUsername: string
  newPhone: string
  newRole: string
  onUsernameChange: (value: string) => void
  onPhoneChange: (value: string) => void
  onRoleChange: (value: string) => void
  onSubmit: (e: FormEvent) => void
  onClose: () => void
}

export default function AddUserDialog({ canAssignRoles, roles, registerPending, newUsername, newPhone, newRole, onUsernameChange, onPhoneChange, onRoleChange, onSubmit, onClose }: AddUserDialogProps) {
  const { t } = useTranslation()
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/50 p-4 dialog-overlay" onClick={onClose}>
      <div className="w-full max-w-lg rounded-card border border-line bg-surface p-6 shadow-overlay" role="dialog" aria-modal="true" aria-label={t('settings.addUser')} onClick={(e) => e.stopPropagation()}>
        <h3>{t('settings.addUser')}</h3>
        <form onSubmit={onSubmit} className="space-y-4 dialog-form">
          <div className="flex flex-col gap-1.5"><label htmlFor="settings-new-username">{t('auth.username')} <span className="text-danger">*</span></label><input id="settings-new-username" value={newUsername} onChange={(e) => onUsernameChange(e.target.value)} required /></div>
          <div className="flex flex-col gap-1.5"><label htmlFor="settings-new-phone">{t('auth.phoneNumber')}</label><input id="settings-new-phone" value={newPhone} onChange={(e) => onPhoneChange(e.target.value)} /></div>
          <p className="text-xs text-ink-muted">A one-time temporary password is generated automatically and shown once after the account is created.</p>
          <div className="flex flex-col gap-1.5"><label htmlFor="settings-new-role">Role</label><select id="settings-new-role" value={newRole} onChange={(e) => onRoleChange(e.target.value)} disabled={!canAssignRoles} title={!canAssignRoles ? t('settings.noRoleAssignPermission') : undefined}>{roles.map(r => <option key={String(r.id ?? r.name)} value={r.name}>{r.displayName || r.name}</option>)}</select></div>
          <div className="mt-6 flex min-w-0 max-w-full flex-wrap justify-end gap-2">
            <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={onClose}>Cancel</button>
            <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" disabled={registerPending}>{registerPending ? 'Saving…' : 'Save'}</button>
          </div>
        </form>
      </div>
    </div>
  )
}
