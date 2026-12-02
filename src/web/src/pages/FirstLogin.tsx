import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Navigate, useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../context/AuthContext'
import { useFirstLoginChangePassword } from '../hooks/useSecurityState'
import { ApiError } from '../shared/utils/error'
import { showErrorToast } from '../shared/utils/swal'
import AuthLayout from '../components/AuthLayout'

interface FirstLoginLocationState {
  from?: string
}

const VIOLATION_KEYS = [
  'TOO_SHORT',
  'MISSING_UPPER',
  'MISSING_LOWER',
  'MISSING_NUMBER',
  'MISSING_SYMBOL',
  'COMMON_PASSWORD',
  'SAME_AS_CURRENT',
  'CONTAINS_IDENTITY',
  'MISMATCH',
] as const

function requestedRoute(state: unknown): string {
  const from = (state as FirstLoginLocationState | null)?.from
  return from && from !== '/first-login' ? from : '/dashboard'
}

/** Route guard: a rotation-required session can reach only this page. */
export function FirstLoginRoute({ children }: { children: React.ReactNode }) {
  const { t } = useTranslation()
  const { user, loading } = useAuth()
  const location = useLocation()
  const target = requestedRoute(location.state)
  if (loading) return <div className="loading-screen">{t('common.loading')}</div>
  if (!user) return <Navigate to="/login" replace />
  if (!user.mustChangePassword) return <Navigate to={target} replace />
  return <>{children}</>
}

export default function FirstLogin() {
  const { t } = useTranslation()
  const { user, login, logout } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const mutation = useFirstLoginChangePassword()
  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [violations, setViolations] = useState<string[]>([])
  const [error, setError] = useState('')
  const [expired, setExpired] = useState(false)
  const [submitting, setSubmitting] = useState(false)

  const target = requestedRoute(location.state)

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    setError('')
    setViolations([])
    setExpired(false)

    if (!currentPassword || !newPassword || !confirmPassword) {
      setError(t('firstLogin.requiredFields'))
      return
    }
    if (newPassword !== confirmPassword) {
      setViolations([t('firstLogin.violations.MISMATCH')])
      return
    }

    setSubmitting(true)
    try {
      await mutation.mutateAsync({ currentPassword, newPassword, confirmPassword })
      // Rotation revokes the temporary session. Sign in again with the new credential so
      // the freshly minted claims reflect the active state, then resume the requested route.
      const loginError = await login(user?.username || '', newPassword, { reload: false })
      if (loginError) {
        showErrorToast(loginError)
        setError(t('firstLogin.signInAgain'))
        return
      }
      navigate(target, { replace: true })
    } catch (err) {
      const apiError = err instanceof ApiError ? err : null
      const code = apiError?.code
      if (code === 'AUTH_TEMPORARY_CREDENTIAL_EXPIRED') {
        setExpired(true)
        setError(t('firstLogin.expired'))
        return
      }
      if (code === 'AUTH_ACCOUNT_NOT_ELIGIBLE') {
        setError(t('firstLogin.notEligible'))
        return
      }
      const rawViolations = apiError?.details?.violations
      if (Array.isArray(rawViolations) && rawViolations.length > 0) {
        setViolations(rawViolations.map((item) => {
          const violation = (item && typeof item === 'object' ? item : {}) as Record<string, unknown>
          const violationCode = typeof violation.code === 'string' ? violation.code : ''
          const key = VIOLATION_KEYS.includes(violationCode as typeof VIOLATION_KEYS[number])
            ? `firstLogin.violations.${violationCode}`
            : null
          return key ? t(key) : (typeof violation.message === 'string' ? violation.message : t('firstLogin.violations.UNKNOWN'))
        }))
        return
      }
      setError(apiError?.message || t('firstLogin.genericError'))
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <AuthLayout title={t('firstLogin.title')}>
      <form onSubmit={handleSubmit} className="auth-form first-login-form" noValidate>
        <p className="form-hint">{t('firstLogin.description')}</p>

        <div className="form-group">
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
        <div className="form-group">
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
        <div className="form-group">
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

        <p className="form-hint" id="password-policy">{t('firstLogin.policy')}</p>

        {expired && (
          <div className="alert alert-error" role="alert">
            <strong>{t('firstLogin.expiredTitle')}</strong>
            <p>{t('firstLogin.expiredGuidance')}</p>
          </div>
        )}
        {!expired && error && <div className="alert alert-error" role="alert">{error}</div>}
        {violations.length > 0 && (
          <div className="alert alert-error" role="alert">
            <ul className="form-errors">
              {violations.map((violation, index) => <li key={`${violation}-${index}`}>{violation}</li>)}
            </ul>
          </div>
        )}

        <button type="submit" className="btn btn-primary btn-full" disabled={submitting || mutation.isPending}>
          {submitting || mutation.isPending ? t('firstLogin.submitting') : t('firstLogin.submit')}
        </button>
        <div className="auth-links">
          <button type="button" className="btn-link" onClick={() => void logout()}>
            {t('firstLogin.signOut')}
          </button>
        </div>
      </form>
    </AuthLayout>
  )
}
