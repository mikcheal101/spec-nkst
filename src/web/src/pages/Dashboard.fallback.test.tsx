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

  it('sends diagnostics to telemetry and hides them from text', () => {
    const errors: unknown[][] = []
    const original = console.error
    console.error = (...args: unknown[]) => { errors.push(args) }
    try {
      const diagnostics = { name: 'members', reason: 'PROVIDER_TIMEOUT' }
      const { container } = render(<DashboardFallback diagnostics={diagnostics} />)
      expect(errors.length).toBeGreaterThan(0)
      expect(errors[0]?.[1]).toEqual(diagnostics)
      expect(container.textContent ?? '').not.toContain('PROVIDER_TIMEOUT')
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
})
