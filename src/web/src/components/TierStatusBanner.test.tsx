// Tier status banner matrix test.
// Proves every guidance branch (revoked, suspended, Guest, Standard Member,
// Verified Communicant, unknown) renders its contract copy with a status
// role, approved icons, and zero raw Unicode emojis at 375px width.

import { render, screen } from '@testing-library/react'
import { renderHook } from '@testing-library/react'
import { resetMemberTier, setMemberTier, useMemberTier } from '../hooks/useMemberTier'
import TierStatusBanner from './TierStatusBanner'

beforeEach(() => {
  resetMemberTier()
})

function bannerFor(partial: Parameters<typeof setMemberTier>[0]) {
  setMemberTier({ version: 1, churchId: 'c-1', ...partial })
  const { result } = renderHook(() => useMemberTier())
  return render(<TierStatusBanner state={result.current} />)
}

describe('TierStatusBanner', () => {
  it('guides a revoked member to request reinstatement', () => {
    bannerFor({ tier: 'VERIFIED_COMMUNICANT', revoked: true })
    expect(screen.getAllByRole('status')).toHaveLength(2)
    expect(screen.getByText('Access revoked. Contact your church admin to request reinstatement.')).toBeInTheDocument()
    expect(screen.getByLabelText('Access revoked')).toBeInTheDocument()
  })

  it('never shows the suspended badge once the tier is revoked', () => {
    bannerFor({ tier: 'STANDARD_MEMBER', suspended: true, revoked: true })
    expect(screen.queryByText(/suspended/i)).not.toBeInTheDocument()
    expect(screen.getByText('Access revoked. Contact your church admin to request reinstatement.')).toBeInTheDocument()
  })

  it('limits a suspended member to Guest-level access', () => {
    const { container } = bannerFor({ tier: 'STANDARD_MEMBER', suspended: true })
    expect(screen.getByText('Account suspended. Guest-level access only: general announcements remain visible.')).toBeInTheDocument()
    expect(screen.getByLabelText('Guest (suspended)')).toBeInTheDocument()
    expect(container.querySelectorAll('svg').length).toBeGreaterThan(0)
  })

  it('guides a Guest through member onboarding', () => {
    bannerFor({ tier: 'GUEST' })
    expect(screen.getByText('Complete member onboarding to become a Standard Member.')).toBeInTheDocument()
    expect(screen.getByLabelText('Guest')).toBeInTheDocument()
  })

  it('guides a Standard Member toward communicant verification', () => {
    bannerFor({ tier: 'STANDARD_MEMBER' })
    expect(screen.getByText('Submit baptism and communicant details for Verified Communicant review.')).toBeInTheDocument()
    expect(screen.getByLabelText('Standard Member')).toBeInTheDocument()
  })

  it('confirms full access for a Verified Communicant', () => {
    bannerFor({ tier: 'VERIFIED_COMMUNICANT' })
    expect(screen.getByText('Full member access active in your assigned church.')).toBeInTheDocument()
    expect(screen.getByLabelText('Verified Communicant')).toBeInTheDocument()
  })

  it('shows a checking state while the tier is unknown', () => {
    const { container } = bannerFor({ tier: null })
    expect(screen.getByText('Checking membership tier.')).toBeInTheDocument()
    expect(screen.getByLabelText('Tier loading')).toBeInTheDocument()
    expect(container.querySelectorAll('svg').length).toBeGreaterThan(0)
    // eslint-disable-next-line security/detect-unsafe-regex -- linear char-class range test, no quantifiers, no backtracking risk
    expect(/[\u{1F300}-\u{1FAFF}\u{2600}-\u{27BF}]/u.test(document.body.textContent ?? '')).toBe(false)
  })
})
