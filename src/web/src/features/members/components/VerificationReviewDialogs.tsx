import { useEffect, useId, useState } from 'react'
import { inputBase, labelWrap } from '../../../shared/ui/primitives'
import {
  VERIFICATION_REASON_MAX_LENGTH,
  toRejectDecision,
  validateVerificationReason,
  type VerificationApproveDecision,
  type VerificationRejectDecision,
  type VerificationReviewTarget,
} from '../logic/verificationReviewDecisions'
import {
  ReviewDialogActions,
  ReviewDialogShell,
  ReviewDecisionMeta,
  ReviewServerError,
} from './VerificationReviewDialogParts'

export interface VerificationApproveDialogProps {
  submission: VerificationReviewTarget | null
  pending: boolean
  serverError: string | null
  idempotencyKey: string
  onRegenerateKey: () => void
  onClose: () => void
  onConfirm: (decision: VerificationApproveDecision) => void
}

export interface VerificationRejectDialogProps {
  submission: VerificationReviewTarget | null
  pending: boolean
  serverError: string | null
  idempotencyKey: string
  onRegenerateKey: () => void
  onClose: () => void
  onConfirm: (decision: VerificationRejectDecision) => void
}

interface RejectReasonFieldProps {
  reason: string
  reasonError: string | null
  pending: boolean
  onChange: (value: string) => void
}

function RejectReasonField(props: RejectReasonFieldProps) {
  const errorId = useId()
  const countId = useId()
  return (
    <div className="mt-4 flex flex-col gap-1.5">
      <label htmlFor="reject-reason" className={`${labelWrap} text-sm font-medium text-ink`}>Reason</label>
      <textarea
        id="reject-reason"
        data-testid="reject-reason"
        data-autofocus
        value={props.reason}
        rows={4}
        maxLength={600}
        disabled={props.pending}
        aria-invalid={props.reasonError ? true : undefined}
        aria-describedby={`${countId}${props.reasonError ? ` ${errorId}` : ''}`}
        onChange={(event) => props.onChange(event.target.value)}
        className={inputBase}
      />
      <p id={countId} data-testid="reject-reason-count" className="text-xs text-ink-muted">{props.reason.trim().length} / {VERIFICATION_REASON_MAX_LENGTH} characters</p>
      {props.reasonError ? <p id={errorId} role="alert" data-testid="reject-reason-error" className="text-sm text-danger">{props.reasonError}</p> : null}
    </div>
  )
}

/** Approve confirmation. Shows version and idempotency key; no reason is sent. */
export function VerificationApproveDialog(props: VerificationApproveDialogProps) {
  const open = props.submission !== null
  const confirm = () => {
    if (!props.submission || props.pending) return
    props.onConfirm({
      submissionId: props.submission.submissionId,
      version: props.submission.version,
      idempotencyKey: props.idempotencyKey,
    })
  }
  return (
    <ReviewDialogShell open={open} title={`Approve ${props.submission?.memberName ?? 'submission'}`} testId="approve-dialog" onClose={props.onClose}>
      <p className={`${labelWrap} mt-1 text-sm leading-relaxed text-ink-secondary`}>
        This marks the submission as verified. The member gains restricted capabilities at once.
      </p>
      {props.submission ? (
        <ReviewDecisionMeta prefix="approve" version={props.submission.version} idempotencyKey={props.idempotencyKey} onRegenerateKey={props.onRegenerateKey} />
      ) : null}
      <ReviewServerError prefix="approve" message={props.serverError} />
      <ReviewDialogActions prefix="approve" pending={props.pending} autofocusCancel confirmLabel="Approve" pendingLabel="Approving…" onCancel={props.onClose} onConfirm={confirm} />
    </ReviewDialogShell>
  )
}

/** Reject dialog with mandatory reason input (10 to 500 characters after trim). */
export function VerificationRejectDialog(props: VerificationRejectDialogProps) {
  const [reason, setReason] = useState('')
  const [reasonError, setReasonError] = useState<string | null>(null)
  const submissionId = props.submission?.submissionId
  useEffect(() => {
    setReason('')
    setReasonError(null)
  }, [submissionId])
  const changeReason = (value: string) => {
    setReason(value)
    if (reasonError) setReasonError(validateVerificationReason(value))
  }
  const submit = () => {
    if (!props.submission || props.pending) return
    const failure = validateVerificationReason(reason)
    setReasonError(failure)
    if (failure) return
    props.onConfirm(toRejectDecision(props.submission, props.idempotencyKey, reason))
  }
  return (
    <ReviewDialogShell open={props.submission !== null} title={`Reject ${props.submission?.memberName ?? 'submission'}`} testId="reject-dialog" onClose={props.onClose}>
      <p className={`${labelWrap} mt-1 text-sm leading-relaxed text-ink-secondary`}>
        The member sees this reason. It must hold 10 to 500 characters after trim.
      </p>
      {props.submission ? (
        <ReviewDecisionMeta prefix="reject" version={props.submission.version} idempotencyKey={props.idempotencyKey} onRegenerateKey={props.onRegenerateKey} />
      ) : null}
      <RejectReasonField reason={reason} reasonError={reasonError} pending={props.pending} onChange={changeReason} />
      <ReviewServerError prefix="reject" message={props.serverError} />
      <ReviewDialogActions prefix="reject" pending={props.pending} confirmLabel="Reject" pendingLabel="Rejecting…" danger onCancel={props.onClose} onConfirm={submit} />
    </ReviewDialogShell>
  )
}
