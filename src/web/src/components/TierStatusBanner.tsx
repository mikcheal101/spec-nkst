// Member tier status banner.
// Shows the current tier and verification guidance. Uses approved icon
// primitives with zero raw Unicode emojis. Safe at 375px viewport width.

import { MegaphoneIcon } from './icons'
import TierBadge from './TierBadge'
import type { MemberTierView } from '../hooks/useMemberTier'

function guidance(state: MemberTierView): string {
  if (state.revoked) return 'Access revoked. Contact your church admin to request reinstatement.'
  if (state.suspended) return 'Account suspended. Guest-level access only: general announcements remain visible.'
  if (state.tier === 'GUEST') return 'Complete member onboarding to become a Standard Member.'
  if (state.tier === 'STANDARD_MEMBER') return 'Submit baptism and communicant details for Verified Communicant review.'
  if (state.tier === 'VERIFIED_COMMUNICANT') return 'Full member access active in your assigned church.'
  return 'Checking membership tier.'
}

export default function TierStatusBanner({ state }: { state: MemberTierView }) {
  return (
    <div
      role="status"
      className="flex w-full max-w-full flex-wrap items-center gap-2.5 rounded-card border border-line bg-surface px-4 py-3 text-sm"
    >
      <span className="flex shrink-0 items-center text-accent-strong">
        <MegaphoneIcon size={16} />
      </span>
      <TierBadge tier={state.effectiveTier} suspended={state.suspended && !state.revoked} />
      <p className="min-w-0 flex-1 basis-40 text-xs text-ink-secondary">{guidance(state)}</p>
    </div>
  )
}
