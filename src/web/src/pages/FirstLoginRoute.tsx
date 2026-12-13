import { useTranslation } from 'react-i18next'
import { Navigate, useLocation } from 'react-router-dom'
import { useAuth } from '../context/AuthContext'
import LoadingScreen from '../shared/components/LoadingScreen'

interface FirstLoginLocationState {
  from?: string
}

/** Resolve the post-rotation resume target, defaulting to the dashboard. */
export function requestedRoute(state: unknown): string {
  const from = (state as FirstLoginLocationState | null)?.from
  return from && from !== '/first-login' ? from : '/dashboard'
}

/** Route guard: a rotation-required session can reach only this page. */
export function FirstLoginRoute({ children }: { children: React.ReactNode }) {
  const { t } = useTranslation()
  const { user, loading } = useAuth()
  const location = useLocation()
  const target = requestedRoute(location.state)
  if (loading) return <LoadingScreen message={t('common.loading')} />
  if (!user) return <Navigate to="/login" replace />
  if (!user.mustChangePassword) return <Navigate to={target} replace />
  return <>{children}</>
}
