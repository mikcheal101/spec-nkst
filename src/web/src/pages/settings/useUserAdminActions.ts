import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { showErrorToast, showSuccessToast } from '../../shared/utils/swal'
import { useAuth } from '../../context/AuthContext'
import { useAssignRole, useRegister, useRevokeRole, useSetUserStatus } from '../../hooks/useAuth'
import { useResetUserCredential } from '../../hooks/useSecurityState'
import type { ManagedUser } from '../../services/api'
import { useStepUpAction } from './useStepUpAction'

export interface OneTimeCredentialView {
  username: string
  temporaryPassword: string
  expiresAt: string
}

export function useUserAdminActions() {
  const { t } = useTranslation()
  const { hasPermission, refreshPermissions } = useAuth()
  const registerMut = useRegister()
  const assignRoleMut = useAssignRole()
  const revokeRoleMut = useRevokeRole()
  const setStatusMut = useSetUserStatus()
  const resetCredentialMut = useResetUserCredential()
  const stepUp = useStepUpAction()

  const canManageUsers = hasPermission(['USERS:UPDATE']) || hasPermission(['ROLES:UPDATE']) || hasPermission(['SETTINGS:UPDATE'])
  const canAssignRoles = hasPermission(['ROLES:UPDATE'])
  // The role picker is only usable when the role list can be read too
  // (GET /roles needs ROLES:VIEW); never assign a role the picker hides.
  const canAssignRolesOnCreate = canAssignRoles && hasPermission(['ROLES:VIEW'])
  const canManageUserAccounts = hasPermission(['USERS:UPDATE'])

  const [showAdd, setShowAdd] = useState(false)
  const [newUsername, setNewUsername] = useState('')
  const [newPhone, setNewPhone] = useState('')
  const [newRole, setNewRole] = useState('MEMBER')
  const [revealedCredential, setRevealedCredential] = useState<OneTimeCredentialView | null>(null)

  async function handleAddUser(e: FormEvent) {
    e.preventDefault()
    if (!canManageUserAccounts) {
      showErrorToast('Not authorized')
      return
    }
    if (!newUsername.trim()) return
    try {
      const res = await registerMut.mutateAsync({ username: newUsername.trim() }) as ManagedUser
      const createdId = res?.id || (res as any)?.data?.id
      if (createdId && newRole && canAssignRolesOnCreate) {
        try { await assignRoleMut.mutateAsync({ userId: String(createdId), roleId: newRole }) } catch { /* role can be assigned manually */ }
      } else if (createdId && newRole) {
        showErrorToast(t('settings.roleAssignSeparate'))
      }
      // The plaintext exists only in this response and is handed straight to the reveal panel;
      // it is never fetched again, cached, or written to storage.
      if (res?.oneTimePassword) {
        setRevealedCredential({
          username: res.username || newUsername.trim(),
          temporaryPassword: res.oneTimePassword,
          expiresAt: res.credentialExpiresAt || '',
        })
      }
      showSuccessToast('User created')
      setShowAdd(false)
      setNewUsername(''); setNewPhone(''); setNewRole('MEMBER')
    } catch (err) {
      showErrorToast(err instanceof Error ? err.message : 'Create failed')
    }
  }

  async function handleResetCredential(u: any) {
    if (!canManageUserAccounts) {
      showErrorToast('Not authorized')
      return
    }
    const action = t('settings.confirmResetCredential')
    if (!window.confirm(action)) return
    const isProtectedTarget = (u.roles || []).some((r: string) => String(r).toUpperCase().includes('SUPER_ADMIN'))
    const doReset = async (stepUpToken?: string) => {
      const res = await resetCredentialMut.mutateAsync({ userId: u.id, stepUpToken })
      setRevealedCredential({
        username: res.username || u.username,
        temporaryPassword: res.temporaryPassword,
        expiresAt: res.expiresAt,
      })
      showSuccessToast('Credential reset')
    }
    try {
      if (isProtectedTarget) stepUp.queueStepUp(async (token) => { await doReset(token) }, 'USERS:UPDATE')
      else await doReset()
    } catch (err) {
      showErrorToast(err instanceof Error ? err.message : 'Credential reset failed')
    }
  }

  async function handleAssign(u: any, role: string) {
    if (!canAssignRoles) {
      showErrorToast('Not authorized')
      return
    }
    const needs = String(role).toUpperCase().includes('SUPER_ADMIN') || (u.roles || []).some((r: string) => String(r).toUpperCase().includes('SUPER_ADMIN'))
    const doAssign = async (stepUpToken?: string) => {
      await assignRoleMut.mutateAsync({ userId: String(u.id), roleId: role, stepUpToken })
      showSuccessToast('Role assigned')
      await refreshPermissions()
    }
    try {
      if (needs) stepUp.queueStepUp(async (token) => { await doAssign(token) }, 'ROLES:UPDATE')
      else await doAssign()
    } catch (err) { showErrorToast(err instanceof Error ? err.message : 'Assign failed') }
  }

  async function handleRevoke(u: any, role: string) {
    if (!canAssignRoles) {
      showErrorToast('Not authorized')
      return
    }
    const action = t('settings.confirmRevokeRole')
    if (!window.confirm(action)) return
    const isProtectedTarget = String(role).toUpperCase().includes('SUPER_ADMIN') || (u.roles || []).some((r: string) => String(r).toUpperCase().includes('SUPER_ADMIN'))
    const doRevoke = async (stepUpToken?: string) => {
      await revokeRoleMut.mutateAsync({ userId: String(u.id), roleId: role, stepUpToken })
      showSuccessToast('Role revoked')
      await refreshPermissions()
    }
    try {
      if (isProtectedTarget) stepUp.queueStepUp(async (token) => { await doRevoke(token) }, 'ROLES:UPDATE')
      else await doRevoke()
    } catch (err) { showErrorToast(err instanceof Error ? err.message : 'Revoke failed') }
  }

  async function handleStatus(u: any, status: string) {
    if (!canManageUserAccounts) {
      showErrorToast('Not authorized')
      return
    }
    const action = status === 'DISABLED'
      ? t('settings.confirmDisableAccount')
      : t('settings.confirmEnableAccount')
    if (!window.confirm(action)) return
    const isProtectedTarget = (u.roles || []).some((r: string) => String(r).toUpperCase().includes('SUPER_ADMIN'))
    const doSet = async (stepUpToken?: string) => {
      await setStatusMut.mutateAsync({ userId: String(u.id), status, stepUpToken })
      showSuccessToast(`User ${status.toLowerCase()}`)
    }
    try {
      if (isProtectedTarget) stepUp.queueStepUp(async (token) => { await doSet(token) }, 'USERS:UPDATE')
      else await doSet()
    } catch (err) { showErrorToast(err instanceof Error ? err.message : 'Status update failed') }
  }

  return {
    canManageUsers,
    canAssignRoles,
    canAssignRolesOnCreate,
    canManageUserAccounts,
    stepUpOpen: stepUp.stepUpOpen,
    stepUpLoading: stepUp.stepUpLoading,
    runStepUpConfirm: stepUp.runStepUpConfirm,
    closeStepUp: stepUp.closeStepUp,
    showAdd,
    setShowAdd,
    newUsername,
    setNewUsername,
    newPhone,
    setNewPhone,
    newRole,
    setNewRole,
    revealedCredential,
    dismissCredential: () => setRevealedCredential(null),
    registerPending: registerMut.isPending,
    assignPending: assignRoleMut.isPending,
    resetPending: resetCredentialMut.isPending,
    handleAddUser,
    handleResetCredential,
    handleAssign,
    handleRevoke,
    handleStatus,
  }
}
