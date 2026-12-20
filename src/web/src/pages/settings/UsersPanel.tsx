import { useMemo } from 'react'
import { useTranslation } from 'react-i18next'
import { useAuth } from '../../context/AuthContext'
import CredentialReveal from '../../components/CredentialReveal'
import { useUsers } from '../../hooks/useAuth'
import { useRolesList } from '../../hooks/useRoles'
import Skeleton from '../../shared/components/Skeleton'
import AddUserDialog from './AddUserDialog'
import StepUpModal from './StepUpModal'
import UsersTable from './UsersTable'
import { normalizeRole } from './permissionModel'
import { canAccessSettingsTab } from './settingsAccess'
import { useUserAdminActions } from './useUserAdminActions'
import { normalizeUserRow } from './userModel'

export default function UsersPanel() {
  const { t } = useTranslation()
  const { hasPermission } = useAuth()
  // GET /users authority set (members read/view or settings read); without it
  // the request is a guaranteed 403.
  const canViewUsers = canAccessSettingsTab('users', hasPermission)
  const { data: rawUsers = [], isLoading, error: queryError } = useUsers({ enabled: canViewUsers })
  // A cached QueryObserver still returns data after the authority is revoked:
  // never consume the user list without a GET /users authority, even when cached.
  const users = useMemo(() => (canViewUsers ? rawUsers : []), [rawUsers, canViewUsers])
  // GET /roles is authorized by can_view_roles (ROLES:VIEW); skip it otherwise.
  const canViewRoles = hasPermission('ROLES:VIEW')
  const { data: rawRoles = [] } = useRolesList({ enabled: canViewRoles })
  // A cached QueryObserver still returns data after the authority is revoked:
  // never consume the role list without ROLES:VIEW, even when it is cached.
  const roles = useMemo(() => (canViewRoles ? rawRoles.map(normalizeRole) : []), [rawRoles, canViewRoles])
  const userRows = useMemo(() => users.map(normalizeUserRow), [users])
  const admin = useUserAdminActions()

  if (isLoading) return <Skeleton.Card rows={3} />

  return (
    <div className="rounded-card border border-line bg-surface shadow-card settings-panel">
      <div className="flex min-w-0 max-w-full flex-wrap items-center justify-between gap-3 border-b border-line px-5 py-4 settings-panel-header">
        <div>
          <p className="text-sm text-ink-secondary settings-panel-desc">{t('churchUsers.title')}</p>
          <p className="mt-1 text-xs text-ink-muted">{t('settings.manageUsersHint')}</p>
        </div>
        {admin.canManageUserAccounts && <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong px-3 py-1.5 text-xs" onClick={() => admin.setShowAdd(true)}>{t('settings.addUser')}</button>}
      </div>

      {queryError && <div className="rounded-md border px-4 py-3 text-sm leading-relaxed border-danger/25 bg-danger-surface text-danger alert-error mb-4!" >{queryError instanceof Error ? queryError.message : 'Error loading users'}</div>}

      <UsersTable
        users={userRows}
        roles={roles}
        canManageUsers={admin.canManageUsers}
        canAssignRoles={admin.canAssignRoles}
        canListRoles={canViewRoles}
        canManageUserAccounts={admin.canManageUserAccounts}
        assignPending={admin.assignPending}
        resetPending={admin.resetPending}
        onAssign={admin.handleAssign}
        onRevoke={admin.handleRevoke}
        onStatus={admin.handleStatus}
        onResetCredential={admin.handleResetCredential}
      />

      {admin.showAdd && (
        <AddUserDialog
          canAssignRoles={admin.canAssignRolesOnCreate}
          roles={roles}
          registerPending={admin.registerPending}
          newUsername={admin.newUsername}
          newPhone={admin.newPhone}
          newRole={admin.newRole}
          onUsernameChange={admin.setNewUsername}
          onPhoneChange={admin.setNewPhone}
          onRoleChange={admin.setNewRole}
          onSubmit={admin.handleAddUser}
          onClose={() => admin.setShowAdd(false)}
        />
      )}

      {admin.revealedCredential && (
        <CredentialReveal
          open
          username={admin.revealedCredential.username}
          temporaryPassword={admin.revealedCredential.temporaryPassword}
          expiresAt={admin.revealedCredential.expiresAt}
          onDismiss={admin.dismissCredential}
        />
      )}

      <StepUpModal open={admin.stepUpOpen} loading={admin.stepUpLoading} onClose={admin.closeStepUp} onConfirm={admin.runStepUpConfirm} />
    </div>
  )
}
