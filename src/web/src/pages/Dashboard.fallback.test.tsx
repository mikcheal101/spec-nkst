import { render, screen } from '@testing-library/react'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key }),
}))

import DashboardFallback from './DashboardFallback'

// Covers the two branches in the fallback alert.
describe('DashboardFallback', () => {
  it('uses default guidance copy when no key is given', () => {
    render(<DashboardFallback />)
    expect(screen.getByText('dashboard.fallbackUnavailable')).toBeInTheDocument()
    expect(screen.getByText('dashboard.fallbackGuidance')).toBeInTheDocument()
  })

  it('uses the given guidance key when supplied', () => {
    render(<DashboardFallback guidanceKey="dashboard.customGuidance" />)
    expect(screen.getByText('dashboard.customGuidance')).toBeInTheDocument()
    expect(screen.queryByText('dashboard.fallbackGuidance')).not.toBeInTheDocument()
  })

  it('sends only the status word to telemetry and hides details from text', () => {
    const errors: unknown[][] = []
    const original = console.error
    console.error = (...args: unknown[]) => { errors.push(args) }
    try {
      const diagnostics = { name: 'members', reason: 'PROVIDER_TIMEOUT' }
      const { container } = render(<DashboardFallback diagnostics={diagnostics} />)
      expect(errors.length).toBeGreaterThan(0)
      expect(errors[0]?.[1]).toBe('UNAVAILABLE')
      expect(container.textContent ?? '').not.toContain('PROVIDER_TIMEOUT')
    } finally {
      console.error = original
    }
  })

  it('never leaks diagnostic secrets to telemetry or the DOM', () => {
    const errors: unknown[][] = []
    const original = console.error
    console.error = (...args: unknown[]) => { errors.push(args) }
    try {
      const secret = 'sk-live-secret-token-9f31'
      const { container } = render(
        <DashboardFallback diagnostics={{ status: 'ERROR', token: secret, detail: secret }} />,
      )
      expect(errors[0]?.[1]).toBe('ERROR')
      expect(JSON.stringify(errors)).not.toContain(secret)
      expect(container.textContent ?? '').not.toContain(secret)
      expect(container.querySelector('.stat-card-unavailable')).toHaveAttribute('data-status', 'ERROR')
    } finally {
      console.error = original
    }
  })

  it('writes no telemetry when diagnostics are missing', () => {
    const spy = vi.spyOn(console, 'error').mockImplementation(() => {})
    try {
      render(<DashboardFallback />)
      expect(spy).not.toHaveBeenCalled()
    } finally {
      spy.mockRestore()
    }
  })

  it('marks unavailable cards with a machine status', () => {
    const { container } = render(<DashboardFallback />)
    expect(container.querySelector('.stat-card-unavailable')).toHaveAttribute('data-status', 'UNAVAILABLE')
  })

  it('passes the diagnostics status through when valid', () => {
    for (const status of ['TIMEOUT', 'ERROR', 'DEGRADED']) {
      const { container, unmount } = render(<DashboardFallback diagnostics={{ status }} />)
      expect(container.querySelector('.stat-card-unavailable')).toHaveAttribute('data-status', status)
      unmount()
    }
  })

  it('defaults unknown or available states to unavailable', () => {
    for (const diagnostics of [{ status: 'AVAILABLE' }, { status: 'BOGUS' }, null]) {
      const { container, unmount } = render(<DashboardFallback diagnostics={diagnostics} />)
      expect(container.querySelector('.stat-card-unavailable')).toHaveAttribute('data-status', 'UNAVAILABLE')
      unmount()
    }
  })
})
