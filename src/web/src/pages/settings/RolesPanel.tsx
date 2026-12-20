import { useMemo, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { showErrorToast, showSuccessToast } from '../../shared/utils/swal'
import { useAuth } from '../../context/AuthContext'
import { useDeleteRole, useRolesList, useUpdateRole } from '../../hooks/useRoles'
import Skeleton from '../../shared/components/Skeleton'
import RoleCard from './RoleCard'
import RoleEditForm from './RoleEditForm'
import { normalizeRole, toPermNames, type RoleLike } from './permissionModel'

export default function RolesPanel() {
  const { t } = useTranslation()
  const { hasPermission } = useAuth()
  // GET /roles is authorized by can_view_roles (ROLES:VIEW). A READ-only
  // principal would receive a 403, so never issue the request without VIEW.
  const canViewRoles = hasPermission('ROLES:VIEW')
  const { data: rawRoles = [], isLoading, error: queryError } = useRolesList({ enabled: canViewRoles })
  const updateMut = useUpdateRole()
  const deleteMut = useDeleteRole()

  const canUpdateRoles = hasPermission('ROLES:UPDATE')
  const canDeleteRoles = hasPermission('ROLES:DELETE')

  const roles = useMemo(
    () => rawRoles.map(normalizeRole),
    [rawRoles],
  )

  const [editingRoleId, setEditingRoleId] = useState<number | null>(null)
  const [roleName, setRoleName] = useState('')
  const [roleDesc, setRoleDesc] = useState('')
  const [selectedPerms, setSelectedPerms] = useState<string[]>([])

  const editingRole = useMemo(
    () => roles.find((r: any) => r.id === editingRoleId) || null,
    [roles, editingRoleId],
  )

  function togglePerm(perm: string) {
    setSelectedPerms((prev) => prev.includes(perm) ? prev.filter((p) => p !== perm) : [...prev, perm])
  }

  function openEdit(role: any) {
    setEditingRoleId(role.id)
    setRoleName(role.name)
    setRoleDesc(role.description || '')
    setSelectedPerms(toPermNames(role.permissions))
  }

  function closeEdit() {
    setEditingRoleId(null)
  }

  async function handleSubmit(e: FormEvent) {
    e.preventDefault()
    if (!roleName.trim() || !editingRoleId) return
    const payload = { name: roleName.trim(), description: roleDesc.trim(), permissions: selectedPerms }
    try {
      await updateMut.mutateAsync({ id: String(editingRoleId), data: payload })
      showSuccessToast('Role updated')
      closeEdit()
    } catch (err) {
      showErrorToast(err instanceof Error ? err.message : 'Operation failed')
    }
  }

  async function handleDelete(role: any) {
    if (!role.id) return
    if (!window.confirm(t('common.confirm'))) return
    try {
      await deleteMut.mutateAsync(role.id)
      showSuccessToast('Role deleted')
    } catch (err) {
      showErrorToast(err instanceof Error ? err.message : 'Delete failed')
    }
  }

  if (!canViewRoles) {
    return (
      <div className="rounded-card border border-line bg-surface shadow-card settings-panel">
        <div className="rounded-card border border-dashed border-line bg-surface p-10 text-center text-sm text-ink-muted px-0! py-12!" >
          <p className="text-ink-muted text-sm">You don&apos;t have permission to view roles.</p>
        </div>
      </div>
    )
  }

  if (isLoading) return <Skeleton.Card rows={3} />

  if (editingRole) {
    return (
      <RoleEditForm
        role={editingRole as RoleLike}
        roleName={roleName}
        roleDesc={roleDesc}
        selectedPerms={selectedPerms}
        canUpdate={canUpdateRoles}
        updatePending={updateMut.isPending}
        onTogglePerm={togglePerm}
        onSubmit={handleSubmit}
        onClose={closeEdit}
      />
    )
  }

  return (
    <div className="rounded-card border border-line bg-surface shadow-card settings-panel">
      {queryError && <div className="rounded-md border px-4 py-3 text-sm leading-relaxed border-danger/25 bg-danger-surface text-danger alert-error mb-4!" >{queryError instanceof Error ? queryError.message : 'Error loading roles'}</div>}

      {roles.length === 0 && <div className="rounded-card border border-dashed border-line bg-surface p-10 text-center text-sm text-ink-muted">{t('common.noData')}</div>}

      <div className="grid min-w-0 max-w-full gap-3 sm:grid-cols-2 lg:grid-cols-3 settings-cards">
        {roles.map((role: any) => (
          <RoleCard
            key={role.id || role.name}
            role={role}
            canUpdate={canUpdateRoles}
            canDelete={canDeleteRoles}
            onEdit={openEdit}
            onDelete={handleDelete}
          />
        ))}
      </div>
    </div>
  )
}
