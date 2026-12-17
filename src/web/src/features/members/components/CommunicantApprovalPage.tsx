// Clerk communicant approval route page (028-platform-stabilization US1 T027).
// The member approval workflow moves from mobile to the web portal. This page
// reuses the existing approval queue UI (CommunicantApprovals header, states,
// table and memberTierApi) and adds a fail-closed authorization boundary in
// front of it: a session without clerk authority renders the exact denial
// contract and the queue never mounts, so no list, approve, toast, or cache
// side effect can fire. Church scope, self-approval, and cross-church
// rejection remain enforced server-side on every request.

import { useAuth } from '../../../context/AuthContext'
import { hasAnyPermission } from '../../../shared/utils/permissions'
import CommunicantApprovals from './CommunicantApprovals'

/** Session permissions that grant clerk approval authority (write-level). */
const COMMUNICANT_APPROVAL_AUTHORITY: readonly string[] = [
  'can_update_members',
  'MEMBERS:UPDATE',
  'can_verify_members',
  'MEMBERS:VERIFY',
  'VERIFICATION:REVIEW',
]

/** Exact denial contract: HTTP status paired with the backend error code. */
interface ApprovalDenial {
  status: number
  code: string
}

const APPROVAL_FORBIDDEN: ApprovalDenial = { status: 403, code: 'AUTHZ_FORBIDDEN' }
const APPROVAL_UNAUTHENTICATED: ApprovalDenial = { status: 401, code: 'UNAUTHENTICATED' }

function ApprovalDeniedPanel({ denial }: { denial: ApprovalDenial }) {
  return (
    <div role="alert" data-testid="communicant-approval-denied" className="page mx-auto max-w-xl px-4 py-16 text-center">
      <h1 className="text-2xl font-semibold tracking-tight text-ink">Access denied</h1>
      <p className="mt-2 text-sm text-ink-secondary">
        Clerk authority is required to review communicant approvals.
      </p>
      <p data-testid="communicant-approval-denied-code" className="mt-1 text-sm font-medium text-ink-secondary">
        {denial.status} {denial.code}
      </p>
      <a href="/dashboard" className="mt-6 inline-block text-sm font-medium text-ink underline underline-offset-4">
        Return to dashboard
      </a>
    </div>
  )
}

/**
 * Route entry for the clerk approval queue. Unauthenticated sessions get the
 * 401 contract; authenticated sessions without write-level member authority
 * get the identical 403 contract. Neither mounts the queue, so neither sends
 * a request or writes local state.
 */
export function CommunicantApprovalPage() {
  const { user } = useAuth()
  if (!user) return <ApprovalDeniedPanel denial={APPROVAL_UNAUTHENTICATED} />
  const authorized = hasAnyPermission(user.permissions, [...COMMUNICANT_APPROVAL_AUTHORITY])
  if (!authorized) return <ApprovalDeniedPanel denial={APPROVAL_FORBIDDEN} />
  return <CommunicantApprovals />
}

