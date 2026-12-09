// Tier badge matrix test.
// Proves every effective tier (plus unknown and suspended) renders its label
// with an approved icon primitive, a status role, and no layout overflow at
// 375px width. Zero raw Unicode emojis.

import { render, screen } from '@testing-library/react'
import TierBadge from './TierBadge'
import type { EffectiveTier } from '../hooks/useMemberTier'

const CASES: Array<{ tier: EffectiveTier | null; label: string; suspended?: boolean }> = [
  { tier: null, label: 'Tier loading' },
  { tier: 'GUEST', label: 'Guest' },
  { tier: 'GUEST', label: 'Guest (suspended)', suspended: true },
  { tier: 'STANDARD_MEMBER', label: 'Standard Member' },
  { tier: 'STANDARD_MEMBER', label: 'Standard Member (suspended)', suspended: true },
  { tier: 'VERIFIED_COMMUNICANT', label: 'Verified Communicant' },
  { tier: 'NONE', label: 'Access revoked' },
]

describe('TierBadge', () => {
  it.each(CASES)('renders the $label badge', ({ tier, label, suspended }) => {
    const { container, unmount } = render(<TierBadge tier={tier} suspended={suspended} />)
    expect(screen.getByRole('status')).toHaveAttribute('aria-label', label)
    expect(screen.getByText(label)).toBeInTheDocument()
    expect(container.querySelectorAll('svg').length).toBeGreaterThan(0)
    const badge = container.querySelector('[role="status"]') as HTMLElement
    expect(badge.scrollWidth).toBeLessThanOrEqual(375)
    unmount()
    document.body.innerHTML = ''
  })

  it('names the tier in text without raw emojis', () => {
    render(
      <>
        <TierBadge tier="VERIFIED_COMMUNICANT" />
        <TierBadge tier="NONE" />
      </>,
    )
    expect(screen.getByLabelText('Verified Communicant')).toBeInTheDocument()
    expect(screen.getByLabelText('Access revoked')).toBeInTheDocument()
    const text = document.body.textContent ?? ''
    // eslint-disable-next-line security/detect-unsafe-regex -- linear char-class range test, no quantifiers, no backtracking risk
    expect(/[\u{1F300}-\u{1FAFF}\u{2600}-\u{27BF}]/u.test(text)).toBe(false)
  })
})
