import { useRef, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../context/AuthContext'
import { useFirstLoginChangePassword } from '../hooks/useSecurityState'
import AuthLayout from '../components/AuthLayout'
import { requestedRoute, FirstLoginRoute } from './FirstLoginRoute'
import { submitRotationForm } from './FirstLoginSubmit'

export { FirstLoginRoute }

const ALERT = 'rounded-md border px-4 py-3 text-sm leading-relaxed border-danger/25 bg-danger-surface text-danger'
const ACTION = 'inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong w-full'

export default function FirstLogin() {
  const { t } = useTranslation()
  const { user, login, logout, clearSession } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const mutation = useFirstLoginChangePassword()
  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [violations, setViolations] = useState<string[]>([])
  const [error, setError] = useState('')
  const [expired, setExpired] = useState(false)
  const [refreshFailed, setRefreshFailed] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  /** Once-guard so repeat sign-out taps navigate exactly once. */
  const signedOutRef = useRef(false)

  const target = requestedRoute(location.state)

  /** Recovery is idempotent: empty tokens are safe and repeat taps no-op. */
  function handleSignInAgain() {
    clearSession()
    localStorage.removeItem('accessToken')
    localStorage.removeItem('refreshToken')
    navigate('/login', { replace: true })
  }

  function handleSignOut() {
    if (signedOutRef.current) return
    signedOutRef.current = true
    clearSession()
    localStorage.removeItem('accessToken')
    localStorage.removeItem('refreshToken')
    navigate('/login', { replace: true })
    void logout()
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    setSubmitting(true)
    try {
      const outcome = await submitRotationForm(currentPassword, newPassword, confirmPassword, {
        username: user?.username || '',
        target,
        rotate: (data) => mutation.mutateAsync(data),
        relogin: login,
        clearSession,
        navigate,
        t,
      })
      setError(outcome.error)
      setViolations(outcome.violations)
      setExpired(outcome.expired)
      setRefreshFailed(outcome.refreshFailed)
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <AuthLayout title={t('firstLogin.title')}>
      <form onSubmit={handleSubmit} className="flex flex-col gap-4 auth-form space-y-4" noValidate>
        <p className="text-xs text-ink-muted">{t('firstLogin.description')}</p>

        <div className="flex flex-col gap-1.5">
          <label htmlFor="currentPassword">{t('firstLogin.currentPassword')}</label>
          <input
            id="currentPassword"
            type="password"
            autoComplete="current-password"
            value={currentPassword}
            onChange={(e) => setCurrentPassword(e.target.value)}
            required
          />
        </div>
        <div className="flex flex-col gap-1.5">
          <label htmlFor="newPassword">{t('firstLogin.newPassword')}</label>
          <input
            id="newPassword"
            type="password"
            autoComplete="new-password"
            minLength={12}
            value={newPassword}
            onChange={(e) => setNewPassword(e.target.value)}
            required
          />
        </div>
        <div className="flex flex-col gap-1.5">
          <label htmlFor="confirmPassword">{t('firstLogin.confirmPassword')}</label>
          <input
            id="confirmPassword"
            type="password"
            autoComplete="new-password"
            minLength={12}
            value={confirmPassword}
            onChange={(e) => setConfirmPassword(e.target.value)}
            required
          />
        </div>

        <p className="text-xs text-ink-muted" id="password-policy">{t('firstLogin.policy')}</p>

        {expired && (
          <div className={ALERT} role="alert">
            <strong>{t('firstLogin.expiredTitle')}</strong>
            <p>{t('firstLogin.expiredGuidance')}</p>
          </div>
        )}
        {!expired && error && (
          <div className={ALERT} role="alert">
            <p>{error}</p>
            {refreshFailed && (
              <button type="button" onClick={handleSignInAgain} className={`${ACTION} mt-3`}>
                {t('firstLogin.signInAgainAction')}
              </button>
            )}
          </div>
        )}
        {violations.length > 0 && (
          <div className={ALERT} role="alert">
            <ul className="space-y-2">
              {violations.map((violation, index) => <li key={`${violation}-${index}`}>{violation}</li>)}
            </ul>
          </div>
        )}

        <button type="submit" className={ACTION} disabled={submitting || mutation.isPending}>
          {submitting || mutation.isPending ? t('firstLogin.submitting') : t('firstLogin.submit')}
        </button>
        <div className="text-right text-sm">
          <button type="button" className="border-transparent bg-transparent px-0 text-info underline-offset-2 hover:underline" onClick={handleSignOut}>
            {t('firstLogin.signOut')}
          </button>
        </div>
      </form>
    </AuthLayout>
  )
}
