// T032 [US3] Route guard for member verification review routes (FR-012, FR-014).
// Renders review children only for sessions with explicit verification
// authority. All other sessions fail closed: unauthenticated sessions go to
// /login, sessions without authority go to /dashboard. The guard performs no
// data fetch, and denied children never mount, so no queue or decision
// request fires when authority is absent. Church scope itself is enforced by
// the server on every request; this guard checks session authority only.

import { useEffect, useRef } from 'react'
import { Navigate } from 'react-router-dom'
import toast from 'react-hot-toast'
import { useAuth } from '../../context/AuthContext'
import LoadingScreen from '../../shared/components/LoadingScreen'
import { hasAnyPermission, type PermissionInput } from '../../shared/utils/permissions'

/**
 * Session permissions that grant verification review authority. Legacy
 * `can_*` aliases stay accepted so existing grants keep working; canonical
 * `RESOURCE:ACTION` keys are the forward path. Update-level authority is
 * required: view-only grants must not reach review decisions.
 */
export const VERIFICATION_REVIEW_AUTHORITY: readonly string[] = [
  'can_update_members',
  'MEMBERS:UPDATE',
  'can_verify_members',
  'MEMBERS:VERIFY',
  'VERIFICATION:REVIEW',
]

/** True when the session permission set carries verification authority. */
export function hasVerificationAuthority(
  permissions: PermissionInput[] | null | undefined,
): boolean {
  return hasAnyPermission(permissions ?? undefined, [...VERIFICATION_REVIEW_AUTHORITY])
}

export function VerificationReviewGuard({ children }: { children: React.ReactNode }) {
  const { user, loading } = useAuth()
  const notifiedRef = useRef(false)

  const authorized = user
    ? hasVerificationAuthority(user.permissions)
    : false

  useEffect(() => {
    if (loading || !user || authorized || notifiedRef.current) return
    notifiedRef.current = true
    toast.error('Access denied. Verification authority is required.')
  }, [loading, user, authorized])

  if (loading) return <LoadingScreen message="Loading..." />
  if (!user) return <Navigate to="/login" replace />
  if (!authorized) return <Navigate to="/dashboard" replace />
  return <>{children}</>
}

export default VerificationReviewGuard
