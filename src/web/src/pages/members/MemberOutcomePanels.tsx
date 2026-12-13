import type { CreationOutcome, CreationOutcomeKind } from './memberTypes'

export interface HiddenMemberBannerProps {
  name: string
  revealLabel: string
  message: string
  bannerLabel: string
  onReveal: () => void
}

/** Notice shown when the new member is hidden by active filters. */
export function HiddenMemberBanner(props: HiddenMemberBannerProps) {
  return (
    <section
      role="status"
      aria-live="polite"
      aria-label={props.bannerLabel} className="flex items-center justify-between gap-3 flex-wrap mb-4 px-4 py-3 border border-line rounded-md bg-surface text-ink-secondary text-caption">
      <span>{props.message}</span>
      <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={props.onReveal}>
        {props.revealLabel}
      </button>
    </section>
  )
}

export interface OutcomePanelProps {
  outcome: CreationOutcome
  retryFeedback: CreationOutcomeKind | null
  retryBusy: boolean
  title: string
  pendingMessage: string
  failedMessage: string
  notReadyMessage: string
  retryIssued: string
  retryFailed: string
  retryPendingLabel: string
  retryLabel: string
  retryingLabel: string
  dismissLabel: string
  onRetry: () => void
  onDismiss: () => void
}

/** Pending/failed credential outcome with retry and dismiss actions. */
export function MemberOutcomePanel(props: OutcomePanelProps) {
  const { outcome } = props
  return (
    <section
      role="status"
      aria-live="polite"
      aria-label={props.title} className="mb-4 px-4 py-3.5 border border-edge-accent-35 rounded-md bg-tint-accent-surface-8 text-ink text-caption">
      <p className="m-0 font-semibold">
        {outcome.kind === 'FAILED' ? props.failedMessage : props.pendingMessage}
      </p>
      <p className="mt-1 text-ink-secondary">
        {props.notReadyMessage}
      </p>
      {props.retryFeedback && (
        <p className="mt-1 text-ink-secondary">
          {props.retryFeedback === 'ISSUED'
            ? props.retryIssued
            : props.retryFeedback === 'FAILED'
              ? props.retryFailed
              : props.retryPendingLabel}
        </p>
      )}
      <div className="flex gap-2 mt-2.5 flex-wrap">
        <button
          type="button"
          className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted"
          disabled={props.retryBusy}
          onClick={props.onRetry}
        >
          {props.retryBusy && <span className="inline-block h-4 w-4 animate-spin rounded-full border-2 border-current border-t-transparent mf-spinner" />}
          {props.retryBusy ? props.retryingLabel : props.retryLabel}
        </button>
        <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={props.onDismiss}>
          {props.dismissLabel}
        </button>
      </div>
    </section>
  )
}
