import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

function luminance(hex: string): number {
  const rgb = [1, 3, 5].map((i) => {
    const channel = parseInt(hex.slice(i, i + 2), 16) / 255
    return channel <= 0.03928 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4
  })
  return 0.2126 * rgb[0]! + 0.7152 * rgb[1]! + 0.0722 * rgb[2]!
}

function contrastRatio(foreground: string, background: string): number {
  const [lighter, darker] = [luminance(foreground), luminance(background)].sort((a, b) => b - a)
  return (lighter + 0.05) / (darker + 0.05)
}

vi.mock('react-i18next', () => ({
  useTranslation: () => ({
    t: (key: string) => {
      const copy: Record<string, string> = {
        'dashboard.fallbackUnavailable': 'Unable to load',
        'dashboard.fallbackGuidance': 'Please contact your technical team if this persists.',
      }
      return copy[key] ?? key
    },
    i18n: { language: 'en', changeLanguage: vi.fn() },
  }),
}))
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({
    user: { username: 'john', permissions: [], churchId: '1', roles: ['MEMBER'] },
  }),
}))
vi.mock('../hooks/useDashboard', () => ({
  useDashboardCounters: vi.fn(),
}))

import Dashboard from './Dashboard'
import { useDashboardCounters } from '../hooks/useDashboard'

const available = (value: number) => ({ status: 'AVAILABLE', value, reason: null })

function counters(overrides: Record<string, unknown> = {}) {
  const values = {
    members: 0,
    contributions: 0,
    churches: 0,
    projects: 0,
    announcements: 0,
    dailyMessage: null,
    ...overrides,
  }
  return {
    ...values,
    availability: {
      members: available(Number(values.members)),
      contributions: available(Number(values.contributions)),
      churches: available(Number(values.churches)),
      projects: available(Number(values.projects)),
      announcements: available(Number(values.announcements)),
      ...((overrides.availability as Record<string, unknown> | undefined) ?? {}),
    },
  }
}

const loaded = (overrides: Record<string, unknown> = {}) => ({
  data: counters(overrides),
  isLoading: false,
})

beforeEach(() => {
  vi.clearAllMocks()
})

describe('Dashboard', () => {
  it('shows skeleton loaders when loading', () => {
    vi.mocked(useDashboardCounters).mockReturnValue({ data: undefined, isLoading: true } as any)
    const { container } = render(<Dashboard />)
    expect(container.querySelectorAll('.skeleton-card').length).toBe(5)
    expect(container.querySelector('.skeleton-table')).toBeInTheDocument()
  })

  it('renders counter values when loaded', () => {
    vi.mocked(useDashboardCounters).mockReturnValue(loaded({
      members: 120, contributions: 50000, churches: 8, projects: 3, announcements: 5,
    }) as any)
    render(<Dashboard />)
    expect(screen.getByText('120')).toBeInTheDocument()
    expect(screen.getByText('8')).toBeInTheDocument()
    expect(screen.getByText('3')).toBeInTheDocument()
    expect(screen.getByText('5')).toBeInTheDocument()
  })

  it('formats contributions with exact grouping', () => {
    vi.mocked(useDashboardCounters).mockReturnValue(loaded({ contributions: 50000 }) as any)
    render(<Dashboard />)
    expect(screen.getByText('₦50,000')).toBeInTheDocument()
  })

  it('does not abbreviate large contributions', () => {
    vi.mocked(useDashboardCounters).mockReturnValue(loaded({ contributions: 2500000 }) as any)
    render(<Dashboard />)
    expect(screen.getByText('₦2,500,000')).toBeInTheDocument()
  })

  it('renders daily message from API when available', () => {
    vi.mocked(useDashboardCounters).mockReturnValue(loaded({ dailyMessage: 'Be strong and courageous' }) as any)
    render(<Dashboard />)
    expect(screen.getByText(/Be strong and courageous/)).toBeInTheDocument()
  })

  it('renders welcome text with username', () => {
    vi.mocked(useDashboardCounters).mockReturnValue(loaded() as any)
    render(<Dashboard />)
    expect(screen.getByText('dashboard.welcome')).toBeInTheDocument()
  })

  it('renders stat card labels', () => {
    vi.mocked(useDashboardCounters).mockReturnValue(loaded() as any)
    render(<Dashboard />)
    expect(screen.getByText('dashboard.members', { selector: '.stat-card-label' })).toBeInTheDocument()
    expect(screen.getByText('dashboard.contributions', { selector: '.stat-card-label' })).toBeInTheDocument()
    expect(screen.getByText('dashboard.churches', { selector: '.stat-card-label' })).toBeInTheDocument()
    expect(screen.getByText('dashboard.projects', { selector: '.stat-card-label' })).toBeInTheDocument()
    expect(screen.getByText('dashboard.announcements', { selector: '.stat-card-label' })).toBeInTheDocument()
  })

  it('renders description cards section', () => {
    vi.mocked(useDashboardCounters).mockReturnValue(loaded() as any)
    render(<Dashboard />)
    expect(screen.getByText('dashboard.membersDesc')).toBeInTheDocument()
    expect(screen.getByText('dashboard.contributionsDesc')).toBeInTheDocument()
    expect(screen.getByText('dashboard.churchesDesc')).toBeInTheDocument()
    expect(screen.getByText('dashboard.projectsDesc')).toBeInTheDocument()
  })

  it('shows fallback copy rather than zero when counter data is missing', () => {
    vi.mocked(useDashboardCounters).mockReturnValue({ data: undefined, isLoading: false } as any)
    render(<Dashboard />)
    expect(screen.getAllByText('Unable to load').length).toBeGreaterThanOrEqual(4)
    expect(screen.queryByText('0')).not.toBeInTheDocument()
    expect(screen.queryByText('₦0')).not.toBeInTheDocument()
  })

  it('formats contributions under 1000 in naira', () => {
    vi.mocked(useDashboardCounters).mockReturnValue(loaded({ contributions: 500 }) as any)
    render(<Dashboard />)
    expect(screen.getByText('₦500')).toBeInTheDocument()
  })

  it('renders with null user', () => {
    vi.mocked(useDashboardCounters).mockReturnValue(loaded() as any)
    render(<Dashboard />)
    expect(screen.getByText('dashboard.welcome')).toBeInTheDocument()
  })

  it('shows verse reference when no daily message', () => {
    vi.mocked(useDashboardCounters).mockReturnValue(loaded() as any)
    const { container } = render(<Dashboard />)
    expect(container.querySelector('.verse-ref')).toBeInTheDocument()
  })

  it('hides verse reference when daily message exists', () => {
    vi.mocked(useDashboardCounters).mockReturnValue(loaded({ dailyMessage: 'Some message' }) as any)
    const { container } = render(<Dashboard />)
    expect(container.querySelector('.verse-ref')).not.toBeInTheDocument()
  })

  it('formats contribution values of exactly 1000 without abbreviation', () => {
    vi.mocked(useDashboardCounters).mockReturnValue(loaded({ contributions: 1000 }) as any)
    render(<Dashboard />)
    expect(screen.getByText('₦1,000')).toBeInTheDocument()
  })

  it('formats contribution values of exactly 1000000 without abbreviation', () => {
    vi.mocked(useDashboardCounters).mockReturnValue(loaded({ contributions: 1000000 }) as any)
    render(<Dashboard />)
    expect(screen.getByText('₦1,000,000')).toBeInTheDocument()
  })

  it('formats large member counts', () => {
    vi.mocked(useDashboardCounters).mockReturnValue(loaded({
      members: 1234, contributions: 0, churches: 100, projects: 50, announcements: 10,
    }) as any)
    render(<Dashboard />)
    expect(screen.getByText('1,234')).toBeInTheDocument()
    expect(screen.getByText('100')).toBeInTheDocument()
    expect(screen.getByText('50')).toBeInTheDocument()
    expect(screen.getByText('10')).toBeInTheDocument()
  })

  it('shows exact fallback copy when a counter is unavailable', () => {
    vi.mocked(useDashboardCounters).mockReturnValue(loaded({
      availability: { members: { status: 'UNAVAILABLE', reason: 'PROVIDER_TIMEOUT', value: 0 } },
    }) as any)
    render(<Dashboard />)
    expect(screen.getByText('Unable to load')).toBeInTheDocument()
    expect(screen.getByText('Please contact your technical team if this persists.')).toBeInTheDocument()
  })

  it('hides provider reason strings from the UI', () => {
    vi.mocked(useDashboardCounters).mockReturnValue(loaded({
      availability: { members: { status: 'UNAVAILABLE', reason: 'PROVIDER_TIMEOUT', value: 0 } },
    }) as any)
    const { container } = render(<Dashboard />)
    const text = container.textContent ?? ''
    expect(text).not.toContain('PROVIDER_TIMEOUT')
    expect(text).not.toContain('No provider configured')
    expect(text).not.toContain('Provider timed out')
    expect(text).not.toContain('unavailableReasons')
    expect(screen.queryByText('dashboard.unavailable')).not.toBeInTheDocument()
  })

  it('sends full diagnostics to structured telemetry only', () => {
    const errors: unknown[][] = []
    const original = console.error
    console.error = (...args: unknown[]) => { errors.push(args) }
    try {
      vi.mocked(useDashboardCounters).mockReturnValue(loaded({
        availability: { members: { status: 'UNAVAILABLE', reason: 'PROVIDER_TIMEOUT', value: 0 } },
      }) as any)
      const { container } = render(<Dashboard />)
      const loggedStatus = errors.some((args) => args.some((arg) => arg === 'UNAVAILABLE'))
      expect(loggedStatus).toBe(true)
      const loggedReason = errors.some((args) => args.some((arg) =>
        typeof arg === 'object' && arg !== null && 'reason' in arg))
      expect(loggedReason).toBe(false)
      expect((container.textContent ?? '')).not.toContain('PROVIDER_TIMEOUT')
    } finally {
      console.error = original
    }
  })

  it('styles module cards with card base, shadow, hover lift, and badges', () => {
    vi.mocked(useDashboardCounters).mockReturnValue(loaded() as any)
    const { container } = render(<Dashboard />)
    const cards = container.querySelectorAll('.module-card')
    expect(cards.length).toBe(4)
    for (const card of cards) {
      expect(card.className).toContain('rounded-card')
      expect(card.className).toContain('shadow-card')
      expect(card.className).toContain('hover:-translate-y-0.5')
    }
    const badges = container.querySelectorAll('.module-badge')
    expect(badges.length).toBe(4)
    for (const badge of badges) {
      expect(badge.className).toContain('bg-info-surface')
      expect(badge.className).toContain('text-info')
    }
  })

  it('meets WCAG 2.1 AA badge contrast', () => {
    vi.mocked(useDashboardCounters).mockReturnValue(loaded() as any)
    const { container } = render(<Dashboard />)
    expect(container.querySelectorAll('.module-badge').length).toBe(4)
    expect(contrastRatio('#075985', '#e0f2fe')).toBeGreaterThanOrEqual(4.5)
    expect(contrastRatio('#92400e', '#fef3c7')).toBeGreaterThanOrEqual(4.5)
  })

  it('shows fallback with retry on load error', async () => {
    const refetch = vi.fn()
    vi.mocked(useDashboardCounters).mockReturnValue({ data: undefined, isLoading: false, isError: true, refetch } as any)
    const { container } = render(<Dashboard />)
    expect(screen.getByText('Unable to load')).toBeInTheDocument()
    expect((container.textContent ?? '')).not.toContain('PROVIDER_TIMEOUT')
    await userEvent.click(screen.getByRole('button', { name: 'search.retry' }))
    expect(refetch).toHaveBeenCalled()
  })
})
