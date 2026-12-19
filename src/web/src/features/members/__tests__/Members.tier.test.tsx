// Web admin-action tier test (T060).
// Proves a suspended member keeps Guest-level access only and a revoked
// member loses all access, with clear guidance and approved icons.

import { render, screen } from '@testing-library/react'
import { renderHook } from '@testing-library/react'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
}))

import { resetMemberTier, setMemberTier, useMemberTier } from '../../../hooks/useMemberTier'
import TierStatusBanner from '../../../components/TierStatusBanner'

const EMOJI_MIN = 0x1f300
const EMOJI_MAX = 0x1faff
const SYMBOL_MIN = 0x2600
const SYMBOL_MAX = 0x27bf

function hasEmoji(text: string): boolean {
  for (const ch of text) {
    const cp = ch.codePointAt(0) ?? 0
    if ((cp >= EMOJI_MIN && cp <= EMOJI_MAX) || (cp >= SYMBOL_MIN && cp <= SYMBOL_MAX)) return true
  }
  return false
}

beforeEach(() => {
  resetMemberTier()
})

describe('suspended and revoked tier access', () => {
  it('treats a suspended member as Guest-level access only', () => {
    setMemberTier({ tier: 'STANDARD_MEMBER', suspended: true, revoked: false, version: 7, churchId: 'c-1' })
    const { result } = renderHook(() => useMemberTier())
    expect(result.current.effectiveTier).toBe('GUEST')
    expect(result.current.isGuestLevel).toBe(true)
    expect(result.current.canSeeTargeted).toBe(false)
    expect(result.current.canSeeCommunicantOnly).toBe(false)

    const { container } = render(<TierStatusBanner state={result.current} />)
    expect(screen.getByLabelText('Guest (suspended)')).toBeInTheDocument()
    expect(screen.getByText(/guest-level access only/i)).toBeInTheDocument()
    expect(container.querySelectorAll('svg').length).toBeGreaterThan(0)
    expect(hasEmoji(document.body.textContent ?? '')).toBe(false)
  })

  it('removes all access on revocation', () => {
    setMemberTier({ tier: 'VERIFIED_COMMUNICANT', suspended: false, revoked: true, version: 9, churchId: 'c-1' })
    const { result } = renderHook(() => useMemberTier())
    expect(result.current.effectiveTier).toBe('NONE')
    expect(result.current.canSeeTargeted).toBe(false)

    render(<TierStatusBanner state={result.current} />)
    expect(screen.getByText('Access revoked', { selector: 'span' })).toBeInTheDocument()
    expect(screen.getByText('Access revoked. Contact your church admin to request reinstatement.')).toBeInTheDocument()
  })

  it('lifts suspension back to the stored tier', () => {
    setMemberTier({ tier: 'STANDARD_MEMBER', suspended: true, revoked: false, version: 7, churchId: 'c-1' })
    setMemberTier({ suspended: false, version: 8 })
    const { result } = renderHook(() => useMemberTier())
    expect(result.current.effectiveTier).toBe('STANDARD_MEMBER')
    expect(result.current.canSeeTargeted).toBe(true)
    expect(result.current.canSeeCommunicantOnly).toBe(false)
  })
})
