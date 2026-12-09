// Tier indicator. Renders at 375px width with approved icon
// primitives only. Zero raw Unicode emojis. Text always names the tier.

import { LockIcon, ShieldIcon, UserIcon, UsersIcon } from './icons'
import type { EffectiveTier } from '../hooks/useMemberTier'

const LABEL: Record<EffectiveTier, string> = {
  GUEST: 'Guest',
  STANDARD_MEMBER: 'Standard Member',
  VERIFIED_COMMUNICANT: 'Verified Communicant',
  NONE: 'Access revoked',
}

export default function TierBadge({
  tier,
  suspended = false,
}: {
  tier: EffectiveTier | null
  suspended?: boolean
}) {
  const known = tier ?? 'GUEST'
  const label = tier === null ? 'Tier loading' : LABEL[known]
  const Icon = known === 'VERIFIED_COMMUNICANT'
    ? ShieldIcon
    : known === 'STANDARD_MEMBER'
      ? UsersIcon
      : known === 'NONE'
        ? LockIcon
        : UserIcon
  return (
    <span
      role="status"
      aria-label={suspended ? `${label} (suspended)` : label}
      className="inline-flex max-w-full items-center gap-1.5 rounded-pill border border-line bg-surface-muted px-2.5 py-1 text-xs font-semibold text-ink-secondary"
    >
      <Icon size={13} />
      <span className="truncate">{label}{suspended ? ' (suspended)' : ''}</span>
    </span>
  )
}
