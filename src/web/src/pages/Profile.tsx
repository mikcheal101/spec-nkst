import { useState, useEffect, type ReactNode, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { showSuccessToast, showErrorToast } from '../shared/utils/swal'
import { useAuth } from '../context/AuthContext'
import { useProfile, useUpdateProfile, useChangePassword } from '../hooks/useAuth'
import { useOnboardingStatus, useUpdateOnboardingProfile } from '../hooks/useSecurityState'
import { authApi } from '../services/api'
import { ApiError } from '../shared/utils/error'
import type { ProfileUpdateRequest } from '../services/api'
import { normalizeProfileUpdateRequest, validateProfileUpdate } from '../shared/utils/profile'
import LoadingSpinner from '../shared/components/LoadingSpinner'
import { UserIcon, MailIcon, PhoneIcon, LockIcon, ShieldIcon } from '../components/icons'

const TABS = ['personalInfo', 'security'] as const
type Tab = (typeof TABS)[number]

function InputWrap({ icon, children }: { icon: ReactNode; children: ReactNode }) {
  return (
    <div className="relative flex items-center">
      <span className="pointer-events-none absolute left-3 top-1/2 flex -translate-y-1/2 text-ink-muted">{icon}</span>
      {children}
    </div>
  )
}

/**
 * Post-onboarding account profile. Only rendered once the session carries a valid, ungated
 * security state, so it never introduces a query into legacy/malformed sessions.
 *
 * Clearing a required field is explicit: the form warns that onboarding will be re-armed and
 * requires a second confirmation before the empty value is sent. The server remains the
 * authority and rejects a clear while the profile is already incomplete.
 */
function AccountProfileSection() {
  const { t } = useTranslation()
  const statusQuery = useOnboardingStatus()
  const mutation = useUpdateOnboardingProfile()
  const status = statusQuery.data
  const [form, setForm] = useState({ fullName: '', email: '', phoneNumber: '' })
  const [confirmClear, setConfirmClear] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    if (!status) return
    setForm({
      fullName: status.fullName || '',
      email: status.email || '',
      phoneNumber: status.phoneNumber || '',
    })
    setConfirmClear(false)
  }, [status?.fullName, status?.email, status?.phoneNumber])

  if (statusQuery.isLoading) return null
  if (!status) return null

  const incomplete = status.profileRequired || status.missing.includes('PROFILE')
  const hasClear = !form.fullName || !form.email || !form.phoneNumber

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    setError('')
    if (hasClear && !incomplete && !confirmClear) {
      setConfirmClear(true)
      return
    }
    try {
      await mutation.mutateAsync({
        fullName: form.fullName.trim(),
        email: form.email.trim().toLowerCase(),
        phoneNumber: form.phoneNumber.trim(),
      })
      showSuccessToast(t('profile.account.saved'))
      setConfirmClear(false)
    } catch (err) {
      const apiError = err instanceof ApiError ? err : null
      if (apiError?.code === 'PROFILE_CLEAR_NOT_ALLOWED') {
        setError(t('profile.account.clearNotAllowed'))
        return
      }
      if (apiError?.code === 'EMAIL_ALREADY_EXISTS') {
        setError(t('profile.account.conflicts.email'))
        return
      }
      if (apiError?.code === 'PHONE_ALREADY_EXISTS') {
        setError(t('profile.account.conflicts.phone'))
        return
      }
      setError(apiError?.message || t('profile.account.saveFailed'))
    }
  }

  return (
    <section className="space-y-6" data-testid="account-profile-section">
      <h2>{t('profile.account.title')}</h2>
      <p className="text-xs text-ink-muted">{t('profile.account.description')}</p>
      {incomplete && (
        <div className="rounded-md border px-4 py-3 text-sm leading-relaxed border-warning/25 bg-warning-surface text-warning" role="status">
          <p>{t('profile.account.incomplete')}</p>
          <Link to="/onboarding">{t('profile.account.goToOnboarding')}</Link>
        </div>
      )}
      <form onSubmit={handleSubmit} noValidate>
        {(['fullName', 'email', 'phoneNumber'] as const).map((field) => (
          <div className="flex flex-col gap-1.5" key={field}>
            <label htmlFor={`account-${field}`}>{t(`profile.account.fields.${field}`)}</label>
            <input
              id={`account-${field}`}
              name={field}
              type={field === 'email' ? 'email' : 'text'}
              value={form[field]}
              onChange={(e) => {
                setForm((prev) => ({ ...prev, [field]: e.target.value }))
                setConfirmClear(false)
                setError('')
              }}
            />
            {form[field] && (
              <button
                type="button"
                className="border-transparent bg-transparent px-0 text-info underline-offset-2 hover:underline"
                disabled={incomplete}
                onClick={() => {
                  setForm((prev) => ({ ...prev, [field]: '' }))
                  setConfirmClear(false)
                }}
              >
                {t('profile.account.clear')}
              </button>
            )}
          </div>
        ))}

        {confirmClear && (
          <div className="rounded-md border px-4 py-3 text-sm leading-relaxed border-warning/25 bg-warning-surface text-warning" role="alert">
            <p>{t('profile.account.clearWarning')}</p>
          </div>
        )}
        {error && <div className="rounded-md border px-4 py-3 text-sm leading-relaxed border-danger/25 bg-danger-surface text-danger alert-error" role="alert">{error}</div>}

        <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" disabled={mutation.isPending} data-testid="account-profile-save">
          {mutation.isPending
            ? t('common.saving')
            : confirmClear ? t('profile.account.confirmClear') : t('common.save')}
        </button>
      </form>
    </section>
  )
}

export default function Profile() {
  const { t } = useTranslation()
  const { user, updateProfileContext } = useAuth()
  const showAccountProfile = !!user?.securityState && !user.securityStateGated && !user.mustChangePassword
  const [tab, setTab] = useState<Tab>('personalInfo')
  const { data: profile, isLoading: profileLoading, isError: profileError, error: profileLoadError, refetch: refetchProfile } = useProfile()
  const updateProfileMut = useUpdateProfile()
  const changePwMut = useChangePassword()

  const [form, setForm] = useState<ProfileUpdateRequest>({
    firstName: '',
    lastName: '',
    middleName: '',
    tel: user?.phoneNumber || '',
    emailAddress: '',
  })
  const [dirty, setDirty] = useState(false)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [refreshWarning, setRefreshWarning] = useState<string | null>(null)

  const [pwForm, setPwForm] = useState({ currentPassword: '', newPassword: '', confirmPassword: '', stepUpPassword: '' })

  useEffect(() => {
    if (profile) {
      setForm({
        firstName: profile.firstName || '',
        lastName: profile.lastName || '',
        middleName: profile.middleName || '',
        tel: profile.phoneNumber || user?.phoneNumber || '',
        emailAddress: profile.email || '',
      })
      setDirty(false)
      setFieldErrors({})
    }
  }, [profile, user?.phoneNumber])

  function handleChange(e: React.ChangeEvent<HTMLInputElement>) {
    const next = { ...form, [e.target.name]: e.target.value }
    setForm(next)
    setDirty(true)
    if (fieldErrors[e.target.name]) {
      const copy = { ...fieldErrors }
      delete copy[e.target.name]
      setFieldErrors(copy)
    }
  }

  async function handleSave(e: React.FormEvent) {
    e.preventDefault()
    setRefreshWarning(null)
    const normalized = normalizeProfileUpdateRequest(form)
    const errors = validateProfileUpdate(normalized)
    setFieldErrors(errors)
    if (Object.keys(errors).length > 0) {
      showErrorToast(Object.values(errors)[0])
      return
    }
    try {
      const result = await updateProfileMut.mutateAsync(normalized)
      updateProfileContext({
        phoneNumber: result.profile.phoneNumber || normalized.tel,
        email: result.profile.email || normalized.emailAddress,
        firstName: result.profile.firstName || normalized.firstName,
        lastName: result.profile.lastName || normalized.lastName,
        middleName: result.profile.middleName || normalized.middleName,
        username: result.profile.username || user?.username,
      })
      if (result.confirmed && result.refreshFailed) {
        setRefreshWarning(result.refreshError || 'Profile saved, but refreshing latest data failed.')
      }
      showSuccessToast(t('profile.updateSuccess'))
      setDirty(false)
    } catch (err) {
      showErrorToast(err instanceof Error ? err.message : 'Update failed')
    }
  }

  async function handleChangePassword(e: React.FormEvent) {
    e.preventDefault()
    const { currentPassword, newPassword, confirmPassword, stepUpPassword } = pwForm
    if (newPassword !== confirmPassword) {
      showErrorToast(t('validation.passwordMismatch'))
      return
    }
    if (newPassword.length < 8) {
      showErrorToast(t('validation.passwordMinLength'))
      return
    }
    try {
      let stepUpToken: string | undefined
      if (stepUpPassword) {
        const stepUp = await authApi.stepUp(stepUpPassword)
        if (stepUp.error || !stepUp.data?.stepUpToken) throw new Error(stepUp.error || 'Step-up confirmation failed')
        stepUpToken = stepUp.data.stepUpToken
      }
      await changePwMut.mutateAsync({ currentPassword, newPassword, stepUpToken })
      showSuccessToast(t('profile.passwordChanged'))
      setPwForm({ currentPassword: '', newPassword: '', confirmPassword: '', stepUpPassword: '' })
    } catch (err) {
      showErrorToast(err instanceof Error ? err.message : 'Password change failed')
    }
  }

  return (
    <div className="page min-w-0 max-w-full space-y-6 overflow-x-clip">
      <div className="page-header flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="page-title text-2xl font-semibold tracking-tight text-ink">{t('profile.title')}</h1>
          <p className="mt-1 text-sm text-ink-secondary page-subtitle">{t('profile.description')}</p>
        </div>
      </div>

      <div className="rounded-card border border-line bg-surface p-5 shadow-card">
        <div className="mb-6 flex min-w-0 flex-wrap items-center gap-6">
          <div className="w-20 h-20 rounded-full bg-accent-strong flex items-center justify-center text-hero text-white font-bold shrink-0">
            {user?.username?.charAt(0).toUpperCase() || 'U'}
          </div>
          <div className="min-w-0 flex-1">
            <h2 className="m-0 break-words text-xl">{user?.username}</h2>
            <p className="mt-1 break-words text-ink-secondary text-sm">
              {user?.roles?.join(', ') || (user?.churchId ? t('profile.churchAdmin') : t('profile.superAdmin'))}
            </p>
          </div>
        </div>

        <div className="flex flex-wrap gap-1 border-b border-line pb-2">
          {TABS.map((key) => (
            <button key={key} className={`inline-flex items-center rounded-md px-3 py-2 text-sm font-medium text-ink-secondary transition-colors hover:bg-surface-muted ${tab === key ? ' bg-accent text-on-accent' : ''}`} onClick={() => setTab(key)}>
              {t(`profile.tab.${key}`)}
            </button>
          ))}
        </div>

        {tab === 'personalInfo' && (
          <>
          {showAccountProfile && <AccountProfileSection />}
          {profileLoading ? (
            <div className="flex justify-center px-0 py-12">
              <LoadingSpinner size={36} />
            </div>
          ) : profileError ? (
            <div className="rounded-md border px-4 py-3 text-sm leading-relaxed border-danger/25 bg-danger-surface text-danger alert-danger" role="alert" data-testid="profile-load-error">
              <div>{profileLoadError instanceof Error ? profileLoadError.message : t('common.error')}</div>
              <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted mt-3!"  onClick={() => void refetchProfile()}>{t('common.retry') || 'Retry'}</button>
            </div>
          ) : (
            <form onSubmit={handleSave} noValidate>
              <div className="grid gap-4 sm:grid-cols-2">
                <div className="flex flex-col gap-1.5">
                  <label htmlFor="profile-first-name">{t('members.firstName')}</label>
                  <InputWrap icon={<UserIcon size={16} />}>
                    <input id="profile-first-name" name="firstName" value={form.firstName} onChange={handleChange} className="pl-9 w-full"/>
                  </InputWrap>
                </div>
                <div className="flex flex-col gap-1.5">
                  <label htmlFor="profile-last-name">{t('members.lastName')}</label>
                  <InputWrap icon={<UserIcon size={16} />}>
                    <input id="profile-last-name" name="lastName" value={form.lastName} onChange={handleChange} className="pl-9 w-full"/>
                  </InputWrap>
                </div>
              </div>
              <div className="flex flex-col gap-1.5">
                <label htmlFor="profile-middle-name">{t('members.middleName')}</label>
                <InputWrap icon={<UserIcon size={16} />}>
                  <input id="profile-middle-name" name="middleName" value={form.middleName} onChange={handleChange} className="pl-9 w-full"/>
                </InputWrap>
              </div>
              <div className="flex flex-col gap-1.5">
                <label htmlFor="profile-email">{t('members.email')}</label>
                <InputWrap icon={<MailIcon size={16} />}>
                  <input id="profile-email" name="emailAddress" type="email" value={form.emailAddress} onChange={handleChange} aria-invalid={!!fieldErrors.emailAddress} className="pl-9 w-full"/>
                </InputWrap>
                {fieldErrors.emailAddress && <div className="form-error text-xs font-medium text-danger" role="alert">{fieldErrors.emailAddress}</div>}
              </div>
              <div className="flex flex-col gap-1.5">
                <label htmlFor="profile-phone">{t('auth.phoneNumber')}</label>
                <InputWrap icon={<PhoneIcon size={16} />}>
                  <input id="profile-phone" name="tel" value={form.tel} onChange={handleChange} aria-invalid={!!fieldErrors.tel} className="pl-9 w-full"/>
                </InputWrap>
                {fieldErrors.tel && <div className="form-error text-xs font-medium text-danger" role="alert">{fieldErrors.tel}</div>}
              </div>
              <div className="flex flex-col gap-1.5">
                <label htmlFor="profile-username">{t('auth.username')}</label>
                <InputWrap icon={<LockIcon size={16} />}>
                  <input id="profile-username" value={user?.username || profile?.username || ''} disabled className="pl-9 w-full"/>
                </InputWrap>
              </div>
              {refreshWarning && (
                <div className="rounded-md border px-4 py-3 text-sm leading-relaxed border-warning/25 bg-warning-surface text-warning mt-4!" role="status" data-testid="profile-refresh-warning" >
                  <div>{refreshWarning}</div>
                  <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted mt-2!"  onClick={() => { setRefreshWarning(null); void refetchProfile() }}>{t('common.retry') || 'Retry'}</button>
                </div>
              )}
              <div className="mt-6 flex flex-wrap gap-3">
                <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" disabled={updateProfileMut.isPending || !dirty} data-testid="profile-save" data-dirty={dirty ? 'true' : 'false'}>
                  {updateProfileMut.isPending ? t('common.saving') : t('common.save')}
                </button>
                {dirty && (
                  <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={() => {
                    setDirty(false)
                    setFieldErrors({})
                    setRefreshWarning(null)
                    setForm({
                      firstName: profile?.firstName || '',
                      lastName: profile?.lastName || '',
                      middleName: profile?.middleName || '',
                      tel: profile?.phoneNumber || user?.phoneNumber || '',
                      emailAddress: profile?.email || '',
                    })
                  }}>
                    {t('common.cancel')}
                  </button>
                )}
              </div>
            </form>
          )}
          </>
        )}

        {tab === 'security' && (
          <form onSubmit={handleChangePassword}>
            <div className="password-grid grid grid-cols-1 gap-x-4 gap-y-5 md:grid-cols-2">
              <div className="flex flex-col gap-1.5">
                <label htmlFor="profile-current-password">{t('profile.currentPassword')}</label>
                <InputWrap icon={<LockIcon size={16} />}>
                  <input id="profile-current-password" name="currentPassword" type="password" value={pwForm.currentPassword} onChange={(e) => setPwForm({ ...pwForm, currentPassword: e.target.value })} required className="pl-9 w-full"/>
                </InputWrap>
              </div>
              <div className="flex flex-col gap-1.5">
                <label htmlFor="profile-new-password">{t('profile.newPassword')}</label>
                <InputWrap icon={<LockIcon size={16} />}>
                  <input id="profile-new-password" name="newPassword" type="password" value={pwForm.newPassword} onChange={(e) => setPwForm({ ...pwForm, newPassword: e.target.value })} required minLength={8} className="pl-9 w-full"/>
                </InputWrap>
              </div>
              <div className="flex flex-col gap-1.5">
                <label htmlFor="profile-confirm-password">{t('profile.confirmPassword')}</label>
                <InputWrap icon={<LockIcon size={16} />}>
                  <input id="profile-confirm-password" name="confirmPassword" type="password" value={pwForm.confirmPassword} onChange={(e) => setPwForm({ ...pwForm, confirmPassword: e.target.value })} required minLength={8} className="pl-9 w-full"/>
                </InputWrap>
              </div>
              <div className="flex flex-col gap-1.5">
                <label htmlFor="profile-step-up-password">{t('profile.stepUpPassword')}</label>
                <InputWrap icon={<ShieldIcon size={16} />}>
                  <input id="profile-step-up-password" name="stepUpPassword" type="password" value={pwForm.stepUpPassword} onChange={(e) => setPwForm({ ...pwForm, stepUpPassword: e.target.value })} className="pl-9 w-full" placeholder={t('profile.stepUpPlaceholder')} />
                </InputWrap>
              </div>
            </div>
            <div className="mt-5">
              <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" disabled={changePwMut.isPending}>
                {changePwMut.isPending ? t('common.saving') : t('profile.updatePassword')}
              </button>
            </div>
          </form>
        )}
      </div>
    </div>
  )
}
