// Loading, error, and empty states for the approval queue.
import Skeleton from '../../../shared/components/Skeleton'

interface CommunicantApprovalsStatesProps {
  isLoading: boolean
  isError: boolean
  isEmpty: boolean
}

export default function CommunicantApprovalsStates({ isLoading, isError, isEmpty }: CommunicantApprovalsStatesProps) {
  if (isLoading) return <Skeleton.Table rows={4} cols={4} />
  if (isError) {
    return (
      <div role="alert" className="rounded-card border border-line bg-surface px-4 py-6 text-center text-sm text-ink-secondary">
        Access denied
      </div>
    )
  }
  if (isEmpty) {
    return (
      <div className="px-4 py-16 text-center text-sm text-ink-muted">No pending approvals.</div>
    )
  }
  return null
}
