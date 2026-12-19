import { useEffect, useId, useRef } from 'react'
import type { ReactNode } from 'react'
import {
  alertBase,
  alertVariants,
  buttonBase,
  buttonVariants,
  buttonWrap,
  labelWrap,
} from '../../../shared/ui/primitives'

interface ReviewDialogShellProps {
  open: boolean
  title: string
  testId: string
  onClose: () => void
  children: ReactNode
}

export function ReviewDialogShell(props: ReviewDialogShellProps) {
  const titleId = useId()
  const dialogRef = useRef<HTMLDivElement>(null)
  const { open, onClose } = props
  useEffect(() => {
    if (!open) return
    dialogRef.current?.querySelector<HTMLElement>('[data-autofocus]')?.focus()
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose()
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [open, onClose])
  if (!open) return null
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center overflow-y-auto bg-ink/50 p-4" onClick={onClose}>
      <div
        ref={dialogRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        data-testid={props.testId}
        className="w-full max-w-[min(32rem,calc(100vw-2rem))] rounded-card border border-line bg-surface p-6 shadow-overlay"
        onClick={(event) => event.stopPropagation()}
      >
        <h2 id={titleId} className={`${labelWrap} text-lg font-semibold text-ink`}>{props.title}</h2>
        {props.children}
      </div>
    </div>
  )
}

interface ReviewDecisionMetaProps {
  prefix: string
  version: number
  idempotencyKey: string
  onRegenerateKey: () => void
}

export function ReviewDecisionMeta(props: ReviewDecisionMetaProps) {
  return (
    <dl className="mt-4 flex flex-col gap-2 text-sm">
      <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
        <dt className="font-medium text-ink">Version</dt>
        <dd data-testid={`${props.prefix}-version`} className="text-ink-secondary">{props.version}</dd>
      </div>
      <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
        <dt className="font-medium text-ink">Idempotency key</dt>
        <dd data-testid={`${props.prefix}-idempotency-key`} className="min-w-0 break-all text-ink-secondary">{props.idempotencyKey}</dd>
        <button
          type="button"
          data-testid={`${props.prefix}-regenerate-key`}
          onClick={props.onRegenerateKey}
          className={`${buttonBase} ${buttonVariants.secondary} ${buttonWrap} min-h-[44px]`}
        >
          New key
        </button>
      </div>
    </dl>
  )
}

export function ReviewServerError(props: { prefix: string; message: string | null }) {
  if (!props.message) return null
  return (
    <p role="alert" data-testid={`${props.prefix}-error`} className={`${alertBase} ${alertVariants.error} mt-4`}>
      {props.message}
    </p>
  )
}

interface ReviewDialogActionsProps {
  prefix: string
  pending: boolean
  autofocusCancel?: boolean
  confirmLabel: string
  pendingLabel: string
  danger?: boolean
  onCancel: () => void
  onConfirm: () => void
}

export function ReviewDialogActions(props: ReviewDialogActionsProps) {
  return (
    <div className="mt-6 flex min-w-0 max-w-full flex-wrap justify-end gap-2">
      <button type="button" data-testid={`${props.prefix}-cancel`} data-autofocus={props.autofocusCancel || undefined} onClick={props.onCancel} disabled={props.pending} className={`${buttonBase} ${buttonVariants.secondary} ${buttonWrap} min-h-[44px] min-w-[44px]`}>
        Cancel
      </button>
      <button type="button" data-testid={`${props.prefix}-confirm`} onClick={props.onConfirm} disabled={props.pending} className={`${buttonBase} ${props.danger ? buttonVariants.danger : buttonVariants.primary} ${buttonWrap} min-h-[44px] min-w-[44px]`}>
        {props.pending ? props.pendingLabel : props.confirmLabel}
      </button>
    </div>
  )
}
