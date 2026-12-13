import { useTranslation } from 'react-i18next'
import { Navigate, useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../context/AuthContext'
import { useOnboardingStatus } from '../hooks/useSecurityState'
import AuthLayout from '../components/AuthLayout'
import OnboardingStepper from '../components/OnboardingStepper'
import OnboardingProfileForm from './OnboardingProfileForm'
import LoadingScreen from '../shared/components/LoadingScreen'

interface OnboardingLocationState {
  from?: string
}

// Pick a safe route after onboarding.
function requestedRoute(state: unknown): string {
  const from = (state as OnboardingLocationState | null)?.from
  return from && from !== '/onboarding' && from !== '/first-login' ? from : '/dashboard'
}

// Guard for signed-in users; rotation-required users go back to first-login.
export function OnboardingRoute({ children }: { children: React.ReactNode }) {
  const { t } = useTranslation()
  const { user, loading } = useAuth()
  const location = useLocation()
  if (loading) return <LoadingScreen message={t('common.loading')} />
  if (!user) return <Navigate to="/login" replace />
  if (user.mustChangePassword) {
    const from = `${location.pathname}${location.search}`
    return <Navigate to="/first-login" replace state={{ from }} />
  }
  return <>{children}</>
}

// Onboarding view with progress steps and profile form.
export default function Onboarding() {
  const { t } = useTranslation()
  const { user } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const statusQuery = useOnboardingStatus()
  const status = statusQuery.data
  const target = requestedRoute(location.state)
  const passwordDone = status ? !status.passwordChangeRequired : false
  const profileDone = status
    ? !status.profileRequired && !status.missing.includes('PROFILE')
    : false
  const steps = [
    { id: 'password', label: t('onboarding.steps.password'), state: passwordDone ? 'completed' as const : 'active' as const },
    { id: 'profile', label: t('onboarding.steps.profile'), state: profileDone ? 'completed' as const : passwordDone ? 'active' as const : 'pending' as const },
  ]

  return (
    <AuthLayout title={t('onboarding.title')}>
      <div className="onboarding mx-auto max-w-2xl space-y-6">
        <p className="text-xs text-ink-muted">{t('onboarding.description')}</p>
        <OnboardingStepper steps={steps} />
        {!passwordDone && (
          <div className="rounded-md border px-4 py-3 text-sm leading-relaxed border-warning/25 bg-warning-surface text-warning" role="status">
            <p>{t('onboarding.passwordFirst')}</p>
            <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={() => navigate('/first-login', { replace: true, state: { from: target } })}>
              {t('onboarding.goToPassword')}
            </button>
          </div>
        )}
        <OnboardingProfileForm target={target} />
        <p className="text-xs text-ink-muted">{t('onboarding.signedInAs', { username: user?.username || '' })}</p>
      </div>
    </AuthLayout>
  )
}
