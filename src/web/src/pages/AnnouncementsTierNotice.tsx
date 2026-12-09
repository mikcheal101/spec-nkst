import TierStatusBanner from '../components/TierStatusBanner'
import TierUpgradeGuidance from '../components/TierUpgradeGuidance'
import type { MemberTierView } from '../hooks/useMemberTier'

interface AnnouncementsTierNoticeProps {
  tierKnown: boolean
  tier: MemberTierView
  hiddenCount: number
}

export default function AnnouncementsTierNotice({ tierKnown, tier, hiddenCount }: AnnouncementsTierNoticeProps) {
  if (!tierKnown) return null
  return (
    <div className="w-full max-w-full space-y-3">
      <TierStatusBanner state={tier} />
      {hiddenCount > 0 && (
        <div role="alert" className="w-full max-w-full rounded-card border border-line bg-surface px-4 py-3 text-xs text-ink-secondary">
          {hiddenCount} restricted announcement{hiddenCount !== 1 ? 's are' : ' is'} hidden. Access denied.
        </div>
      )}
      <TierUpgradeGuidance tier={tier.tier} />
    </div>
  )
}
