import CredentialReveal from '../../../components/CredentialReveal'
import { UserIcon } from '../../../components/icons'
import type { CreationOutcome, CreationOutcomeKind, OneTimeCredential } from '../types'
import { HiddenMemberBanner, MemberOutcomePanel } from './MemberOutcomePanels'

export interface MembersEmptyStateProps {
  emptyMessage: string
}

/** Centered status shown when the directory list is empty. */
export function MembersEmptyState({ emptyMessage }: MembersEmptyStateProps) {
  return (
    <div
      role="status"
      aria-live="polite" className="text-center px-4 py-16 text-ink-muted text-sm">
      <div className="w-12 h-12 rounded-full bg-page mx-auto mt-0 mb-3 flex items-center justify-center text-ink-muted">
        <UserIcon size={14} />
      </div>
      {emptyMessage}
    </div>
  )
}

export interface MemberNoticesProps {
  hiddenMemberName: string | null
  hiddenBannerLabel: string
  hiddenMessage: (name: string) => string
  hiddenRevealLabel: (name: string) => string
  outcome: CreationOutcome | null
  retryFeedback: CreationOutcomeKind | null
  retryBusy: boolean
  outcomeTitle: string
  outcomePending: (name: string) => string
  outcomeFailed: (name: string) => string
  outcomeNotReady: string
  outcomeRetryIssued: string
  outcomeRetryFailed: string
  outcomeRetryPending: string
  outcomeRetry: string
  outcomeRetrying: string
  outcomeDismiss: string
  credential: OneTimeCredential | null
  onRevealHidden: () => void
  onRetry: () => void
  onDismissOutcome: () => void
  onDismissCredential: () => void
}

/** Hidden-by-filters banner, credential outcome panel, and credential reveal. */
export function MemberNotices(props: MemberNoticesProps) {
  return (
    <>
      {props.hiddenMemberName && (
        <HiddenMemberBanner
          name={props.hiddenMemberName}
          bannerLabel={props.hiddenBannerLabel}
          message={props.hiddenMessage(props.hiddenMemberName)}
          revealLabel={props.hiddenRevealLabel(props.hiddenMemberName)}
          onReveal={props.onRevealHidden}
        />
      )}
      {props.outcome && (props.outcome.kind === 'PENDING' || props.outcome.kind === 'FAILED') && (
        <MemberOutcomePanel
          outcome={props.outcome} retryFeedback={props.retryFeedback} retryBusy={props.retryBusy}
          title={props.outcomeTitle}
          pendingMessage={props.outcomePending(props.outcome.name)}
          failedMessage={props.outcomeFailed(props.outcome.name)}
          notReadyMessage={props.outcomeNotReady}
          retryIssued={props.outcomeRetryIssued}
          retryFailed={props.outcomeRetryFailed}
          retryPendingLabel={props.outcomeRetryPending}
          retryLabel={props.outcomeRetry}
          retryingLabel={props.outcomeRetrying}
          dismissLabel={props.outcomeDismiss}
          onRetry={props.onRetry}
          onDismiss={props.onDismissOutcome}
        />
      )}
      {props.credential && (
        <CredentialReveal
          open
          username={props.credential.username}
          temporaryPassword={props.credential.temporaryPassword}
          expiresAt={props.credential.expiresAt}
          onDismiss={props.onDismissCredential}
        />
      )}
    </>
  )
}
