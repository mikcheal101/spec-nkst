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

const IconArrowLeft = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round"><line x1="19" y1="12" x2="5" y2="12"/><polyline points="12 19 5 12 12 5"/></svg>
)
const IconEdit = () => (
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M11 4H4a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7"/><path d="M18.5 2.5a2.121 2.121 0 0 1 3 3L12 15l-4 1 1-4 9.5-9.5z"/></svg>
)
const IconTrash = () => (
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><polyline points="3 6 5 6 21 6"/><path d="M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6m3 0V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2"/><line x1="10" y1="11" x2="10" y2="17"/><line x1="14" y1="11" x2="14" y2="17"/></svg>
)
const IconPhone = () => (
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M22 16.92v3a2 2 0 0 1-2.18 2 19.79 19.79 0 0 1-8.63-3.07 19.5 19.5 0 0 1-6-6 19.79 19.79 0 0 1-3.07-8.67A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72 12.84 12.84 0 0 0 .7 2.81 2 2 0 0 1-.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27-1.27a2 2 0 0 1 2.11-.45 12.84 12.84 0 0 0 2.81.7A2 2 0 0 1 22 16.92z"/></svg>
)
const IconEmail = () => (
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M4 4h16c1.1 0 2 .9 2 2v12c0 1.1-.9 2-2 2H4c-1.1 0-2-.9-2-2V6c0-1.1.9-2 2-2z"/><polyline points="22,6 12,13 2,6"/></svg>
)
const IconUser = () => (
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"/><circle cx="12" cy="7" r="4"/></svg>
)
const IconMapPin = () => (
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M21 10c0 7-9 13-9 13s-9-6-9-13a9 9 0 0 1 18 0z"/><circle cx="12" cy="10" r="3"/></svg>
)
const IconChurch = () => (
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M18 2h-3a5 5 0 0 0-5 5v3H7v4h3v8h4v-8h3l1-4h-4V7a1 1 0 0 1 1-1h3z"/></svg>
)
const IconCross = () => (
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M12 2v20M2 12h20" strokeWidth="3"/></svg>
)
const IconClose = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>
)
const IconX = () => (
  <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>
)
const IconCheck = () => (
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round"><polyline points="20 6 9 17 4 12"/></svg>
)
const IconChevronRight = () => (
  <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round"><polyline points="9 18 15 12 9 6"/></svg>
)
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
    <div className="bg-surface border border-line rounded-[10px] overflow-hidden">
      <div className="flex items-center gap-2 px-4 py-3 border-b border-line bg-page">
        <span className="text-accent-strong flex shrink-0">{icon}</span>
        <span className="text-[0.6875rem] font-semibold uppercase tracking-[0.06em] text-ink-secondary">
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
      <div className="text-[0.6875rem] font-medium text-ink-muted uppercase tracking-[0.04em] mb-[2]">
        {label}
      </div>
      <div className="text-sm text-ink font-medium">
        {value}
      </div>
    </div>
  )
}

function Divider() {
  return <div className="h-[1px] bg-line my-1 mx-0"/>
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
      <span className="inline-block h-[5px] w-[5px] rounded-full" style={{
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
      <div className="max-w-[960px] mx-auto p-6">
        <div className="flex items-center gap-1.5 mb-5 text-[0.8125rem]">
          <Skeleton width={80} height={14} />
        </div>
        <div className="rounded-[10px] border border-line mb-6 overflow-hidden">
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
        <div className="max-w-[960px] mx-auto p-6">
          <Skeleton.Card rows={4} />
        </div>
      )
    }
    if (unavailable || (!member && !account)) {
      return (
        <div className="max-w-[960px] mx-auto p-8 text-center">
          <h2 className="text-base font-semibold">{tReadOnly('scoping.directoryUnavailable')}</h2>
          <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={goBack}>
            <IconArrowLeft /> Back to Members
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
      <div className="max-w-[960px] mx-auto p-6">
        <nav className="flex items-center gap-1.5 mb-5 text-[0.8125rem]">
          <button className="border-0 bg-none p-0 text-accent-strong text-[inherit] font-medium cursor-pointer inline-flex items-center gap-1"onClick={goBack}
          >
            <IconArrowLeft /> Members
          </button>
          <span className="text-ink-muted">/</span>
          <span className="text-ink-secondary font-medium">{displayName}</span>
        </nav>

        <div className="rounded-[10px] border border-line mb-6 overflow-hidden">
          <div className="p-6 bg-white border-b border-line">
            <h1 className="text-[1.375rem] font-bold m-0">{displayName}</h1>
            <p role="status" className="m-[0.375rem_0_0] text-[0.8125rem] text-ink-muted">
              {isAccountDirectory
                ? tReadOnly('scoping.readOnlyProfileHeading')
                : tReadOnly('scoping.readOnlyMemberHeading')}
            </p>
          </div>
          <div className="grid grid-cols-2 gap-4 px-6 py-4">
            <Card icon={<IconUser />} title="Personal Information">
              {account?.username && <Field label="Username" value={account.username} />}
              {gender && <Field label="Gender" value={gender} />}
              {address && <Field label="Address" value={address} />}
            </Card>
            <Card icon={<IconChurch />} title="Contact &amp; Affiliation">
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
      <div className="max-w-[960px] mx-auto p-8">
        <div className="text-center px-4 py-20">
          <div className="w-[48px] h-[48px] rounded-full bg-page mx-auto mt-0 mb-3 flex items-center justify-center text-ink-muted">
            <IconUser />
          </div>
          <h2 className="text-base font-semibold mb-1 text-ink">
            Member not found
          </h2>
          <p className="text-[0.8125rem] text-ink-muted mb-5">
            This member may have been removed or the link is incorrect.
          </p>
          <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={goBack}>
            <IconArrowLeft /> Back to {isDeacon ? 'Deacons' : isElder ? 'Elders' : 'Members'}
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
    <div className="max-w-[960px] mx-auto p-6">
      <nav className="flex items-center gap-1.5 mb-5 text-[0.8125rem]">
        <button className="border-0 bg-none p-0 text-accent-strong text-[inherit] font-medium cursor-pointer inline-flex items-center gap-1"onClick={goBack}
        >
          <IconArrowLeft /> {isDeacon ? 'Deacons' : isElder ? 'Elders' : 'Members'}
        </button>
        <span className="text-ink-muted">/</span>
        <span className="text-ink-secondary font-medium">{fullName}</span>
      </nav>

      <div className="rounded-[10px] border border-line mb-6 overflow-hidden">
        <div className="p-6 bg-white border-b border-line">
          <div className="flex items-center gap-4">
            <div className="flex items-center justify-center w-[52px] h-[52px] rounded-full bg-[linear-gradient(135deg,var(--color-accent-strong),var(--color-nav))] text-white text-xl font-bold shrink-0 shadow-[0_6px_16px_rgba(11,37,69,0.18)]">
              {initials}
            </div>
            <div className="flex-1 min-w-0">
              <h1 className="text-[1.375rem] font-bold m-0 text-ink leading-[1.25]">
                {fullName}
              </h1>
              <div className="flex items-center gap-2 mt-1.5 flex-wrap">
                <StatusBadge active label="Member" />
                {age !== null && (
                  <span className="text-[0.8125rem] text-ink-muted">
                    {age} years old
                  </span>
                )}
                <span className="text-[0.8125rem] text-ink-muted">
                  {person.gender}
                </span>
              </div>
            </div>
            <div className="flex items-center gap-1.5 shrink-0">
              <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted px-3 py-1.5 text-xs" onClick={openEdit}>
                <IconEdit /> Edit
              </button>
              <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted px-3 py-1.5 text-xs text-danger!"  onClick={() => setDeleteTarget(true)}>
                <IconTrash /> Delete
              </button>
            </div>
          </div>
        </div>

        {(contactEmail || contactPhone || churchName) && (
          <div className="flex gap-6 flex-wrap px-6 py-2.5 bg-page">
            {contactEmail && (
              <a href={`mailto:${contactEmail}`} className="inline-flex items-center gap-1.5 text-[0.8125rem] text-ink-secondary no-underline">
                <span className="text-ink-muted flex"><IconEmail /></span>
                {contactEmail}
              </a>
            )}
            {contactPhone && (
              <a href={`tel:${contactPhone}`} className="inline-flex items-center gap-1.5 text-[0.8125rem] text-ink-secondary no-underline">
                <span className="text-ink-muted flex"><IconPhone /></span>
                {contactPhone}
              </a>
            )}
            {churchName && (
              <span className="inline-flex items-center gap-1.5 text-[0.8125rem] text-ink-secondary">
                <span className="text-ink-muted flex"><IconChurch /></span>
                {churchId ? (
                  <button className="border-0 bg-none p-0 text-accent-strong font-medium text-[inherit] cursor-pointer"onClick={() => navigate(`/churches/${churchId}`)}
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
          <Card icon={<IconUser />} title="Personal Information">
            <Field label="First name" value={person.firstName} />
            {person.middleName && <Field label="Middle name" value={person.middleName} />}
            <Field label="Last name" value={person.lastName} />
            <Divider />
            <Field label="Gender" value={person.gender} />
            {person.dateOfBirth && (
              <Field label="Date of birth" value={`${formatDate(person.dateOfBirth)} \u00B7 ${age} years`} />
            )}
          </Card>

          <Card icon={<IconMapPin />} title="Contact">
            <Field label="Email" value={contactEmail || <Muted text="Not provided" />} />
            <Field label="Phone" value={contactPhone || <Muted text="Not provided" />} />
            <Field label="Address" value={person.address || <Muted text="Not recorded" />} />
          </Card>
        </div>

        <div className="flex flex-col gap-4">
          <Card icon={<IconChurch />} title="Church Affiliation">
            {churchName ? (
              <>
                <Field
                  label="Church"
                  value={
                    churchId ? (
                      <button className="border-0 bg-none p-0 text-accent-strong font-semibold text-[inherit] cursor-pointer inline-flex items-center gap-1"onClick={() => navigate(`/churches/${churchId}`)}
                      >
                        {churchName}
                        <IconChevronRight />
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

          <Card icon={<IconCross />} title="Baptism">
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
              <div className="text-[0.8125rem] text-ink-muted italic px-0 py-1.5">
                No baptism record available
              </div>
            )}
          </Card>
        </div>
      </div>

      {showEdit && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/60 p-4 backdrop-blur-sm mf-overlay" onClick={() => setShowEdit(false)}>
          <div className="flex max-h-[90vh] w-full min-w-0 max-w-3xl flex-col overflow-hidden rounded-card border border-line bg-surface shadow-overlay mf-dialog" onClick={(e) => e.stopPropagation()}>
            <div className="flex items-start justify-between gap-4 border-b border-line px-6 py-4 mf-header">
              <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-accent/10 text-accent-strong"><IconUser /></div>
              <div className="text-sm text-ink-secondary">
                <h3 className="text-lg font-semibold text-ink">Edit {entityLabel}</h3>
                <p className="text-xs text-ink-muted">Update {entityLabel.toLowerCase()} information</p>
              </div>
              <button className="inline-flex h-8 w-8 items-center justify-center rounded-md text-ink-muted hover:bg-surface-muted hover:text-ink mf-close" onClick={() => setShowEdit(false)}><IconClose /></button>
            </div>
            <form className="mf-form flex min-h-0 flex-1 flex-col" onSubmit={handleEdit}>
              <div className="mf-body min-w-0 flex-1 overflow-y-auto px-6 py-5">
                <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
                  <h4 className="text-base font-semibold text-ink"><IconUser /> Personal Information</h4>
                  <div className="grid gap-4 sm:grid-cols-2">
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label">First Name <span className="text-danger">*</span></label>
                      <div className="relative">
                        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><IconUser /></span>
                        <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"  value={editForm.firstName} onChange={(e) => setEditForm({ ...editForm, firstName: e.target.value })} required />
                      </div>
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label">Last Name <span className="text-danger">*</span></label>
                      <div className="relative">
                        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><IconUser /></span>
                        <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"  value={editForm.lastName} onChange={(e) => setEditForm({ ...editForm, lastName: e.target.value })} required />
                      </div>
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label">Gender</label>
                      <div className="relative">
                        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><IconUser /></span>
                        <select className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"  value={editForm.gender} onChange={(e) => setEditForm({ ...editForm, gender: e.target.value })}>
                          <option value="Male">Male</option>
                          <option value="Female">Female</option>
                        </select>
                      </div>
                    </div>
                  </div>
                </div>
                <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
                  <h4 className="text-base font-semibold text-ink"><IconEmail /> Contact</h4>
                  <div className="grid gap-4 sm:grid-cols-2">
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label">Email</label>
                      <div className="relative">
                        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><IconEmail /></span>
                        <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"  type="email" value={editForm.emailAddress} disabled />
                      </div>
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label">Phone <span className="text-danger">*</span></label>
                      <div className="relative">
                        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><IconPhone /></span>
                        <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"  type="tel" value={editForm.tel} disabled />
                      </div>
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
                    </div>
                  </div>
                </div>
                <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
                  <h4 className="text-base font-semibold text-ink"><IconChurch /> Church</h4>
                  <div className="grid gap-4 sm:grid-cols-2">
                    <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
                      <label className="text-sm font-medium text-ink mf-label">Church</label>
                      <div className="relative">
                        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><IconChurch /></span>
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
                  <h4 className="text-base font-semibold text-ink"><IconCross /> Baptism</h4>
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
                      <h4 className="text-base font-semibold text-ink text-[0.8125rem]!" >Baptism Details</h4>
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
                <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium mf-btn border-line-strong bg-surface text-ink-secondary hover:bg-surface-muted mf-btn-cancel" onClick={() => setShowEdit(false)}><IconX /> Cancel</button>
                <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium mf-btn bg-accent text-on-accent hover:bg-accent-hover mf-btn-save" disabled={updateMut.isPending}>
                  {updateMut.isPending && <span className="inline-block h-4 w-4 animate-spin rounded-full border-2 border-current border-t-transparent mf-spinner" />}
                  {updateMut.isPending ? 'Saving...' : <><IconCheck /> Save Changes</>}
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
