import { useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { useRequestPasswordReset } from '../hooks/useAuth'
import AuthLayout from '../components/AuthLayout'

export default function ForgotPassword() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const [phoneNumber, setPhoneNumber] = useState('')
  const [error, setError] = useState('')
  const [success, setSuccess] = useState('')
  const mut = useRequestPasswordReset()

  async function handleSubmit(e: FormEvent) {
    e.preventDefault()
    setError('')
    setSuccess('')

    if (!phoneNumber.trim()) {
      setError(t('validation.phoneRequired'))
      return
    }

    try {
      await mut.mutateAsync({ phoneNumber: phoneNumber.trim() })
      setSuccess(t('auth.otpSent'))
      setTimeout(() => navigate(`/reset-password?phone=${encodeURIComponent(phoneNumber.trim())}`), 1500)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Request failed')
    }
  }

  return (
    <AuthLayout title={t('auth.forgotPassword')}>
      <form onSubmit={handleSubmit} className="flex flex-col gap-4 auth-form">
        {error && <div className="rounded-md border px-4 py-3 text-sm leading-relaxed border-danger/25 bg-danger-surface text-danger alert-error">{error}</div>}
        {success && <div className="rounded-md border px-4 py-3 text-sm leading-relaxed border-success/25 bg-success-surface text-success">{success}</div>}
        <p className="mb-4 text-center text-sm text-ink-secondary">
          {t('auth.forgotPasswordDescription')}
        </p>
        <div className="flex flex-col gap-1.5">
          <label htmlFor="phone">{t('auth.phoneNumber')}</label>
          <input
            id="phone"
            type="tel"
            value={phoneNumber}
            onChange={(e) => setPhoneNumber(e.target.value)}
            placeholder="+2348012345678"
            autoComplete="tel"
            autoFocus
          />
        </div>
        <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong w-full" disabled={mut.isPending}>
          {mut.isPending ? t('auth.sendingOtp') : t('auth.sendOtp')}
        </button>
        <p className="mt-2 text-center text-sm text-ink-secondary">
          <Link to="/login">{t('auth.backToSignIn')}</Link>
        </p>
      </form>
    </AuthLayout>
  )
}
