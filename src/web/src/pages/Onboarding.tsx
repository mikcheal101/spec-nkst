import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Navigate, useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../context/AuthContext'
import { useOnboardingStatus, useUpdateOnboardingProfile } from '../hooks/useSecurityState'
import { ApiError } from '../shared/utils/error'
import AuthLayout from '../components/AuthLayout'
import {
  CheckIcon,
} from '../components/icons'
import LoadingScreen from '../shared/components/LoadingScreen'

interface OnboardingLocationState {
  from?: string
}

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

function requestedRoute(state: unknown): string {
  const from = (state as OnboardingLocationState | null)?.from
  return from && from !== '/onboarding' && from !== '/first-login' ? from : '/dashboard'
}

function normalizePhone(value: string): string {
  return value.trim().replace(/[ \t\u00A0\-.()[\]]/g, '').replace(/^\+/, '')
}

/** Authenticated-only guard; completes onboarding may still render the confirmation state. */
export function OnboardingRoute({ children }: { children: React.ReactNode }) {
  const { t } = useTranslation()
  const { user, loading } = useAuth()
  if (loading) return <LoadingScreen message={t('common.loading')} />
  if (!user) return <Navigate to="/login" replace />
  return <>{children}</>
}

export default function Onboarding() {
  const { t } = useTranslation()
  const { user, refreshSession } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const statusQuery = useOnboardingStatus()
  const mutation = useUpdateOnboardingProfile()

  const status = statusQuery.data
  const [form, setForm] = useState({ fullName: '', email: '', phoneNumber: '' })
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [error, setError] = useState('')
  const [conflict, setConflict] = useState('')
  const [saved, setSaved] = useState(false)

  const target = requestedRoute(location.state)

  useEffect(() => {
    if (!status) return
    setForm({
      fullName: status.fullName || '',
      email: status.email || '',
      phoneNumber: status.phoneNumber || '',
    })
  }, [status?.fullName, status?.email, status?.phoneNumber])

  const passwordDone = status ? !status.passwordChangeRequired : false
  const profileDone = status
    ? !status.profileRequired && !status.missing.includes('PROFILE')
    : false

  const persisted = useMemo(() => ({
    fullName: status?.fullName || '',
    email: status?.email || '',
    phoneNumber: status?.phoneNumber || '',
  }), [status?.fullName, status?.email, status?.phoneNumber])

  function updateField(name: keyof typeof form, value: string) {
    setForm((prev) => ({ ...prev, [name]: value }))
    setFieldErrors((prev) => {
      if (!prev[name]) return prev
      const next = { ...prev }
      delete next[name]
      return next
    })
    setConflict('')
  }

  function validate(): Record<string, string> {
    const errors: Record<string, string> = {}
    const fullName = form.fullName.trim()
    const email = form.email.trim().toLowerCase()
    const phone = normalizePhone(form.phoneNumber)
    if (!fullName) errors.fullName = t('onboarding.errors.fullNameRequired')
    else if (fullName.length > 255) errors.fullName = t('onboarding.errors.fullNameTooLong')
    if (!email) errors.email = t('onboarding.errors.emailRequired')
    else if (email.length > 320 || !EMAIL_PATTERN.test(email)) errors.email = t('onboarding.errors.emailInvalid')
    if (!phone) errors.phoneNumber = t('onboarding.errors.phoneRequired')
    else if (!/^\d+$/.test(phone) || phone.length > 32) errors.phoneNumber = t('onboarding.errors.phoneInvalid')
    return errors
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    setError('')
    setConflict('')
    const errors = validate()
    setFieldErrors(errors)
    if (Object.keys(errors).length > 0) return

    try {
      await mutation.mutateAsync({
        fullName: form.fullName.trim(),
        email: form.email.trim().toLowerCase(),
        phoneNumber: form.phoneNumber.trim(),
      })
      await refreshSession()
      setSaved(true)
    } catch (err) {
      const apiError = err instanceof ApiError ? err : null
      if (apiError?.code === 'EMAIL_ALREADY_EXISTS') {
        setConflict(t('onboarding.conflicts.email'))
        return
      }
      if (apiError?.code === 'PHONE_ALREADY_EXISTS') {
        setConflict(t('onboarding.conflicts.phone'))
        return
      }
      if (apiError?.code === 'PROFILE_CLEAR_NOT_ALLOWED') {
        setError(t('onboarding.errors.clearNotAllowed'))
        return
      }
      const rawFieldErrors = apiError?.details?.fieldErrors
      if (Array.isArray(rawFieldErrors) && rawFieldErrors.length > 0) {
        const mapped: Record<string, string> = {}
        for (const item of rawFieldErrors) {
          const entry = (item && typeof item === 'object' ? item : {}) as Record<string, unknown>
          if (typeof entry.field === 'string') {
            mapped[entry.field] = typeof entry.message === 'string'
              ? entry.message
              : t('onboarding.errors.generic')
          }
        }
        setFieldErrors(mapped)
        return
      }
      setError(apiError?.message || t('onboarding.errors.generic'))
    }
  }

  return (
    <AuthLayout title={t('onboarding.title')}>
      <div className="onboarding mx-auto max-w-2xl space-y-6">
        <p className="text-xs text-ink-muted">{t('onboarding.description')}</p>

        <ol className="flex flex-wrap items-center gap-2">
          <li className={passwordDone ? 'done' : 'pending'} data-testid="onboarding-step-password">
            <span>{passwordDone ? <CheckIcon size={12} decorative={false} label="Done" /> : '1'}</span>
            <div>
              <strong>{t('onboarding.steps.password')}</strong>
              <p>{passwordDone ? t('onboarding.steps.passwordDone') : t('onboarding.steps.passwordPending')}</p>
            </div>
          </li>
          <li className={profileDone ? 'done' : 'pending'} data-testid="onboarding-step-profile">
            <span>{profileDone ? <CheckIcon size={12} decorative={false} label="Done" /> : '2'}</span>
            <div>
              <strong>{t('onboarding.steps.profile')}</strong>
              <p>{profileDone ? t('onboarding.steps.profileDone') : t('onboarding.steps.profilePending')}</p>
            </div>
          </li>
        </ol>

        {!passwordDone && (
          <div className="rounded-md border px-4 py-3 text-sm leading-relaxed border-warning/25 bg-warning-surface text-warning" role="status">
            <p>{t('onboarding.passwordFirst')}</p>
            <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={() => navigate('/first-login', { replace: true, state: { from: target } })}>
              {t('onboarding.goToPassword')}
            </button>
          </div>
        )}

        {saved ? (
          <div className="rounded-md border px-4 py-3 text-sm leading-relaxed border-success/25 bg-success-surface text-success" role="status" data-testid="onboarding-success">
            <strong>{t('onboarding.success.title')}</strong>
            <p>{t('onboarding.success.description')}</p>
            <dl className="rounded-card border border-line bg-surface p-5 shadow-card">
              <dt>{t('onboarding.fields.fullName')}</dt><dd>{persisted.fullName}</dd>
              <dt>{t('onboarding.fields.email')}</dt><dd>{persisted.email}</dd>
              <dt>{t('onboarding.fields.phoneNumber')}</dt><dd>{persisted.phoneNumber}</dd>
            </dl>
            <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" onClick={() => navigate(target, { replace: true })}>
              {t('onboarding.success.continue')}
            </button>
          </div>
        ) : (
          <form onSubmit={handleSubmit} className="flex flex-col gap-4 auth-form" noValidate>
            <div className="flex flex-col gap-1.5">
              <label htmlFor="onboarding-fullName">{t('onboarding.fields.fullName')}</label>
              <input
                id="onboarding-fullName"
                name="fullName"
                value={form.fullName}
                onChange={(e) => updateField('fullName', e.target.value)}
                aria-invalid={!!fieldErrors.fullName}
                autoComplete="name"
              />
              {fieldErrors.fullName && <div className="form-error text-xs font-medium text-danger" role="alert">{fieldErrors.fullName}</div>}
            </div>
            <div className="flex flex-col gap-1.5">
              <label htmlFor="onboarding-email">{t('onboarding.fields.email')}</label>
              <input
                id="onboarding-email"
                name="email"
                type="email"
                value={form.email}
                onChange={(e) => updateField('email', e.target.value)}
                aria-invalid={!!fieldErrors.email}
                autoComplete="email"
              />
              {fieldErrors.email && <div className="form-error text-xs font-medium text-danger" role="alert">{fieldErrors.email}</div>}
            </div>
            <div className="flex flex-col gap-1.5">
              <label htmlFor="onboarding-phoneNumber">{t('onboarding.fields.phoneNumber')}</label>
              <input
                id="onboarding-phoneNumber"
                name="phoneNumber"
                value={form.phoneNumber}
                onChange={(e) => updateField('phoneNumber', e.target.value)}
                aria-invalid={!!fieldErrors.phoneNumber}
                autoComplete="tel"
              />
              {fieldErrors.phoneNumber && <div className="form-error text-xs font-medium text-danger" role="alert">{fieldErrors.phoneNumber}</div>}
            </div>

            {conflict && <div className="rounded-md border px-4 py-3 text-sm leading-relaxed border-danger/25 bg-danger-surface text-danger alert-error" role="alert">{conflict}</div>}
            {error && <div className="rounded-md border px-4 py-3 text-sm leading-relaxed border-danger/25 bg-danger-surface text-danger alert-error" role="alert">{error}</div>}

            <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong w-full" disabled={mutation.isPending}>
              {mutation.isPending ? t('onboarding.saving') : t('onboarding.save')}
            </button>
          </form>
        )}

        <p className="text-xs text-ink-muted">{t('onboarding.signedInAs', { username: user?.username || '' })}</p>
      </div>
    </AuthLayout>
  )
}
