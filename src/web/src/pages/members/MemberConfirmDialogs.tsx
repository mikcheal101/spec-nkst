import ConfirmDialog from '../../shared/components/ConfirmDialog'
import type { Person } from './memberTypes'

export interface MemberConfirmDialogsProps {
  discardOpen: boolean
  discardTitle: string
  discardMessage: string
  discardConfirm: string
  discardCancel: string
  deleteTarget: Person | null
  deleteTitle: string
  deleteMessage: string
  deletePending: boolean
  adminTarget: Person | null
  adminPending: boolean
  churchHasAdmin: (churchId: number) => boolean
  onConfirmDiscard: () => void
  onCancelDiscard: () => void
  onConfirmDelete: () => void
  onCancelDelete: () => void
  onConfirmAdmin: () => void
  onCancelAdmin: () => void
}

function adminMessage(adminTarget: Person, churchHasAdmin: (churchId: number) => boolean): string {
  const name = [adminTarget.firstName, adminTarget.lastName].filter(Boolean).join(' ')
  if (adminTarget.admin) {
    return `${name} is already the admin of ${adminTarget.church?.name ?? 'their church'}.`
  }
  if (adminTarget.church?.id && churchHasAdmin(adminTarget.church.id)) {
    return `${adminTarget.church?.name ?? 'This church'} already has an admin. This will replace the current admin with ${name}.`
  }
  return `Are you sure you want to make ${name} the admin of ${adminTarget.church?.name ?? 'their church'}?`
}

/** Discard, delete, and make-admin confirmations for the directory.
 * Each dialog renders on a light high-contrast surface. The stack keeps
 * a 16px gap between dialogs. */
export function MemberConfirmDialogs(props: MemberConfirmDialogsProps) {
  return (
    <div className="member-confirm-stack flex flex-col gap-4">
      <ConfirmDialog
        open={props.discardOpen}
        title={props.discardTitle}
        message={props.discardMessage}
        confirmLabel={props.discardConfirm}
        cancelLabel={props.discardCancel}
        onConfirm={props.onConfirmDiscard}
        onCancel={props.onCancelDiscard}
        danger
      />
      <ConfirmDialog
        open={!!props.deleteTarget}
        title={props.deleteTitle}
        message={props.deleteMessage}
        onConfirm={props.onConfirmDelete}
        onCancel={props.onCancelDelete}
        danger
        loading={props.deletePending}
      />
      <ConfirmDialog
        open={!!props.adminTarget}
        title="Make Church Admin"
        message={props.adminTarget ? adminMessage(props.adminTarget, props.churchHasAdmin) : ''}
        confirmLabel="Make Admin"
        onConfirm={props.onConfirmAdmin}
        onCancel={props.onCancelAdmin}
        loading={props.adminPending}
      />
    </div>
  )
}
