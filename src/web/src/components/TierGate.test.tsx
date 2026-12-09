// Tier route gate test.
// Proves blocked tiers see the guard-contract denial (`Access denied`),
// unblocked tiers see children, and an unknown tier (null) renders children:
// the backend remains the authority and never grants stale privilege.

import { render, screen } from '@testing-library/react'
import { resetMemberTier, setMemberTier } from '../hooks/useMemberTier'
import TierGate from './TierGate'

beforeEach(() => {
  resetMemberTier()
})

function seed(partial: Parameters<typeof setMemberTier>[0]) {
  setMemberTier({ suspended: false, revoked: false, version: 1, churchId: 'c-1', ...partial })
}

describe('TierGate', () => {
  it('renders children when the tier is not blocked', () => {
    seed({ tier: 'VERIFIED_COMMUNICANT' })
    render(
      <TierGate blockedTiers={['GUEST', 'NONE']}>
        <p>Contributions page</p>
      </TierGate>,
    )
    expect(screen.getByText('Contributions page')).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('denies a blocked Guest with the guard-contract message', () => {
    seed({ tier: 'GUEST' })
    const { container } = render(
      <TierGate blockedTiers={['GUEST', 'NONE']}>
        <p>Contributions page</p>
      </TierGate>,
    )
    expect(screen.queryByText('Contributions page')).not.toBeInTheDocument()
    expect(screen.getByRole('alert')).toBeInTheDocument()
    expect(screen.getByText('Access denied')).toBeInTheDocument()
    expect(screen.getByText(/cannot open this page/i)).toBeInTheDocument()
    expect(container.querySelectorAll('svg').length).toBeGreaterThan(0)
  })

  it('denies a revoked member blocked as NONE', () => {
    seed({ tier: 'VERIFIED_COMMUNICANT', revoked: true })
    render(
      <TierGate blockedTiers={['NONE']}>
        <p>Contributions page</p>
      </TierGate>,
    )
    expect(screen.queryByText('Contributions page')).not.toBeInTheDocument()
    expect(screen.getByText('Access denied')).toBeInTheDocument()
  })

  it('denies a suspended member treated as Guest-level', () => {
    seed({ tier: 'STANDARD_MEMBER', suspended: true })
    render(
      <TierGate blockedTiers={['GUEST']}>
        <p>Contributions page</p>
      </TierGate>,
    )
    expect(screen.queryByText('Contributions page')).not.toBeInTheDocument()
    expect(screen.getByText('Access denied')).toBeInTheDocument()
  })

  it('renders children when the tier is unknown: the backend stays authoritative', () => {
    render(
      <TierGate blockedTiers={['GUEST', 'NONE']}>
        <p>Contributions page</p>
      </TierGate>,
    )
    expect(screen.getByText('Contributions page')).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('renders children for an empty block list', () => {
    seed({ tier: 'GUEST' })
    render(
      <TierGate blockedTiers={[]}>
        <p>Open to every tier</p>
      </TierGate>,
    )
    expect(screen.getByText('Open to every tier')).toBeInTheDocument()
  })
})
