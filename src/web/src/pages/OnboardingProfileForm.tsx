import { useEffect, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { useAuth } from '../context/AuthContext'
import { useOnboardingStatus, useUpdateOnboardingProfile } from '../hooks/useSecurityState'
import { ApiError } from '../shared/utils/error'
import OnboardingSuccess from './OnboardingSuccess'

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

interface ProfileForm { fullName: string; email: string; phoneNumber: string }

interface OnboardingProfileFormProps { target: string }

// Strip spaces and marks from phone input.
function normalizePhone(value: string): string {
  return value.trim().replace(/[ \t\u00A0\-.()[\]]/g, '').replace(/^\+/, '')
}

// Check each field and list errors.
function validateForm(form: ProfileForm, t: (key: string) => string): Record<string, string> {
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

// Map server field errors to form keys.
function mapFieldErrors(raw: unknown, fallback: string): Record<string, string> {
  const mapped: Record<string, string> = {}
  if (!Array.isArray(raw)) return mapped
  for (const item of raw) {
    const entry = (item && typeof item === 'object' ? item : {}) as Record<string, unknown>
    if (typeof entry.field === 'string') {
      mapped[entry.field] = typeof entry.message === 'string' ? entry.message : fallback
    }
  }
  return mapped
}

// Profile form with save and success states.
export default function OnboardingProfileForm({ target }: OnboardingProfileFormProps) {
  const { t } = useTranslation()
  const { refreshSession } = useAuth()
  const statusQuery = useOnboardingStatus()
  const mutation = useUpdateOnboardingProfile()
  const status = statusQuery.data
  const [form, setForm] = useState({ fullName: '', email: '', phoneNumber: '' })
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [error, setError] = useState('')
  const [conflict, setConflict] = useState('')
  const [saved, setSaved] = useState(false)

  useEffect(() => {
    if (!status) return
    setForm({
      fullName: status.fullName || '',
      email: status.email || '',
      phoneNumber: status.phoneNumber || '',
    })
  }, [status?.fullName, status?.email, status?.phoneNumber])

  function updateField(name: keyof ProfileForm, value: string) {
    setForm((prev) => ({ ...prev, [name]: value }))
    setFieldErrors((prev) => {
      if (!prev[name]) return prev
      const next = { ...prev }
      delete next[name]
      return next
    })
    setConflict('')
  }

  function applySubmitError(err: unknown) {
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
      setFieldErrors(mapFieldErrors(rawFieldErrors, t('onboarding.errors.generic')))
      return
    }
    setError(apiError?.message || t('onboarding.errors.generic'))
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    setError('')
    setConflict('')
    const errors = validateForm(form, t)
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
      applySubmitError(err)
    }
  }

  if (saved) {
    return (
      <OnboardingSuccess
        target={target}
        fullName={status?.fullName || ''}
        email={status?.email || ''}
        phoneNumber={status?.phoneNumber || ''}
      />
    )
  }

  return (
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
  )
}
