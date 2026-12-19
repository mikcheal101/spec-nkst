// Approval queue table. One row per pending member.
import { CheckIcon, ShieldIcon, UserIcon } from '../../../components/icons'
import type { CommunicantApprovalItem } from '../../../services/memberTierApi'

interface CommunicantApprovalsTableProps {
  items: CommunicantApprovalItem[]
  busyId: string | null
  onApprove: (item: CommunicantApprovalItem) => void
}

function CommunicantApprovalRow({
  item,
  busy,
  onApprove,
}: {
  item: CommunicantApprovalItem
  busy: boolean
  onApprove: (item: CommunicantApprovalItem) => void
}) {
  return (
    <tr key={item.memberId}>
      <td>
        <div className="flex min-w-0 items-center gap-2.5">
          <span className="flex h-8.5 w-8.5 shrink-0 items-center justify-center rounded-full bg-avatar-ember text-white"><UserIcon size={15} /></span>
          <span className="truncate font-semibold text-sm">{item.fullName}</span>
        </div>
      </td>
      <td className="text-caption">{item.baptismApproved ? 'Approved' : 'Pending'}</td>
      <td className="text-caption">{item.communicantApproved ? 'Approved' : 'Pending'}</td>
      <td className="text-right settings-td-actions">
        <button
          type="button"
          disabled={busy || !item.baptismApproved || !item.communicantApproved}
          onClick={() => onApprove(item)}
          aria-label={`Approve ${item.fullName}`}
          className="inline-flex items-center gap-1.5 rounded-md border border-transparent bg-accent px-3 py-2 text-xs font-medium text-on-accent hover:bg-accent-hover disabled:cursor-not-allowed disabled:opacity-55">
          <ShieldIcon size={13} />
          <CheckIcon size={13} />
          <span>Approve</span>
        </button>
      </td>
    </tr>
  )
}

export default function CommunicantApprovalsTable({ items, busyId, onApprove }: CommunicantApprovalsTableProps) {
  return (
    <div className="overflow-x-auto settings-table-wrap" tabIndex={0} role="region" aria-label="Communicant approvals">
      <table className="w-full border-collapse text-sm settings-table">
        <thead>
          <tr><th>Member</th><th>Baptism</th><th>Communicant</th><th className="text-right settings-th-actions">Action</th></tr>
        </thead>
        <tbody>
          {items.map((item) => (
            <CommunicantApprovalRow
              key={item.memberId}
              item={item}
              busy={busyId === item.memberId}
              onApprove={onApprove}
            />
          ))}
        </tbody>
      </table>
    </div>
  )
}
