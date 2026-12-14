import { useTranslation } from 'react-i18next'
import { Navigate, useLocation } from 'react-router-dom'
import { useAuth } from '../context/AuthContext'
import LoadingScreen from '../shared/components/LoadingScreen'
import type { SecurityState } from '../shared/utils/securityState'

const ONBOARDING_VALUES: readonly string[] = ['PASSWORD', 'PROFILE']
const CREDENTIAL_VALUES: readonly string[] = ['TEMPORARY', 'ACTIVE', 'EXPIRED']

function isValidOnboardingMissing(value: unknown): value is SecurityState['onboardingMissing'] {
  return Array.isArray(value) && value.every((entry) => ONBOARDING_VALUES.includes(entry))
}

function isValidCredentialState(value: unknown): boolean {
  return typeof value === 'string' && CREDENTIAL_VALUES.includes(value)
}

function isValidCredentialEpoch(value: unknown): boolean {
  return typeof value === 'number' && Number.isInteger(value) && value >= 0
}

function isValidSecurityState(state: unknown): state is SecurityState {
  if (!state || typeof state !== 'object') return false
  const candidate = state as Record<string, unknown>
  if (typeof candidate.mustChangePassword !== 'boolean') return false
  if (typeof candidate.onboardingRequired !== 'boolean') return false
  if (!isValidOnboardingMissing(candidate.onboardingMissing)) return false
  if (!isValidCredentialState(candidate.credentialState)) return false
  if (!isValidCredentialEpoch(candidate.credentialEpoch)) return false
  return true
}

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
  if (!state || user.securityStateGated || !isValidSecurityState(state)) return <Navigate to="/login" replace />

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
