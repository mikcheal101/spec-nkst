import { useEffect, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { showSuccessToast } from '../shared/utils/swal'
import { useUpdateOnboardingProfile, useOnboardingStatus } from '../hooks/useSecurityState'
import { ApiError } from '../shared/utils/error'

type AccountForm = { fullName: string; email: string; phoneNumber: string }
type AccountStatus = { fullName?: string | null; email?: string | null; phoneNumber?: string | null; profileRequired: boolean; missing: string[] }

// Field state sync. Server data stays authoritative on every status change.
function useAccountForm(status: AccountStatus | undefined) {
  const [form, setForm] = useState<AccountForm>({ fullName: '', email: '', phoneNumber: '' })
  const [confirmClear, setConfirmClear] = useState(false)
  useEffect(() => {
    if (!status) return
    setForm({ fullName: status.fullName || '', email: status.email || '', phoneNumber: status.phoneNumber || '' })
    setConfirmClear(false)
  }, [status?.fullName, status?.email, status?.phoneNumber])
  return { form, setForm, confirmClear, setConfirmClear }
}

// Maps save faults to translated account copy. Unknown faults use fallback.
function toAccountError(err: unknown, t: (key: string) => string): string {
  const apiError = err instanceof ApiError ? err : null
  if (apiError?.code === 'PROFILE_CLEAR_NOT_ALLOWED') return t('profile.account.clearNotAllowed')
  if (apiError?.code === 'EMAIL_ALREADY_EXISTS') return t('profile.account.conflicts.email')
  if (apiError?.code === 'PHONE_ALREADY_EXISTS') return t('profile.account.conflicts.phone')
  return apiError?.message || t('profile.account.saveFailed')
}

// Single account field row with optional explicit-clear control.
function AccountField({ field, value, incomplete, onChange, onClear, label }: {
  field: keyof AccountForm; value: string; incomplete: boolean;
  onChange: (field: keyof AccountForm, value: string) => void;
  onClear: (field: keyof AccountForm) => void; label: string;
}) {
  const { t } = useTranslation()
  return (
    <div className="flex flex-col gap-1.5">
      <label htmlFor={`account-${field}`}>{label}</label>
      <input id={`account-${field}`} name={field} type={field === 'email' ? 'email' : 'text'} value={value} onChange={(e) => onChange(field, e.target.value)} />
      {value && (
        <button type="button" className="border-transparent bg-transparent px-0 text-info underline-offset-2 hover:underline" disabled={incomplete} onClick={() => onClear(field)}>
          {t('profile.account.clear')}
        </button>
      )}
    </div>
  )
}

// Confirm warning, error text, and save control for the account form.
function AccountSaveFooter({ confirmClear, error, pending }: {
  confirmClear: boolean; error: string; pending: boolean;
}) {
  const { t } = useTranslation()
  return (
    <>
      {confirmClear && (
        <div className="rounded-md border px-4 py-3 text-sm leading-relaxed border-warning/25 bg-warning-surface text-warning" role="alert">
          <p>{t('profile.account.clearWarning')}</p>
        </div>
      )}
      {error && <div className="rounded-md border px-4 py-3 text-sm leading-relaxed border-danger/25 bg-danger-surface text-danger alert-error" role="alert">{error}</div>}
      <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" disabled={pending} data-testid="account-profile-save">
        {pending ? t('common.saving') : confirmClear ? t('profile.account.confirmClear') : t('common.save')}
      </button>
    </>
  )
}

// Incomplete-profile banner with a link back to onboarding.
function AccountIncomplete({ incomplete }: { incomplete: boolean }) {
  const { t } = useTranslation()
  if (!incomplete) return null
  return (
    <div className="rounded-md border px-4 py-3 text-sm leading-relaxed border-warning/25 bg-warning-surface text-warning" role="status">
      <p>{t('profile.account.incomplete')}</p>
      <Link to="/onboarding">{t('profile.account.goToOnboarding')}</Link>
    </div>
  )
}

// Editable account fields plus save footer. Owns submit flow and errors.
function AccountFormView({ form, incomplete, hasClear, confirmClear, setField, setConfirmClear }: {
  form: AccountForm; incomplete: boolean; hasClear: boolean; confirmClear: boolean;
  setField: (field: keyof AccountForm, value: string) => void; setConfirmClear: (v: boolean) => void;
}) {
  const { t } = useTranslation()
  const mutation = useUpdateOnboardingProfile()
  const [error, setError] = useState('')
  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    setError('')
    if (hasClear && !incomplete && !confirmClear) { setConfirmClear(true); return }
    try {
      await mutation.mutateAsync({ fullName: form.fullName.trim(), email: form.email.trim().toLowerCase(), phoneNumber: form.phoneNumber.trim() })
      showSuccessToast(t('profile.account.saved'))
      setConfirmClear(false)
    } catch (err) {
      setError(toAccountError(err, t))
    }
  }
  return (
    <form onSubmit={handleSubmit} noValidate>
      {(['fullName', 'email', 'phoneNumber'] as const).map((field) => (
        <AccountField key={field} field={field} value={form[field]} incomplete={incomplete} onChange={setField} onClear={(f) => setField(f, '')} label={t(`profile.account.fields.${field}`)} />
      ))}
      <AccountSaveFooter confirmClear={confirmClear} error={error} pending={mutation.isPending} />
    </form>
  )
}

// Post-onboarding account profile. Renders only for valid ungated sessions.
export default function AccountProfileSection() {
  const { t } = useTranslation()
  const statusQuery = useOnboardingStatus()
  const status = statusQuery.data as AccountStatus | undefined
  const { form, setForm, confirmClear, setConfirmClear } = useAccountForm(status)
  if (statusQuery.isLoading || !status) return null
  const incomplete = status.profileRequired || status.missing.includes('PROFILE')
  const setField = (field: keyof AccountForm, value: string) => {
    setForm((prev) => ({ ...prev, [field]: value }))
    setConfirmClear(false)
  }
  return (
    <section className="space-y-6" data-testid="account-profile-section">
      <h2>{t('profile.account.title')}</h2>
      <p className="text-xs text-ink-muted">{t('profile.account.description')}</p>
      <AccountIncomplete incomplete={incomplete} />
      <AccountFormView form={form} incomplete={incomplete} hasClear={!form.fullName || !form.email || !form.phoneNumber} confirmClear={confirmClear} setField={setField} setConfirmClear={setConfirmClear} />
    </section>
  )
}
