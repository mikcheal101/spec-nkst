// Clerk communicant approval queue.
// Lists Standard Members awaiting Verified Communicant approval in the
// clerk's church. Approval sends the stored version for optimistic
// locking. A version conflict surfaces a deterministic retry message.

import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useAuth } from '../../../context/AuthContext'
import { showErrorToast, showSuccessToast } from '../../../shared/utils/swal'
import {
  memberTierApi,
  TierVersionConflict,
  type CommunicantApprovalItem,
} from '../../../services/memberTierApi'
import CommunicantApprovalsHeader from './CommunicantApprovalsHeader'
import CommunicantApprovalsStates from './CommunicantApprovalsStates'
import CommunicantApprovalsTable from './CommunicantApprovalsTable'

// Maps an approval failure to the toast message shown to the clerk.
function approvalErrorMessage(err: unknown): string {
  if (err instanceof TierVersionConflict) return 'Record changed. Reload the queue and retry.'
  if (err instanceof Error) return err.message
  return 'Approval failed'
}

export default function CommunicantApprovals() {
  const { user } = useAuth()
  const churchId = user?.churchId ?? ''
  const qc = useQueryClient()
  const [busyId, setBusyId] = useState<string | null>(null)
  const queue = useQuery({
    queryKey: ['communicant-approvals', churchId],
    queryFn: () => memberTierApi.listCommunicantApprovals(churchId),
    enabled: churchId.length > 0,
  })
  const approve = useMutation({
    mutationFn: (item: CommunicantApprovalItem) => memberTierApi.approveCommunicant(item.memberId, item.version),
    onSuccess: () => {
      showSuccessToast('Communicant approved')
      setBusyId(null)
      void qc.invalidateQueries({ queryKey: ['communicant-approvals', churchId] })
    },
    onError: (err: unknown) => {
      setBusyId(null)
      showErrorToast(approvalErrorMessage(err))
    },
  })
  const items = queue.data ?? []
  const ready = !queue.isLoading && !queue.isError
  return (
    <div className="page space-y-6">
      <CommunicantApprovalsHeader />
      <CommunicantApprovalsStates isLoading={queue.isLoading} isError={queue.isError} isEmpty={ready && items.length === 0} />
      {ready && items.length > 0 && (
        <CommunicantApprovalsTable items={items} busyId={busyId} onApprove={(item) => { setBusyId(item.memberId); approve.mutate(item) }} />
      )}
    </div>
  )
}
