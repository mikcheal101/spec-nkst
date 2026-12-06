import { useTranslation } from 'react-i18next'
import { Navigate, useLocation } from 'react-router-dom'
import { useAuth } from '../context/AuthContext'
import LoadingScreen from '../shared/components/LoadingScreen'

/**
 * Client-side gate for every protected route. It mirrors the server's authoritative state:
 * unauthenticated → login, rotation required → first-login, profile required → onboarding.
 *
 * A missing, malformed, or unsupported security state fails closed: the session is treated as
 * gated and can only reach the public login screen. Deep links cannot bypass the gate because
 * the decision is made from parsed claims, never from the requested path.
 */
export default function SecurityGate({ children }: { children: React.ReactNode }) {
  const { t } = useTranslation()
  const { user, loading } = useAuth()
  const location = useLocation()

  if (loading) return <LoadingScreen message={t('common.loading')} />
  if (!user) return <Navigate to="/login" replace />

  const state = user.securityState
  if (!state || user.securityStateGated) return <Navigate to="/login" replace />

  const from = `${location.pathname}${location.search}`
  if (state.mustChangePassword) {
    return <Navigate to="/first-login" replace state={{ from }} />
  }
  if (state.onboardingMissing.includes('PROFILE')) {
    return <Navigate to="/onboarding" replace state={{ from }} />
  }
  if (state.onboardingRequired || state.credentialState !== 'ACTIVE') {
    return <Navigate to="/first-login" replace state={{ from }} />
  }
  return <>{children}</>
}
