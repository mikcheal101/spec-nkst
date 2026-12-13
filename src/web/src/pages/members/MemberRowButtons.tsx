import type { MouseEvent as ReactMouseEvent } from 'react'
import { EditIcon, EyeIcon, ShieldIcon, TrashIcon } from '../../components/icons'
import type { Person } from './memberTypes'

export interface RowCapabilities {
  canEditRow: boolean
  canDeleteRow: boolean
  canMakeAdminRow: boolean
  isAdmin: boolean
  adminPending: boolean
  churchAlreadyHasAdmin: boolean
}

export function rowCapabilities(
  p: Person,
  currentUserId: string | number | undefined,
  canUpdate: boolean,
  canDelete: boolean,
  canMakeAdmin: boolean,
  churchHasAdmin: Map<number, boolean>,
  adminPending: boolean,
): RowCapabilities {
  const isSelf = currentUserId !== undefined
    && p.userId !== undefined && String(p.userId) === String(currentUserId)
  const isAdmin = p.admin === true
  return {
    canEditRow: canUpdate && !isSelf,
    canDeleteRow: canDelete && !isSelf,
    canMakeAdminRow: canMakeAdmin && !isSelf,
    isAdmin,
    adminPending,
    churchAlreadyHasAdmin: !isAdmin && !!p.church?.id && !!churchHasAdmin.get(p.church.id),
  }
}

export interface RowButtonProps extends RowCapabilities {
  touch: boolean
  onView: (e: ReactMouseEvent<HTMLButtonElement>) => void
  onEdit: (e: ReactMouseEvent<HTMLButtonElement>) => void
  onAdmin: (e: ReactMouseEvent<HTMLButtonElement>) => void
  onDelete: (e: ReactMouseEvent<HTMLButtonElement>) => void
}

/** View/edit/admin/delete buttons shared by the table and mobile cards. */
export function MemberRowButtons(props: RowButtonProps) {
  const base = props.touch
    ? 'btn-icon members-touch inline-flex min-h-[44px] min-w-[44px] items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink'
    : 'inline-flex h-8 w-8 items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink btn-icon'
  return (
    <>
      <button tabIndex={0} className={base} data-tooltip="View" aria-label="View" onClick={props.onView}>
        <EyeIcon size={15} />
      </button>
      {props.canEditRow && (
        <button tabIndex={0} className={base} data-tooltip="Edit" aria-label="Edit" onClick={props.onEdit}>
          <EditIcon size={14} />
        </button>
      )}
      {props.canMakeAdminRow && (
        <button
          tabIndex={0}
          className={base}
          data-tooltip={props.isAdmin ? 'Church admin' : 'Make admin'} aria-label={props.isAdmin ? 'Church admin' : 'Make admin'}
          style={{
            color: props.isAdmin
              ? 'var(--color-success)'
              : props.churchAlreadyHasAdmin
                ? 'var(--color-accent)'
                : 'var(--color-accent)',
          }}
          disabled={props.isAdmin || props.adminPending}
          onClick={props.onAdmin}
        >
          <ShieldIcon filled={props.isAdmin} size={13} />
        </button>
      )}
      {props.canDeleteRow && (
        <button
          tabIndex={0} data-tooltip="Delete" aria-label="Delete"
          className={`${base} border-danger/30 text-danger hover:bg-danger-surface`}
          onClick={props.onDelete}
        >
          <TrashIcon size={14} />
        </button>
      )}
    </>
  )
}
