import { Navigate } from 'react-router-dom'
import toast from 'react-hot-toast'
import { useAuth } from '../../context/AuthContext'
import { hasAnyPermission, hasPermission } from '../utils/permissions'
import LoadingScreen from './LoadingScreen'

interface Props {
  children: React.ReactNode
  /** Every listed permission is required (AND). */
  permission?: string | string[]
  /** Any one listed permission is sufficient (OR). */
  anyPermission?: string[]
}

export default function PermissionRoute({ children, permission, anyPermission }: Props) {
  const { user, loading } = useAuth()

  if (loading) return <LoadingScreen message="Loading..." />
  if (!user) return <Navigate to="/login" replace />

  const missingAll = permission ? !hasPermission(user.permissions, permission) : false
  const missingAny = anyPermission && anyPermission.length > 0
    ? !hasAnyPermission(user.permissions, anyPermission)
    : false

  if (missingAll || missingAny) {
    toast.error('Access denied. You do not have the required permissions.')
    return <Navigate to="/dashboard" replace />
  }

  return <>{children}</>
}
