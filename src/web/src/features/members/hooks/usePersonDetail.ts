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
import { buildReadonlyModel, computeAge, type PersonReadonlyModel } from '../logic/personDetail'

export type { PersonReadonlyModel } from '../logic/personDetail'

export interface PersonEditFormState {
  firstName: string
  lastName: string
  middleName: string
  gender: string
  emailAddress: string
  tel: string
  isBaptised: boolean
  churchId: string
  serialNumber: string
  dateOfBaptism: string
  worshipCenter: string
  bibleVerse: string
  baptisedBy: string
  remark: string
}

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

  const entityLabel = isDeacon ? 'Deacon' : isElder ? 'Elder' : 'Member'
  const kindLabel = isDeacon ? 'Deacons' : isElder ? 'Elders' : 'Members'

  const updateMut = isDeacon ? useUpdateDeacon() : isElder ? useUpdateElder() : useUpdatePerson()
  const deleteMut = isDeacon ? useDeleteDeacon() : isElder ? useDeleteElder() : useDeletePerson()
  const makeChurchAdminMut = useMakeChurchAdmin()

  const { data: churchesData } = useAllChurches(200, !isReadOnlyDirectory && !isAccountDirectory)
  const churches: Church[] = churchesData?.content ?? []

  const [deleteTarget, setDeleteTarget] = useState(false)
  const [showEdit, setShowEdit] = useState(false)
  const [editForm, setEditForm] = useState<PersonEditFormState>({
    firstName: '', lastName: '', middleName: '', gender: 'Male',
    emailAddress: '', tel: '',
    isBaptised: false, churchId: '',
    serialNumber: '', dateOfBaptism: '', worshipCenter: '',
    bibleVerse: '', baptisedBy: '', remark: '',
  })

  const isSelf = user?.userId !== undefined && person?.userId !== undefined
    && String(person.userId) === String(user.userId)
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

  function openEdit() {
    if (!person) return
    const rec = person.baptismRecord
    setEditForm({
      firstName: person.firstName,
      lastName: person.lastName,
      middleName: person.middleName || '',
      gender: person.gender || 'Male',
      emailAddress: person.emailAddress || person.email || '',
      tel: person.tel || person.phoneNumber || '',
      isBaptised: person.baptised ?? person.isBaptised ?? false,
      churchId: person.church?.id ? String(person.church.id) : '',
      serialNumber: rec?.serialNumber ? String(rec.serialNumber) : '',
      dateOfBaptism: rec?.dateOfBaptism || '',
      worshipCenter: rec?.worshipCenter || '',
      bibleVerse: rec?.bibleVerse || '',
      baptisedBy: rec?.baptizedBy || '',
      remark: rec?.remark || '',
    })
    setShowEdit(true)
  }

  async function handleEdit(e: FormEvent) {
    e.preventDefault()
    if (!person) return
    try {
      const payload: Record<string, unknown> = {
        firstName: editForm.firstName, lastName: editForm.lastName,
        middleName: editForm.middleName || null,
        gender: editForm.gender, isBaptised: editForm.isBaptised,
        churchId: editForm.churchId ? Number(editForm.churchId) : null,
      }
      if (editForm.isBaptised) {
        payload.serialNumber = editForm.serialNumber ? Number(editForm.serialNumber) : null
        payload.dateOfBaptism = editForm.dateOfBaptism || null
        payload.worshipCenter = editForm.worshipCenter || null
        payload.bibleVerse = editForm.bibleVerse || null
        payload.baptisedBy = editForm.baptisedBy || null
        payload.remark = editForm.remark || null
      }
      await updateMut.mutateAsync({ id: String(person.id), data: payload as Partial<Person> })
      toast.success(entityLabel + ' updated')
      setShowEdit(false)
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Failed to update ' + entityLabel.toLowerCase())
    }
  }

  async function handleDelete() {
    if (!person) return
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
    if (!person) return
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
    editForm, setEditForm,
    openEdit, handleEdit, handleDelete, handleMakeAdmin,
    updatePending: updateMut.isPending,
    deletePending: deleteMut.isPending,
    makeAdminPending: makeChurchAdminMut.isPending,
    isSelf, baptised, initials, fullName, record, age,
    contactEmail, contactPhone, churchName, churchId,
    canPromoteToAdmin: !isDeacon && !isElder && !isSelf && !!editForm.churchId,
  }
}
