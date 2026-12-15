// T042 [US4] Restricted-capability denial copy with status (FR-016, FR-017).
// Presentational only: the server decision stays authoritative and this
// component performs no fetch. It renders denial copy for pending and
// rejected states, availability copy for verified, and a generic gated
// copy for any other state (for example onboarding_incomplete).
// No-leak rules: the raw status string, request identifiers, church scope,
// and reviewer identity never render. The rejection reason renders verbatim
// only when the caller supplies it. React escapes the reason as text.
// Accessibility: pending, gated, and verified use role="status" with
// polite live updates. Rejected uses role="alert". Layout wraps at 375 px
// with no horizontal overflow. The notice holds no interactive controls,
// so no focus trap or focus return applies.

export type MemberRestrictedStatus =
  | 'pending_verification'
  | 'verified'
  | 'rejected'
  | 'onboarding_incomplete'

export interface MemberRestrictedNoticeProps {
  /** Server verification state. Unknown values render the generic gated copy. */
  status: MemberRestrictedStatus | string
  /** Verbatim rejection reason. Shown only for rejected status when non-empty. */
  rejectionReason?: string
  /** Restricted feature name used inside the copy. Defaults when blank. */
  featureLabel?: string
}

type NoticeKind = 'pending' | 'rejected' | 'verified' | 'gated'

function toNoticeKind(status: string): NoticeKind {
  if (status === 'verified') return 'verified'
  if (status === 'rejected') return 'rejected'
  if (status === 'pending_verification') return 'pending'
  return 'gated'
}

function toFeatureLabel(featureLabel: string | undefined): string {
  const trimmed = featureLabel?.trim() ?? ''
  return trimmed ? trimmed : 'this restricted feature'
}

function toReason(rejectionReason: string | undefined): string | null {
  const trimmed = rejectionReason?.trim() ?? ''
  return trimmed ? trimmed : null
}

const NOTICE_CLASS =
  'mb-4 w-full max-w-full px-4 py-3.5 border rounded-md text-caption'

function PendingNotice({ feature }: { feature: string }) {
  return (
    <section
      role="status"
      aria-live="polite"
      aria-label="Restricted access pending"
      data-testid="restricted-notice-pending"
      className={`${NOTICE_CLASS} border-line bg-surface text-ink-secondary`}
    >
      <p className="m-0 font-semibold">Restricted access is pending.</p>
      <p className="mt-1 break-words">
        Your profile is under review. {feature} unlocks after approval. We will
        notify you when a decision is made.
      </p>
    </section>
  )
}

function RejectedNotice({ feature, reason }: { feature: string; reason: string | null }) {
  return (
    <section
      role="alert"
      aria-label="Restricted access denied"
      data-testid="restricted-notice-rejected"
      className={`${NOTICE_CLASS} border-edge-accent-35 bg-tint-accent-surface-8 text-ink`}
    >
      <p className="m-0 font-semibold">Restricted access is denied.</p>
      <p className="mt-1 break-words">
        Your verification was rejected. {feature} stays unavailable.
      </p>
      {reason ? (
        <p data-testid="restricted-notice-reason" className="mt-1 break-words">
          Reason: {reason}
        </p>
      ) : null}
      <p className="mt-1 break-words">
        Correct the details and resubmit for a new review. History is preserved.
      </p>
    </section>
  )
}

function VerifiedNotice({ feature }: { feature: string }) {
  return (
    <section
      role="status"
      aria-live="polite"
      aria-label="Restricted access available"
      data-testid="restricted-notice-verified"
      className={`${NOTICE_CLASS} border-line bg-surface text-ink-secondary`}
    >
      <p className="m-0 font-semibold">Verification complete.</p>
      <p className="mt-1 break-words">
        Restricted access is available. You can now use {feature}.
      </p>
    </section>
  )
}

function GatedNotice({ feature }: { feature: string }) {
  return (
    <section
      role="status"
      aria-live="polite"
      aria-label="Restricted access unavailable"
      data-testid="restricted-notice-gated"
      className={`${NOTICE_CLASS} border-line bg-surface text-ink-secondary`}
    >
      <p className="m-0 font-semibold">Restricted access is not available.</p>
      <p className="mt-1 break-words">
        Complete verification to use {feature}.
      </p>
    </section>
  )
}

/** Status-aware denial copy for a restricted capability. */
export function MemberRestrictedNotice(props: MemberRestrictedNoticeProps) {
  const kind = toNoticeKind(props.status)
  const feature = toFeatureLabel(props.featureLabel)
  if (kind === 'verified') return <VerifiedNotice feature={feature} />
  if (kind === 'rejected') {
    return <RejectedNotice feature={feature} reason={toReason(props.rejectionReason)} />
  }
  if (kind === 'pending') return <PendingNotice feature={feature} />
  return <GatedNotice feature={feature} />
}

export default MemberRestrictedNotice
