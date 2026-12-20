import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { useLocation, useNavigate, useParams } from 'react-router-dom'
import toast from 'react-hot-toast'
import { useAuth } from '../../../context/AuthContext'
import {
  useAccountDirectory, useDeacon, useDeleteDeacon, useDeleteElder, useDeletePerson,
  useElder, useMakeChurchAdmin, useMemberDirectory, usePerson,
  useUpdateDeacon, useUpdateElder, useUpdatePerson,
} from '../../../hooks/usePeople'
import { useAllChurches } from '../../../hooks/useChurches'
import type { Church, Person } from '../../../services/api'
import type { MemberFieldErrors } from '../types'
import { buildReadonlyModel, computeAge, type PersonReadonlyModel } from '../logic/personDetail'
import {
  buildPersonEditPayload, editFormFromPerson, emptyPersonEditForm,
  validatePersonEdit, type PersonEditFormState,
} from '../logic/personEdit'
import { focusFirstInvalid } from '../logic/memberUtils'

export type { PersonReadonlyModel } from '../logic/personDetail'
export type { PersonEditFormState } from '../logic/personEdit'

/** Data wiring, edit state, and handlers for the person detail view. Headless. */
export function usePersonDetail() {
  const { id, userId } = useParams<{ id: string; userId: string }>()
  const navigate = useNavigate()
  const { pathname } = useLocation()
  const { hasPermission, user } = useAuth()
  const { t: tReadOnly } = useTranslation()

  const isDeacon = pathname.startsWith('/deacons/')
  const isElder = pathname.startsWith('/elders/')
  const isAccountDirectory = pathname.startsWith('/members/by-user/')
  const isReadOnlyDirectory = !isDeacon && !isElder && !isAccountDirectory
    && !hasPermission(['MEMBERS:READ'])
  const backPath = isDeacon ? '/deacons' : isElder ? '/elders' : '/members'
  const goBack = () => {
    if (window.history.length > 1) navigate(-1)
    else navigate(backPath)
  }

  const personFromDeacon = useDeacon(isDeacon ? id : undefined)
  const personFromElder = useElder(isElder ? id : undefined)
  const personFromMember = usePerson(
    !isDeacon && !isElder && !isAccountDirectory && !isReadOnlyDirectory ? id : undefined)
  const memberDirectory = useMemberDirectory(isReadOnlyDirectory ? id : undefined)
  const accountDirectory = useAccountDirectory(isAccountDirectory ? userId : undefined)

  const personResult = isDeacon ? personFromDeacon : isElder ? personFromElder : personFromMember
  const { data: person, isLoading } = personResult

  // Every entity mutation is mounted on every route, so a route change never
  // reuses a hook slot for a different hook and never carries mutation state.
  const updatePersonMut = useUpdatePerson()
  const updateDeaconMut = useUpdateDeacon()
  const updateElderMut = useUpdateElder()
  const deletePersonMut = useDeletePerson()
  const deleteDeaconMut = useDeleteDeacon()
  const deleteElderMut = useDeleteElder()
  const makeChurchAdminMut = useMakeChurchAdmin()
  const updateMut = isDeacon ? updateDeaconMut : isElder ? updateElderMut : updatePersonMut
  const deleteMut = isDeacon ? deleteDeaconMut : isElder ? deleteElderMut : deletePersonMut

  const entityLabel = isDeacon ? 'Deacon' : isElder ? 'Elder' : 'Member'
  const kindLabel = isDeacon ? 'Deacons' : isElder ? 'Elders' : 'Members'

  // GET /churches is CHURCH:READ (legacy can_read_church). Skip the lookup when
  // the principal cannot read churches: the selector just stays empty instead
  // of firing a guaranteed 403.
  const canReadChurches = hasPermission('can_read_church') || hasPermission('CHURCH:READ')
  const { data: churchesData } = useAllChurches(200, !isReadOnlyDirectory && !isAccountDirectory && canReadChurches)
  const churches: Church[] = churchesData?.content ?? []

  const [deleteTarget, setDeleteTarget] = useState(false)
  const [showEdit, setShowEdit] = useState(false)
  const [editErrors, setEditErrors] = useState<MemberFieldErrors>({})
  const [editForm, setEditFormState] = useState<PersonEditFormState>(emptyPersonEditForm)

  const isSelf = user?.userId !== undefined && person?.userId !== undefined
    && String(person.userId) === String(user.userId)
  const canEdit = hasPermission(['MEMBERS:UPDATE']) && !isSelf
  const canDelete = hasPermission(['MEMBERS:DELETE']) && !isSelf
  const canPromoteToAdmin = hasPermission(['CHURCHES:UPDATE']) && !isSelf
    && !isDeacon && !isElder && !!editForm.churchId
  const baptised = person?.baptised ?? person?.isBaptised ?? false
  const initials = `${(person?.firstName || '')[0] || ''}${(person?.lastName || '')[0] || ''}`
  const fullName = person
    ? [person.firstName, person.middleName, person.lastName].filter(Boolean).join(' ')
    : ''
  const record = person?.baptismRecord
  const age = computeAge(person?.dateOfBirth)
  const contactEmail = person?.emailAddress || person?.email
  const contactPhone = person?.tel || person?.phoneNumber
  const church = person?.church
  const churchName = church?.name
  const churchId = church?.id ?? null

  function setEditForm(form: PersonEditFormState) {
    setEditFormState(form)
    if (Object.keys(editErrors).length) setEditErrors({})
  }

  function openEdit() {
    if (!person || !canEdit) return
    setEditFormState(editFormFromPerson(person))
    setEditErrors({})
    setShowEdit(true)
  }

  async function handleEdit(e: FormEvent) {
    e.preventDefault()
    if (!person || !canEdit) return
    const errors = validatePersonEdit(editForm)
    if (Object.keys(errors).length) {
      setEditErrors(errors)
      focusFirstInvalid(errors)
      return
    }
    try {
      await updateMut.mutateAsync({ id: String(person.id), data: buildPersonEditPayload(editForm) as Partial<Person> })
      toast.success(entityLabel + ' updated')
      setShowEdit(false)
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Failed to update ' + entityLabel.toLowerCase())
    }
  }

  async function handleDelete() {
    if (!person || !canDelete) return
    try {
      await deleteMut.mutateAsync(String(person.id))
      toast.success(entityLabel + ' deleted')
      navigate(backPath, { replace: true })
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Failed to delete ' + entityLabel.toLowerCase())
    }
    setDeleteTarget(false)
  }

  async function handleMakeAdmin() {
    if (!person || !canPromoteToAdmin) return
    try {
      await makeChurchAdminMut.mutateAsync(String(person.id))
      toast.success('Member is now church admin')
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Failed to make admin')
    }
  }

  const readonlyModel: PersonReadonlyModel = buildReadonlyModel({
    isAccountDirectory,
    directoryLoading: isAccountDirectory
      ? accountDirectory.isLoading
      : memberDirectory.isLoading,
    unavailable: isAccountDirectory
      ? accountDirectory.isError
      : memberDirectory.isError,
    member: memberDirectory.data,
    account: accountDirectory.data,
    profileHeading: tReadOnly('scoping.readOnlyProfileHeading'),
    memberHeading: tReadOnly('scoping.readOnlyMemberHeading'),
  })
  const directoryUnavailableLabel = tReadOnly('scoping.directoryUnavailable')

  return {
    isDeacon, isElder, isAccountDirectory, isReadOnlyDirectory,
    backPath, goBack, entityLabel, kindLabel,
    person, isLoading,
    memberDirectory, accountDirectory,
    readonlyModel, directoryUnavailableLabel,
    churches,
    deleteTarget, setDeleteTarget,
    showEdit, setShowEdit,
    editForm, setEditForm, editErrors,
    openEdit, handleEdit, handleDelete, handleMakeAdmin,
    updatePending: updateMut.isPending,
    deletePending: deleteMut.isPending,
    makeAdminPending: makeChurchAdminMut.isPending,
    isSelf, canEdit, canDelete, canPromoteToAdmin,
    baptised, initials, fullName, record, age,
    contactEmail, contactPhone, churchName, churchId,
  }
}
