import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { showSuccessToast, showErrorToast } from '../shared/utils/swal'
import { useAuth } from '../context/AuthContext'
import { useUpdateProfile } from '../hooks/useAuth'
import type { ProfileUpdateRequest, ProfileResponse } from '../services/api'
import { normalizeProfileUpdateRequest, validateProfileUpdate } from '../shared/utils/profile'
import { UserIcon, MailIcon, PhoneIcon, LockIcon } from '../components/icons'
import { InputWrap, ClearFieldButton } from './Profile.fields'

// Editable personal-info state synced from the loaded profile.
function usePersonalForm(profile: ProfileResponse | undefined, phone: string) {
  const [form, setForm] = useState<ProfileUpdateRequest>({ firstName: '', lastName: '', middleName: '', tel: phone || '', emailAddress: '' })
  const [dirty, setDirty] = useState(false)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  useEffect(() => {
    if (!profile) return
    setForm({ firstName: profile.firstName || '', lastName: profile.lastName || '', middleName: profile.middleName || '', tel: profile.phoneNumber || phone || '', emailAddress: profile.email || '' })
    setDirty(false)
    setFieldErrors({})
  }, [profile, phone])
  return { form, setForm, dirty, setDirty, fieldErrors, setFieldErrors }
}

// One labeled personal-info row with an aligned icon and a trailing clear button.
function PersonalField({ id, name, label, type, value, invalid, icon, onChange, onClear }: {
  id: string; name: string; label: string; type?: string; value: string;
  invalid?: boolean; icon: React.ReactNode; onChange: (e: React.ChangeEvent<HTMLInputElement>) => void;
  onClear?: () => void;
}) {
  return (
    <div className="flex flex-col gap-1.5">
      <label htmlFor={id}>{label}</label>
      <InputWrap icon={icon}>
        <input id={id} name={name} type={type || 'text'} value={value} onChange={onChange} aria-invalid={invalid || undefined} className="pl-9 pr-9 w-full" />
        {onClear && <ClearFieldButton fieldName={label} hasValue={Boolean(value)} onClear={onClear} />}
      </InputWrap>
    </div>
  )
}

// Save/cancel controls for the personal-info form.
function PersonalActions({ pending, dirty, onCancel }: { pending: boolean; dirty: boolean; onCancel: () => void }) {
  const { t } = useTranslation()
  return (
    <div className="mt-6 flex flex-wrap gap-3">
      <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" disabled={pending || !dirty} data-testid="profile-save" data-dirty={dirty ? 'true' : 'false'}>
        {pending ? t('common.saving') : t('common.save')}
      </button>
      {dirty && (
        <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={onCancel}>
          {t('common.cancel')}
        </button>
      )}
    </div>
  )
}

// Refresh-failure notice with a retry control.
function RefreshNotice({ warning, onRetry }: { warning: string | null; onRetry: () => void }) {
  const { t } = useTranslation()
  if (!warning) return null
  return (
    <div className="rounded-md border px-4 py-3 text-sm leading-relaxed border-warning/25 bg-warning-surface text-warning mt-4!" role="status" data-testid="profile-refresh-warning">
      <div>{warning}</div>
      <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted mt-2!" onClick={onRetry}>{t('common.retry') || 'Retry'}</button>
    </div>
  )
}

// Save flow for the personal-info form. Reports refresh faults separately.
function usePersonalSave(form: ProfileUpdateRequest) {
  const { user, updateProfileContext } = useAuth()
  const updateMut = useUpdateProfile()
  const { t } = useTranslation()
  const [refreshWarning, setRefreshWarning] = useState<string | null>(null)
  async function handleSave(e: React.FormEvent, setFieldErrors: (v: Record<string, string>) => void, setDirty: (v: boolean) => void) {
    e.preventDefault()
    setRefreshWarning(null)
    const normalized = normalizeProfileUpdateRequest(form)
    const errors = validateProfileUpdate(normalized)
    setFieldErrors(errors)
    if (Object.keys(errors).length > 0) { showErrorToast(Object.values(errors)[0]); return }
    try {
      const result = await updateMut.mutateAsync(normalized)
      updateProfileContext({ phoneNumber: result.profile.phoneNumber || normalized.tel, email: result.profile.email || normalized.emailAddress, firstName: result.profile.firstName || normalized.firstName, lastName: result.profile.lastName || normalized.lastName, middleName: result.profile.middleName || normalized.middleName, username: result.profile.username || user?.username })
      if (result.confirmed && result.refreshFailed) setRefreshWarning(result.refreshError || 'Profile saved, but refreshing latest data failed.')
      showSuccessToast(t('profile.updateSuccess'))
      setDirty(false)
    } catch (err) {
      showErrorToast(err instanceof Error ? err.message : 'Update failed')
    }
  }
  return { updateMut, refreshWarning, setRefreshWarning, handleSave }
}

// Editable name, contact, and username rows for the personal-info form.
function PersonalFields({ form, fieldErrors, username, onChange, onClearField }: {
  form: ProfileUpdateRequest; fieldErrors: Record<string, string>; username: string;
  onChange: (e: React.ChangeEvent<HTMLInputElement>) => void;
  onClearField: (name: string) => void;
}) {
  const { t } = useTranslation()
  return (
    <>
      <div className="grid gap-4 sm:grid-cols-2">
        <PersonalField id="profile-first-name" name="firstName" label={t('members.firstName')} value={form.firstName} icon={<UserIcon size={16} />} onChange={onChange} onClear={() => onClearField('firstName')} />
        <PersonalField id="profile-last-name" name="lastName" label={t('members.lastName')} value={form.lastName} icon={<UserIcon size={16} />} onChange={onChange} onClear={() => onClearField('lastName')} />
      </div>
      <PersonalField id="profile-middle-name" name="middleName" label={t('members.middleName')} value={form.middleName || ''} icon={<UserIcon size={16} />} onChange={onChange} onClear={() => onClearField('middleName')} />
      <PersonalField id="profile-email" name="emailAddress" label={t('members.email')} type="email" value={form.emailAddress || ''} invalid={!!fieldErrors.emailAddress} icon={<MailIcon size={16} />} onChange={onChange} onClear={() => onClearField('emailAddress')} />
      {fieldErrors.emailAddress && <div className="form-error text-xs font-medium text-danger" role="alert">{fieldErrors.emailAddress}</div>}
      <PersonalField id="profile-phone" name="tel" label={t('auth.phoneNumber')} value={form.tel} invalid={!!fieldErrors.tel} icon={<PhoneIcon size={16} />} onChange={onChange} onClear={() => onClearField('tel')} />
      {fieldErrors.tel && <div className="form-error text-xs font-medium text-danger" role="alert">{fieldErrors.tel}</div>}
      <div className="flex flex-col gap-1.5">
        <label htmlFor="profile-username">{t('auth.username')}</label>
        <InputWrap icon={<LockIcon size={16} />}>
          <input id="profile-username" value={username} disabled className="pl-9 w-full" />
        </InputWrap>
      </div>
    </>
  )
}

// Personal-info tab form. Handles validation, save, and refresh retry. Save pending binds to the save request only.
export default function PersonalForm({ profile, refetch }: { profile: ProfileResponse | undefined; refetch: () => void }) {
  const { user } = useAuth()
  const { form, setForm, dirty, setDirty, fieldErrors, setFieldErrors } = usePersonalForm(profile, user?.phoneNumber || '')
  const { updateMut, refreshWarning, setRefreshWarning, handleSave } = usePersonalSave(form)
  const handleChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    setForm({ ...form, [e.target.name]: e.target.value })
    setDirty(true)
    if (fieldErrors[e.target.name]) {
      const copy = { ...fieldErrors }
      delete copy[e.target.name]
      setFieldErrors(copy)
    }
  }
  const handleClearField = (name: string) => {
    setForm({ ...form, [name]: '' })
    setDirty(true)
    if (fieldErrors[name]) setFieldErrors(Object.fromEntries(Object.entries(fieldErrors).filter(([k]) => k !== name)))
  }
  const handleCancel = () => {
    setDirty(false)
    setFieldErrors({})
    setRefreshWarning(null)
    setForm({ firstName: profile?.firstName || '', lastName: profile?.lastName || '', middleName: profile?.middleName || '', tel: profile?.phoneNumber || user?.phoneNumber || '', emailAddress: profile?.email || '' })
  }
  return (
    <form onSubmit={(e) => void handleSave(e, setFieldErrors, setDirty)} noValidate data-testid="profile-personal-form" aria-busy={updateMut.isPending || undefined}>
      <PersonalFields form={form} fieldErrors={fieldErrors} username={user?.username || profile?.username || ''} onChange={handleChange} onClearField={handleClearField} />
      <RefreshNotice warning={refreshWarning} onRetry={() => { setRefreshWarning(null); void refetch() }} />
      <PersonalActions pending={updateMut.isPending} dirty={dirty} onCancel={handleCancel} />
    </form>
  )
}
