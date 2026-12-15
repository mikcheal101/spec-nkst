export const VERIFICATION_REASON_MIN_LENGTH = 10
export const VERIFICATION_REASON_MAX_LENGTH = 500

/** Reason rule shared with the server: 10 to 500 characters after trim. */
export function validateVerificationReason(value: string): string | null {
  const trimmed = value.trim()
  if (trimmed.length === 0) return 'Enter a reason for this decision.'
  if (trimmed.length < VERIFICATION_REASON_MIN_LENGTH) {
    return `Reason must hold at least ${VERIFICATION_REASON_MIN_LENGTH} characters after trim.`
  }
  if (trimmed.length > VERIFICATION_REASON_MAX_LENGTH) {
    return `Reason must hold at most ${VERIFICATION_REASON_MAX_LENGTH} characters after trim.`
  }
  return null
}

/** One unique key per review action, sent as the Idempotency-Key header. */
export function createReviewIdempotencyKey(): string {
  const cryptoRef = globalThis.crypto as Crypto | undefined
  if (typeof cryptoRef?.randomUUID === 'function') return cryptoRef.randomUUID()
  if (typeof cryptoRef?.getRandomValues === 'function') {
    const bytes = cryptoRef.getRandomValues(new Uint8Array(16))
    return Array.from(bytes, (byte) => byte.toString(16).padStart(2, '0')).join('')
  }
  return `review-${Date.now().toString(36)}`
}

export interface VerificationReviewTarget {
  submissionId: string
  memberName: string
  version: number
}

export interface VerificationApproveDecision {
  submissionId: string
  version: number
  idempotencyKey: string
}

export interface VerificationRejectDecision {
  submissionId: string
  version: number
  idempotencyKey: string
  reason: string
  reasons: string[]
}

export function toRejectDecision(
  submission: VerificationReviewTarget,
  idempotencyKey: string,
  reason: string,
): VerificationRejectDecision {
  const trimmed = reason.trim()
  return {
    submissionId: submission.submissionId,
    version: submission.version,
    idempotencyKey,
    reason: trimmed,
    reasons: [trimmed],
  }
}
