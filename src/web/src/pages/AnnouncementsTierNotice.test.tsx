// Announcements tier-notice extract test.
// Proves the notice renders nothing while the tier is unknown, shows the
// status banner once known, and names the hidden restricted count with the
// exact singular/plural denial copy.

import { render, screen } from '@testing-library/react'
import type { MemberTierView } from '../hooks/useMemberTier'

vi.mock('../hooks/useTierSession', () => ({
  useTierSession: () => ({ state: null, refreshing: false, refresh: vi.fn() }),
}))

import AnnouncementsTierNotice from './AnnouncementsTierNotice'

function view(overrides: Partial<MemberTierView> = {}): MemberTierView {
  return {
    tier: 'GUEST',
    suspended: false,
    revoked: false,
    version: 1,
    churchId: 'c-1',
    updatedAt: 1,
    effectiveTier: 'GUEST',
    isGuestLevel: true,
    canSeeTargeted: false,
    canSeeCommunicantOnly: false,
    ...overrides,
  }
}

describe('AnnouncementsTierNotice', () => {
  it('renders nothing while the tier is unknown', () => {
    const { container } = render(<AnnouncementsTierNotice tierKnown={false} tier={view()} hiddenCount={3} />)
    expect(container.textContent).toBe('')
  })

  it('shows the banner without a denial when nothing is hidden', () => {
    render(<AnnouncementsTierNotice tierKnown tier={view()} hiddenCount={0} />)
    expect(screen.getAllByRole('status')).toHaveLength(2)
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('names a single hidden announcement with singular copy', () => {
    render(<AnnouncementsTierNotice tierKnown tier={view()} hiddenCount={1} />)
    const alert = screen.getByRole('alert')
    expect(alert).toHaveTextContent('1 restricted announcement is hidden. Access denied.')
  })

  it('names several hidden announcements with plural copy', () => {
    render(<AnnouncementsTierNotice tierKnown tier={view()} hiddenCount={2} />)
    expect(screen.getByRole('alert')).toHaveTextContent('2 restricted announcements are hidden. Access denied.')
  })

  it('shows Standard Member upgrade guidance for a known tier', () => {
    render(
      <AnnouncementsTierNotice
        tierKnown
        tier={view({ tier: 'STANDARD_MEMBER', effectiveTier: 'STANDARD_MEMBER', isGuestLevel: false, canSeeTargeted: true })}
        hiddenCount={0}
      />,
    )
    expect(screen.getByText('Become a Verified Communicant')).toBeInTheDocument()
  })
})
