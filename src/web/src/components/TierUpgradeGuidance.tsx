// Upgrade guidance panel.
// Guides Guests through onboarding and Standard Members through
// communicant verification. Refreshes tier state after each step.
// Uses approved icon primitives with zero raw Unicode emojis.

import { CheckIcon, DocumentIcon, UserPlusIcon } from './icons'
import { useTierSession } from '../hooks/useTierSession'
import type { MemberTier } from '../hooks/useMemberTier'

const GUEST_STEPS = [
  'Confirm your profile details with your church office.',
  'Complete the member onboarding checklist.',
  'Refresh your status to receive the Standard Member tier.',
]

const STANDARD_STEPS = [
  'Submit baptism details for clerk review.',
  'Submit communicant details for clerk review.',
  'Refresh your status after the clerk approves.',
]

export default function TierUpgradeGuidance({ tier }: { tier: MemberTier | null }) {
  const { refreshing, refresh } = useTierSession()
  if (tier !== 'GUEST' && tier !== 'STANDARD_MEMBER') return null
  const steps = tier === 'GUEST' ? GUEST_STEPS : STANDARD_STEPS
  const title = tier === 'GUEST' ? 'Become a Standard Member' : 'Become a Verified Communicant'
  const LeadIcon = tier === 'GUEST' ? UserPlusIcon : DocumentIcon
  return (
    <section
      aria-label={title}
      className="w-full max-w-full rounded-card border border-line bg-surface px-4 py-4"
    >
      <div className="flex min-w-0 items-center gap-2.5">
        <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-accent/10 text-accent-strong">
          <LeadIcon size={16} />
        </span>
        <h2 className="truncate text-sm font-semibold text-ink">{title}</h2>
      </div>
      <ol className="mt-3 space-y-2">
        {steps.map((step) => (
          <li key={step} className="flex min-w-0 items-start gap-2 text-xs text-ink-secondary">
            <span className="mt-0.5 flex shrink-0 text-success">
              <CheckIcon size={13} />
            </span>
            <span className="min-w-0">{step}</span>
          </li>
        ))}
      </ol>
      <button
        type="button"
        onClick={() => { void refresh() }}
        disabled={refreshing}
        className="mt-3 inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent bg-accent-strong px-4 py-2.5 text-sm font-medium text-ink-inverse hover:bg-nav disabled:cursor-not-allowed disabled:opacity-55"
      >
        {refreshing ? 'Refreshing status...' : 'Refresh my status'}
      </button>
    </section>
  )
}
