// Tier route gate.
// Blocks tiers that must not open a route. Unknown tier (null) renders
// children: the backend remains the authority and denies by itself.
// Denial follows the guard contract: message is always `Access denied`.

import type { ReactNode } from 'react'
import { LockIcon } from './icons'
import { useMemberTier, type EffectiveTier } from '../hooks/useMemberTier'

export default function TierGate({
  blockedTiers,
  children,
}: {
  blockedTiers: EffectiveTier[]
  children: ReactNode
}) {
  const { effectiveTier } = useMemberTier()
  if (effectiveTier === null || !blockedTiers.includes(effectiveTier)) return <>{children}</>
  return (
    <div className="page space-y-4" role="alert" aria-live="assertive">
      <div className="mx-auto flex w-full max-w-md flex-col items-center gap-3 rounded-card border border-line bg-surface px-4 py-10 text-center">
        <span className="flex h-10 w-10 items-center justify-center rounded-lg bg-danger-surface text-danger">
          <LockIcon size={18} decorative={false} label="Restricted" />
        </span>
        <h1 className="text-lg font-semibold text-ink">Access denied</h1>
        <p className="text-sm text-ink-secondary">
          Your current tier cannot open this page. Complete onboarding or request approval to gain access.
        </p>
      </div>
    </div>
  )
}
