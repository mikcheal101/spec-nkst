import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import toast from 'react-hot-toast'
import { useDeletePerson, useMakeChurchAdmin } from '../../../hooks/usePeople'
import type { Person } from '../../../services/api'

export interface MemberRowActions {
  deleteTarget: Person | null
  adminTarget: Person | null
  deletePending: boolean
  adminPending: boolean
  setDeleteTarget: (v: Person | null) => void
  setAdminTarget: (v: Person | null) => void
  handleDelete: () => Promise<void>
  handleMakeAdmin: () => Promise<void>
}

/** Delete and make-admin confirmations for directory rows and cards. */
export function useMemberRowActions(): MemberRowActions {
  const { t } = useTranslation()
  const [deleteTarget, setDeleteTarget] = useState<Person | null>(null)
  const [adminTarget, setAdminTarget] = useState<Person | null>(null)
  const deleteMut = useDeletePerson()
  const makeAdminMut = useMakeChurchAdmin()

  async function handleDelete(): Promise<void> {
    if (!deleteTarget) return
    try {
      await deleteMut.mutateAsync(deleteTarget.id)
      toast.success(t('members.deleteSuccess'))
      setDeleteTarget(null)
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Delete failed')
    }
  }

  async function handleMakeAdmin(): Promise<void> {
    if (!adminTarget) return
    const name = [adminTarget.firstName, adminTarget.lastName].filter(Boolean).join(' ')
    try {
      await makeAdminMut.mutateAsync(adminTarget.id)
      toast.success(`${name} is now church admin`)
      setAdminTarget(null)
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Failed')
    }
  }

  return { deleteTarget, adminTarget, deletePending: deleteMut.isPending, adminPending: makeAdminMut.isPending, setDeleteTarget, setAdminTarget, handleDelete, handleMakeAdmin }
}
