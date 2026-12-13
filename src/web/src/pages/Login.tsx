import { useState, useEffect, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { showSuccessToast, showErrorToast } from '../shared/utils/swal'
import { useAuth } from '../context/AuthContext'
import AuthLayout from '../components/AuthLayout'

// Send resumed sessions straight to their pending step.
function targetFor(candidate: { mustChangePassword?: boolean; securityState?: { onboardingMissing?: unknown } }) {
  if (candidate.mustChangePassword) return '/first-login'
  const missing = candidate.securityState?.onboardingMissing
  if (Array.isArray(missing) && missing.includes('PROFILE')) return '/onboarding'
  return '/dashboard'
}

export default function Login() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const { user, login } = useAuth()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [submitting, setSubmitting] = useState(false)

  useEffect(() => {
    if (user) navigate(targetFor(user), { replace: true })
  }, [user, navigate])

  async function handleSubmit(e: FormEvent) {
    e.preventDefault()
    if (!username.trim() || !password.trim()) {
      showErrorToast(t('validation.requiredFields'))
      return
    }
    setSubmitting(true)
    const err = await login(username.trim(), password)
    if (err) showErrorToast(err)
    else {
      showSuccessToast(t('auth.signInSuccess'))
      navigate('/dashboard', { replace: true })
    }
    setSubmitting(false)
  }

  return (
    <AuthLayout title={t('auth.signInTitle')}>
      <form onSubmit={handleSubmit} className="flex flex-col gap-4 auth-form">
        <div className="flex flex-col gap-1.5">
          <label htmlFor="username">{t('auth.username')}</label>
          <input
            id="username"
            type="text"
            value={username}
            onChange={(e) => setUsername(e.target.value)}
            placeholder={t('auth.usernamePlaceholder')}
            autoComplete="username"
            autoFocus
          />
        </div>
        <div className="flex flex-col gap-1.5">
          <label htmlFor="password">{t('auth.password')}</label>
          <input
            id="password"
            type="password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            placeholder={t('auth.passwordPlaceholder')}
            autoComplete="current-password"
          />
        </div>
        <button type="submit" className="inline-flex min-h-11 items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong w-full" disabled={submitting}>
          {submitting ? <><span className="inline-block h-4 w-4 animate-spin rounded-full border-2 border-current border-t-transparent spinner" />{t('auth.signingIn')}</> : t('auth.signIn')}
        </button>
        <div className="text-right text-sm">
          <Link to="/forgot-password">{t('auth.forgotPassword')}</Link>
        </div>
      </form>
    </AuthLayout>
  )
}
