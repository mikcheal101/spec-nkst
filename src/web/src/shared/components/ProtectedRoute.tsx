import { useTranslation } from 'react-i18next'
import { Navigate, useLocation } from 'react-router-dom'
import { useAuth } from '../../context/AuthContext'
import LoadingScreen from './LoadingScreen'

export default function ProtectedRoute({ children }: { children: React.ReactNode }) {
  const { t } = useTranslation()
  const { user, loading } = useAuth()
  const location = useLocation()
  if (loading) return <LoadingScreen message={t('common.loading')} />
  if (!user) return <Navigate to="/login" replace />
  // A temporary credential can only reach first-login rotation (and sign-out); every other
  // route hands the requested destination forward so rotation can resume it.
  if (user.mustChangePassword) {
    return <Navigate to="/first-login" replace state={{ from: `${location.pathname}${location.search}` }} />
  }
  return <>{children}</>
}
