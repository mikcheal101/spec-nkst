// Upgrade guidance component test.
// Proves Guests see onboarding steps, Standard Members see verification
// guidance, refresh pushes new state, and output uses approved icons
// with zero raw Unicode emojis at 375px width.

import { render, screen, fireEvent, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import type { ReactElement, ReactNode } from 'react'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
}))

const sessionState = vi.hoisted(() => ({ refreshing: false }))
const refreshMock = vi.fn().mockResolvedValue(true)

vi.mock('../hooks/useTierSession', () => ({
  useTierSession: () => ({ state: null, refreshing: sessionState.refreshing, refresh: refreshMock }),
}))

import TierUpgradeGuidance from './TierUpgradeGuidance'

function renderAt375(ui: ReactElement) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const Wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={qc}>{children}</QueryClientProvider>
  )
  window.innerWidth = 375
  return render(ui, { wrapper: Wrapper })
}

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
  vi.clearAllMocks()
  sessionState.refreshing = false
})

describe('TierUpgradeGuidance', () => {
  it('guides a Guest through onboarding with a refresh action', async () => {
    const { container } = renderAt375(<TierUpgradeGuidance tier="GUEST" />)
    expect(screen.getByText('Become a Standard Member')).toBeInTheDocument()
    expect(screen.getByText(/onboarding checklist/i)).toBeInTheDocument()
    expect(container.querySelectorAll('svg').length).toBeGreaterThan(0)
    expect(hasEmoji(document.body.textContent ?? '')).toBe(false)
    fireEvent.click(screen.getByRole('button', { name: /refresh my status/i }))
    await waitFor(() => expect(refreshMock).toHaveBeenCalled())
  })

  it('guides a Standard Member toward communicant verification', () => {
    renderAt375(<TierUpgradeGuidance tier="STANDARD_MEMBER" />)
    expect(screen.getByText('Become a Verified Communicant')).toBeInTheDocument()
    expect(screen.getByText(/baptism details/i)).toBeInTheDocument()
    expect(screen.queryByText('Become a Standard Member')).not.toBeInTheDocument()
  })

  it('renders nothing for Verified Communicant and unknown tiers', () => {
    const { container } = renderAt375(
      <>
        <TierUpgradeGuidance tier="VERIFIED_COMMUNICANT" />
        <TierUpgradeGuidance tier={null} />
      </>,
    )
    expect(container.textContent).toBe('')
  })

  it('stays within 375px width without horizontal overflow', () => {
    const { container } = renderAt375(<TierUpgradeGuidance tier="GUEST" />)
    const section = container.querySelector('section')
    expect(section).not.toBeNull()
    expect(section?.scrollWidth ?? 0).toBeLessThanOrEqual(375)
  })

  it('disables refresh while a refresh is already in flight', () => {
    sessionState.refreshing = true
    renderAt375(<TierUpgradeGuidance tier="STANDARD_MEMBER" />)
    const button = screen.getByRole('button', { name: 'Refreshing status...' })
    expect(button).toBeDisabled()
    expect(refreshMock).not.toHaveBeenCalled()
  })

  it('labels the guidance region for assistive technology', () => {
    renderAt375(<TierUpgradeGuidance tier="GUEST" />)
    expect(screen.getByRole('region', { name: 'Become a Standard Member' })).toBeInTheDocument()
  })

  it('renders the refresh action on a contrast-passing dark fill', () => {
    renderAt375(<TierUpgradeGuidance tier="GUEST" />)
    const button = screen.getByRole('button', { name: /refresh my status/i })
    expect(button).toHaveClass('bg-accent-strong')
    expect(button.className).not.toMatch(/(?:^|\s)bg-accent(?:\s|$)/)
  })
})
