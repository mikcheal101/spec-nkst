import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useParams, useNavigate, useLocation } from 'react-router-dom'
import toast from 'react-hot-toast'
import { usePerson, useUpdatePerson, useDeletePerson, useMakeChurchAdmin, useDeacon, useElder, useUpdateDeacon, useDeleteDeacon, useUpdateElder, useDeleteElder, useMemberDirectory, useAccountDirectory } from '../hooks/usePeople'
import { useAllChurches } from '../hooks/useChurches'
import { useAuth } from '../context/AuthContext'
import type { Person } from '../services/api'
import ConfirmDialog from '../shared/components/ConfirmDialog'
import Skeleton from '../shared/components/Skeleton'
import {
  XIcon,
  CheckIcon,
  EditIcon,
  TrashIcon,
  ChevronRightIcon,
  ArrowLeftIcon,
  MailIcon,
  PhoneIcon,
  MapPinIcon,
  UserIcon,
  FacebookBrandIcon,
  PlusIcon,
} from '../components/icons'

function formatDate(dateStr?: string) {
  if (!dateStr) return null
  try {
    return new Intl.DateTimeFormat('en-US', {
      year: 'numeric', month: 'long', day: 'numeric',
    }).format(new Date(dateStr))
  } catch {
    return dateStr
  }
}

function computeAge(dateStr?: string): number | null {
  if (!dateStr) return null
  const birth = new Date(dateStr)
  const today = new Date()
  let age = today.getFullYear() - birth.getFullYear()
  const m = today.getMonth() - birth.getMonth()
  if (m < 0 || (m === 0 && today.getDate() < birth.getDate())) age--
  return age
}

function Card({ icon, title, children }: { icon: React.ReactNode; title: string; children: React.ReactNode }) {
  return (
    <div className="bg-surface border border-line rounded-control overflow-hidden">
      <div className="flex items-center gap-2 px-4 py-3 border-b border-line bg-page">
        <span className="text-accent-strong flex shrink-0">{icon}</span>
        <span className="text-label font-semibold uppercase tracking-overline text-ink-secondary">
          {title}
        </span>
      </div>
      <div className="px-4 py-3">
        {children}
      </div>
    </div>
  )
}

function Field({ label, value }: { label: string; value: React.ReactNode }) {
  return (
    <div className="px-0 py-1.5">
      <div className="text-label font-medium text-ink-muted uppercase tracking-section mb-0.5">
        {label}
      </div>
      <div className="text-sm text-ink font-medium">
        {value}
      </div>
    </div>
  )
}

function Divider() {
  return <div className="h-px bg-line my-1 mx-0"/>
}

function Muted({ text }: { text: string }) {
  return <span className="text-ink-muted italic font-normal">{text}</span>
}

function StatusBadge({ active, label }: { active: boolean; label: string }) {
  return (
    <span className="inline-flex items-center gap-1.5 rounded-full px-2 py-0.5 text-xs font-semibold" style={{
      background: active ? 'color-mix(in srgb, var(--color-success) 12%, transparent)' : 'color-mix(in srgb, var(--color-ink-muted) 10%, transparent)',
      color: active ? 'var(--color-success)' : 'var(--color-ink-muted)',
      border: `1px solid ${active ? 'color-mix(in srgb, var(--color-success) 20%, transparent)' : 'color-mix(in srgb, var(--color-ink-muted) 15%, transparent)'}`,
    }}>
      <span className="inline-block h-1.25 w-1.25 rounded-full" style={{
        background: active ? 'var(--color-success)' : 'var(--color-ink-muted)',
      }} />
      {label}
    </span>
  )
}

export default function PersonDetail() {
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

  const updateMut = isDeacon ? useUpdateDeacon() : isElder ? useUpdateElder() : useUpdatePerson()
  const deleteMut = isDeacon ? useDeleteDeacon() : isElder ? useDeleteElder() : useDeletePerson()
  const makeChurchAdminMut = useMakeChurchAdmin()

  const { data: churchesData } = useAllChurches(200, !isReadOnlyDirectory && !isAccountDirectory)
  const churches = churchesData?.content ?? []

  const [deleteTarget, setDeleteTarget] = useState(false)
  const [showEdit, setShowEdit] = useState(false)
  const [editForm, setEditForm] = useState({
    firstName: '', lastName: '', middleName: '', gender: 'Male',
    emailAddress: '', tel: '',
    isBaptised: false, churchId: '',
    serialNumber: '', dateOfBaptism: '', worshipCenter: '',
    bibleVerse: '', baptisedBy: '', remark: '',
  })

  if (isLoading) {
    return (
      <div className="max-w-detail mx-auto p-6">
        <div className="flex items-center gap-1.5 mb-5 text-caption">
          <Skeleton width={80} height={14} />
        </div>
        <div className="rounded-control border border-line mb-6 overflow-hidden">
          <div className="p-6 bg-white border-b border-line">
            <div className="flex items-center gap-4">
              <Skeleton.Circle size={52} />
              <div className="flex-1 min-w-0">
                <Skeleton width="200px" height={22} className="mb-2"/>
                <Skeleton width="120px" height={14} />
              </div>
            </div>
          </div>
        </div>
        <div className="grid gap-4 lg:grid-cols-3">
          <div className="flex flex-col gap-4">
            <Skeleton.Card rows={4} />
            <Skeleton.Card rows={3} />
          </div>
          <div className="flex flex-col gap-4">
            <Skeleton.Card rows={3} />
            <Skeleton.Card rows={5} />
          </div>
        </div>
      </div>
    )
  }

  if (isReadOnlyDirectory || isAccountDirectory) {
    const directoryLoading = isAccountDirectory
      ? accountDirectory.isLoading
      : memberDirectory.isLoading
    const member = memberDirectory.data
    const account = accountDirectory.data
    const unavailable = isAccountDirectory
      ? accountDirectory.isError
      : memberDirectory.isError
    if (directoryLoading) {
      return (
        <div className="max-w-detail mx-auto p-6">
          <Skeleton.Card rows={4} />
        </div>
      )
    }
    if (unavailable || (!member && !account)) {
      return (
        <div className="max-w-detail mx-auto p-8 text-center">
          <h1 className="text-base font-semibold">{tReadOnly('scoping.directoryUnavailable')}</h1>
          <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={goBack}>
            <ArrowLeftIcon size={16} /> Back to Members
          </button>
        </div>
      )
    }
    const displayName = account
      ? (account.fullName || account.username)
      : [member?.firstName, member?.middleName, member?.lastName].filter(Boolean).join(' ')
    const church = account?.church ?? member?.church
    const email = account?.email ?? member?.emailAddress
    const phone = account?.phoneNumber ?? member?.tel
    const gender = member?.gender
    const address = member?.address
    return (
      <div className="max-w-detail mx-auto p-6">
        <nav aria-label="Breadcrumb" className="flex items-center gap-1.5 mb-5 text-caption">
          <button className="border-0 bg-none p-0 text-accent-strong text-inherit font-medium cursor-pointer inline-flex items-center gap-1"onClick={goBack}
          >
            <ArrowLeftIcon size={16} /> Members
          </button>
          <span className="text-ink-muted">/</span>
          <span className="text-ink-secondary font-medium">{displayName}</span>
        </nav>

        <div className="rounded-control border border-line mb-6 overflow-hidden">
          <div className="p-6 bg-white border-b border-line">
            <h1 className="text-title font-bold m-0">{displayName}</h1>
            <p role="status" className="mt-1.5 text-caption text-ink-muted">
              {isAccountDirectory
                ? tReadOnly('scoping.readOnlyProfileHeading')
                : tReadOnly('scoping.readOnlyMemberHeading')}
            </p>
          </div>
          <div className="grid grid-cols-2 gap-4 px-6 py-4">
            <Card icon={<UserIcon size={14} />} title="Personal Information">
              {account?.username && <Field label="Username" value={account.username} />}
              {gender && <Field label="Gender" value={gender} />}
              {address && <Field label="Address" value={address} />}
            </Card>
            <Card icon={<FacebookBrandIcon size={14} />} title="Contact &amp; Affiliation">
              <Field label="Email" value={email || <Muted text="Not provided" />} />
              <Field label="Phone" value={phone || <Muted text="Not provided" />} />
              <Field label="Church" value={church?.name || <Muted text="Not assigned" />} />
            </Card>
          </div>
        </div>
      </div>
    )
  }

  if (!person) {
    return (
      <div className="max-w-detail mx-auto p-8">
        <div className="text-center px-4 py-20">
          <div className="w-12 h-12 rounded-full bg-page mx-auto mt-0 mb-3 flex items-center justify-center text-ink-muted">
            <UserIcon size={14} />
          </div>
          <h1 className="text-base font-semibold mb-1 text-ink">
            Member not found
          </h1>
          <p className="text-caption text-ink-muted mb-5">
            This member may have been removed or the link is incorrect.
          </p>
          <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={goBack}>
            <ArrowLeftIcon size={16} /> Back to {isDeacon ? 'Deacons' : isElder ? 'Elders' : 'Members'}
          </button>
        </div>
      </div>
    )
  }

  const isSelf = user?.userId !== undefined && person.userId !== undefined
    && String(person.userId) === String(user.userId)
  const baptised = person.baptised ?? person.isBaptised ?? false
  const initials = `${(person.firstName || '')[0] || ''}${(person.lastName || '')[0] || ''}`
  const fullName = [person.firstName, person.middleName, person.lastName].filter(Boolean).join(' ')
  const record = person.baptismRecord
  const age = computeAge(person.dateOfBirth)
  const contactEmail = person.emailAddress || person.email
  const contactPhone = person.tel || person.phoneNumber
  const church = person.church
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

  async function handleEdit(e: React.FormEvent) {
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

  return (
    <div className="max-w-detail mx-auto p-6">
      <nav aria-label="Breadcrumb" className="flex items-center gap-1.5 mb-5 text-caption">
        <button className="border-0 bg-none p-0 text-accent-strong text-inherit font-medium cursor-pointer inline-flex items-center gap-1"onClick={goBack}
        >
          <ArrowLeftIcon size={16} /> {isDeacon ? 'Deacons' : isElder ? 'Elders' : 'Members'}
        </button>
        <span className="text-ink-muted">/</span>
        <span className="text-ink-secondary font-medium">{fullName}</span>
      </nav>

      <div className="rounded-control border border-line mb-6 overflow-hidden">
        <div className="p-6 bg-white border-b border-line">
          <div className="flex flex-wrap items-center gap-4">
            <div className="flex items-center justify-center w-13 h-13 rounded-full bg-avatar-brand text-white text-xl font-bold shrink-0 shadow-pop">
              {initials}
            </div>
            <div className="flex-1 min-w-48">
              <h1 className="text-title font-bold m-0 text-ink leading-tight">
                {fullName}
              </h1>
              <div className="flex items-center gap-2 mt-1.5 flex-wrap">
                <StatusBadge active label="Member" />
                {age !== null && (
                  <span className="text-caption text-ink-muted">
                    {age} years old
                  </span>
                )}
                <span className="text-caption text-ink-muted">
                  {person.gender}
                </span>
              </div>
            </div>
            <div className="flex items-center gap-1.5 shrink-0">
              <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted px-3 py-1.5 text-xs" onClick={openEdit}>
                <EditIcon size={14} /> Edit
              </button>
              <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted px-3 py-1.5 text-xs text-danger!"  onClick={() => setDeleteTarget(true)}>
                <TrashIcon size={14} /> Delete
              </button>
            </div>
          </div>
        </div>

        {(contactEmail || contactPhone || churchName) && (
          <div className="flex gap-6 flex-wrap px-6 py-2.5 bg-page">
            {contactEmail && (
              <a href={`mailto:${contactEmail}`} className="inline-flex items-center gap-1.5 text-caption text-ink-secondary no-underline">
                <span className="text-ink-muted flex"><MailIcon size={14} /></span>
                {contactEmail}
              </a>
            )}
            {contactPhone && (
              <a href={`tel:${contactPhone}`} className="inline-flex items-center gap-1.5 text-caption text-ink-secondary no-underline">
                <span className="text-ink-muted flex"><PhoneIcon size={14} /></span>
                {contactPhone}
              </a>
            )}
            {churchName && (
              <span className="inline-flex items-center gap-1.5 text-caption text-ink-secondary">
                <span className="text-ink-muted flex"><FacebookBrandIcon size={14} /></span>
                {churchId ? (
                  <button className="border-0 bg-none p-0 text-accent-strong font-medium text-inherit cursor-pointer"onClick={() => navigate(`/churches/${churchId}`)}
                  >
                    {churchName}
                  </button>
                ) : churchName}
              </span>
            )}
          </div>
        )}
      </div>

      <div className="grid grid-cols-2 gap-4">
        <div className="flex flex-col gap-4">
          <Card icon={<UserIcon size={14} />} title="Personal Information">
            <Field label="First name" value={person.firstName} />
            {person.middleName && <Field label="Middle name" value={person.middleName} />}
            <Field label="Last name" value={person.lastName} />
            <Divider />
            <Field label="Gender" value={person.gender} />
            {person.dateOfBirth && (
              <Field label="Date of birth" value={`${formatDate(person.dateOfBirth)} \u00B7 ${age} years`} />
            )}
          </Card>

          <Card icon={<MapPinIcon size={14} />} title="Contact">
            <Field label="Email" value={contactEmail || <Muted text="Not provided" />} />
            <Field label="Phone" value={contactPhone || <Muted text="Not provided" />} />
            <Field label="Address" value={person.address || <Muted text="Not recorded" />} />
          </Card>
        </div>

        <div className="flex flex-col gap-4">
          <Card icon={<FacebookBrandIcon size={14} />} title="Church Affiliation">
            {churchName ? (
              <>
                <Field
                  label="Church"
                  value={
                    churchId ? (
                      <button className="border-0 bg-none p-0 text-accent-strong font-semibold text-inherit cursor-pointer inline-flex items-center gap-1"onClick={() => navigate(`/churches/${churchId}`)}
                      >
                        {churchName}
                        <ChevronRightIcon size={12} />
                      </button>
                    ) : churchName
                  }
                />
                {church?.address && <Field label="Church address" value={church.address} />}
              </>
            ) : (
              <Field label="Church" value={<Muted text="Not assigned" />} />
            )}
            {person.position && <Field label="Position" value={person.position} />}
          </Card>

          <Card icon={<PlusIcon size={14} />} title="Baptism">
            <Field
              label="Status"
              value={<StatusBadge active={baptised} label={baptised ? 'Communicant' : 'Non-communicant'} />}
            />
            {record && (
              <>
                <Divider />
                {record.dateOfBaptism && (
                  <Field label="Date of baptism" value={formatDate(record.dateOfBaptism)!} />
                )}
                {record.serialNumber && (
                  <Field label="Serial number" value={`#${record.serialNumber}`} />
                )}
                {record.worshipCenter && (
                  <Field label="Worship center" value={record.worshipCenter} />
                )}
                {record.baptizedBy && (
                  <Field label="Baptised by" value={record.baptizedBy} />
                )}
                {record.bibleVerse && (
                  <Field label="Bible verse" value={record.bibleVerse} />
                )}
                {record.remark && (
                  <Field label="Remark" value={record.remark} />
                )}
              </>
            )}
            {!record && !baptised && (
              <div className="text-caption text-ink-muted italic px-0 py-1.5">
                No baptism record available
              </div>
            )}
          </Card>
        </div>
      </div>

      {showEdit && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/60 p-4 backdrop-blur-sm mf-overlay" onClick={() => setShowEdit(false)}>
          <div className="flex max-h-dialog w-full min-w-0 max-w-3xl flex-col overflow-hidden rounded-card border border-line bg-surface shadow-overlay mf-dialog" role="dialog" aria-modal="true" aria-label={`Edit ${entityLabel}`} onClick={(e) => e.stopPropagation()}>
            <div className="flex items-start justify-between gap-4 border-b border-line px-6 py-4 mf-header">
              <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-accent/10 text-accent-strong"><UserIcon size={14} /></div>
              <div className="text-sm text-ink-secondary">
                <h3 className="text-lg font-semibold text-ink">Edit {entityLabel}</h3>
                <p className="text-xs text-ink-muted">Update {entityLabel.toLowerCase()} information</p>
              </div>
              <button aria-label="Close" className="inline-flex h-8 w-8 items-center justify-center rounded-md text-ink-muted hover:bg-surface-muted hover:text-ink mf-close" onClick={() => setShowEdit(false)}><XIcon size={16} /></button>
            </div>
            <form className="mf-form flex min-h-0 flex-1 flex-col" onSubmit={handleEdit}>
              <div className="mf-body min-w-0 flex-1 overflow-y-auto px-6 py-5">
                <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
                  <h4 className="text-base font-semibold text-ink"><UserIcon size={14} /> Personal Information</h4>
                  <div className="grid gap-4 sm:grid-cols-2">
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label">First Name <span className="text-danger">*</span></label>
                      <div className="relative">
                        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><UserIcon size={14} /></span>
                        <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"  value={editForm.firstName} onChange={(e) => setEditForm({ ...editForm, firstName: e.target.value })} required />
                      </div>
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label">Last Name <span className="text-danger">*</span></label>
                      <div className="relative">
                        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><UserIcon size={14} /></span>
                        <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"  value={editForm.lastName} onChange={(e) => setEditForm({ ...editForm, lastName: e.target.value })} required />
                      </div>
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label">Gender</label>
                      <div className="relative">
                        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><UserIcon size={14} /></span>
                        <select className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"  value={editForm.gender} onChange={(e) => setEditForm({ ...editForm, gender: e.target.value })}>
                          <option value="Male">Male</option>
                          <option value="Female">Female</option>
                        </select>
                      </div>
                    </div>
                  </div>
                </div>
                <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
                  <h4 className="text-base font-semibold text-ink"><MailIcon size={14} /> Contact</h4>
                  <div className="grid gap-4 sm:grid-cols-2">
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label">Email</label>
                      <div className="relative">
                        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><MailIcon size={14} /></span>
                        <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"  type="email" value={editForm.emailAddress} disabled />
                      </div>
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label">Phone <span className="text-danger">*</span></label>
                      <div className="relative">
                        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><PhoneIcon size={14} /></span>
                        <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"  type="tel" value={editForm.tel} disabled />
                      </div>
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
                    </div>
                  </div>
                </div>
                <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
                  <h4 className="text-base font-semibold text-ink"><FacebookBrandIcon size={14} /> Church</h4>
                  <div className="grid gap-4 sm:grid-cols-2">
                    <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
                      <label className="text-sm font-medium text-ink mf-label">Church</label>
                      <div className="relative">
                        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><FacebookBrandIcon size={14} /></span>
                        <select className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"  value={editForm.churchId} onChange={(e) => setEditForm({ ...editForm, churchId: e.target.value })}>
                          <option value="">Select a church</option>
                          {churches.map((c) => (
                            <option key={c.id} value={c.id}>{c.name}</option>
                          ))}
                        </select>
                      </div>
                    </div>
                    {!isDeacon && !isElder && !isSelf && editForm.churchId && (
                      <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
                        <button
                          type="button"
                          className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted px-3 py-1.5 text-xs w-full! justify-center!"
                          
                          disabled={makeChurchAdminMut.isPending}
                          onClick={async () => {
                            if (!person) return
                            try {
                              await makeChurchAdminMut.mutateAsync(String(person.id))
                              toast.success('Member is now church admin')
                            } catch (err) {
                              toast.error(err instanceof Error ? err.message : 'Failed to make admin')
                            }
                          }}
                        >
                          {makeChurchAdminMut.isPending ? 'Setting admin...' : 'Make Church Admin'}
                        </button>
                      </div>
                    )}
                  </div>
                </div>
                <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
                  <h4 className="text-base font-semibold text-ink"><PlusIcon size={14} /> Baptism</h4>
                  <div className="flex items-start justify-between gap-4">
                    <label className="relative inline-flex h-6 w-11 shrink-0 items-center rounded-pill bg-line-strong">
                      <input type="checkbox" checked={editForm.isBaptised} onChange={(e) => setEditForm({ ...editForm, isBaptised: e.target.checked })} />
                      <span className="mf-toggle-slider inline-block h-4 w-4 translate-x-1 rounded-full bg-white transition-transform" />
                    </label>
                    <span className="text-sm font-medium text-ink">Baptised</span>
                    <span className="text-xs text-ink-muted">{editForm.isBaptised ? 'Communicant Member' : 'Non-Communicant Member'}</span>
                  </div>
                  {editForm.isBaptised && (
                    <div className="mt-4">
                      <h4 className="text-base font-semibold text-ink text-caption!" >Baptism Details</h4>
                      <div className="grid gap-4 sm:grid-cols-2">
                        <div className="flex flex-col gap-1.5 mf-field">
                          <label className="text-sm font-medium text-ink mf-label">Serial Number <span className="text-danger">*</span></label>
                          <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" type="number" value={editForm.serialNumber} onChange={(e) => setEditForm({ ...editForm, serialNumber: e.target.value })} />
                        </div>
                        <div className="flex flex-col gap-1.5 mf-field">
                          <label className="text-sm font-medium text-ink mf-label">Date of Baptism <span className="text-danger">*</span></label>
                          <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" type="date" value={editForm.dateOfBaptism} onChange={(e) => setEditForm({ ...editForm, dateOfBaptism: e.target.value })} />
                        </div>
                        <div className="flex flex-col gap-1.5 mf-field">
                          <label className="text-sm font-medium text-ink mf-label">Worship Center <span className="text-danger">*</span></label>
                          <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" value={editForm.worshipCenter} onChange={(e) => setEditForm({ ...editForm, worshipCenter: e.target.value })} />
                        </div>
                        <div className="flex flex-col gap-1.5 mf-field">
                          <label className="text-sm font-medium text-ink mf-label">Bible Verse <span className="text-danger">*</span></label>
                          <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" value={editForm.bibleVerse} onChange={(e) => setEditForm({ ...editForm, bibleVerse: e.target.value })} />
                        </div>
                        <div className="flex flex-col gap-1.5 mf-field">
                          <label className="text-sm font-medium text-ink mf-label">Baptised By <span className="text-danger">*</span></label>
                          <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" value={editForm.baptisedBy} onChange={(e) => setEditForm({ ...editForm, baptisedBy: e.target.value })} />
                        </div>
                        <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
                          <label className="text-sm font-medium text-ink mf-label">Remark</label>
                          <textarea className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" rows={2} value={editForm.remark} onChange={(e) => setEditForm({ ...editForm, remark: e.target.value })} />
                        </div>
                      </div>
                    </div>
                  )}
                </div>
              </div>
              <div className="flex items-center justify-end gap-2 border-t border-line px-6 py-4 mf-footer">
                <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium mf-btn border-line-strong bg-surface text-ink-secondary hover:bg-surface-muted mf-btn-cancel" onClick={() => setShowEdit(false)}><XIcon size={13} /> Cancel</button>
                <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium mf-btn bg-accent text-on-accent hover:bg-accent-hover mf-btn-save" disabled={updateMut.isPending}>
                  {updateMut.isPending && <span className="inline-block h-4 w-4 animate-spin rounded-full border-2 border-current border-t-transparent mf-spinner" />}
                  {updateMut.isPending ? 'Saving...' : <><CheckIcon size={14} /> Save Changes</>}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      <ConfirmDialog
        open={deleteTarget}
        title={'Delete this ' + entityLabel.toLowerCase() + '?'}
        message={'This action cannot be undone. The ' + entityLabel.toLowerCase() + ' will be permanently removed from the system.'}
        onConfirm={handleDelete}
        onCancel={() => setDeleteTarget(false)}
        danger
        loading={deleteMut.isPending}
      />
    </div>
  )
}
