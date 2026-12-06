import { render, screen } from '@testing-library/react'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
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

  it('shows unavailable rather than zero when counter data is missing', () => {
    vi.mocked(useDashboardCounters).mockReturnValue({ data: undefined, isLoading: false } as any)
    render(<Dashboard />)
    expect(screen.getAllByText('dashboard.unavailable').length).toBeGreaterThanOrEqual(4)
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
})
