import { fireEvent, render, screen } from '@testing-library/react'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({
    t: (key: string, options?: Record<string, unknown>) =>
      options?.username ? `${key}:${options.username}` : key,
  }),
}))
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({ user: { username: 'admin' } }),
}))
const dashboardState = vi.hoisted(() => ({ value: {} as any }))
vi.mock('../hooks/useDashboard', () => ({ useDashboardCounters: () => dashboardState.value }))

import Dashboard from './Dashboard'

const availability = (status: string, value?: number, reason?: string) => ({ status, value, reason })

beforeEach(() => {
  dashboardState.value = { isLoading: false, data: undefined }
})

describe('Dashboard live counters', () => {
  it('shows skeletons while loading', () => {
    dashboardState.value = { isLoading: true, data: undefined }
    const { container } = render(<Dashboard />)
    expect(container.querySelectorAll('.skeleton-card').length).toBe(5)
  })

  it('renders a real zero as zero', () => {
    dashboardState.value = {
      isLoading: false,
      data: {
        members: 0, churches: 0, contributions: 0, projects: 0, announcements: 0,
        dailyMessage: null,
        availability: {
          members: availability('AVAILABLE', 0),
          churches: availability('AVAILABLE', 0),
          contributions: availability('AVAILABLE', 0),
          projects: availability('AVAILABLE', 0),
          announcements: availability('AVAILABLE', 0),
        },
      },
    }
    render(<Dashboard />)
    expect(screen.getAllByText('0').length).toBeGreaterThanOrEqual(4)
  })

  it('never renders an unavailable counter as a real zero', () => {
    dashboardState.value = {
      isLoading: false,
      data: {
        members: 12, churches: 3, contributions: 0, projects: 0, announcements: 0,
        dailyMessage: null,
        availability: {
          members: availability('AVAILABLE', 12),
          churches: availability('AVAILABLE', 3),
          contributions: availability('UNAVAILABLE', undefined, 'NO_PROVIDER_CONFIGURED'),
          projects: availability('UNAVAILABLE', undefined, 'NO_PROVIDER_CONFIGURED'),
          announcements: availability('UNAVAILABLE', undefined, 'PROVIDER_TIMEOUT'),
        },
      },
    }
    render(<Dashboard />)
    expect(screen.getByText('12')).toBeInTheDocument()
    expect(screen.getByText('3')).toBeInTheDocument()
    expect(screen.getAllByText('dashboard.fallbackUnavailable').length).toBe(3)
    expect(screen.queryByText(/NO_PROVIDER_CONFIGURED/)).not.toBeInTheDocument()
    expect(screen.queryByText(/PROVIDER_TIMEOUT/)).not.toBeInTheDocument()
  })

  it('renders an unavailable counter without a reason', () => {
    dashboardState.value = {
      isLoading: false,
      data: {
        members: 2, churches: 1, contributions: 0, projects: 0, announcements: 0,
        dailyMessage: null,
        availability: {
          members: availability('AVAILABLE', 2),
          churches: availability('AVAILABLE', 1),
          contributions: availability('UNAVAILABLE'),
          projects: availability('AVAILABLE', 0),
          announcements: availability('AVAILABLE', 0),
        },
      },
    }
    render(<Dashboard />)
    expect(screen.getByText('dashboard.fallbackUnavailable')).toBeInTheDocument()
    expect(screen.queryByText(/dashboard.unavailable:/)).not.toBeInTheDocument()
  })

  it('renders an actionable error instead of zeros when the counters query fails', () => {
    const refetch = vi.fn()
    dashboardState.value = { isLoading: false, isError: true, data: undefined, refetch }
    render(<Dashboard />)

    expect(screen.getByText('dashboard.fallbackUnavailable')).toBeInTheDocument()
    expect(screen.queryByText('0')).not.toBeInTheDocument()
    fireEvent.click(screen.getByText('search.retry'))
    expect(refetch).toHaveBeenCalled()
  })

  it('renders unavailable when an available counter has no value', () => {
    dashboardState.value = {
      isLoading: false,
      data: {
        members: undefined, churches: 0, contributions: 0, projects: 0, announcements: 0,
        dailyMessage: null,
        availability: {
          members: availability('AVAILABLE', undefined),
          churches: availability('AVAILABLE', 0),
          contributions: availability('AVAILABLE', 0),
          projects: availability('AVAILABLE', 0),
          announcements: availability('AVAILABLE', 0),
        },
      },
    }
    render(<Dashboard />)
    expect(screen.getByText('dashboard.fallbackUnavailable')).toBeInTheDocument()
  })

  it('renders contribution values without misleading abbreviation', () => {
    dashboardState.value = {
      isLoading: false,
      data: {
        members: 0, churches: 0, contributions: 1_049_999, projects: 0, announcements: 0,
        dailyMessage: null,
        availability: {
          members: availability('AVAILABLE', 0),
          churches: availability('AVAILABLE', 0),
          contributions: availability('AVAILABLE', 1_049_999),
          projects: availability('AVAILABLE', 0),
          announcements: availability('AVAILABLE', 0),
        },
      },
    }
    render(<Dashboard />)
    expect(screen.getByText('₦1,049,999')).toBeInTheDocument()
  })

  it('renders an error-state counter as unavailable with its reason', () => {
    dashboardState.value = {
      isLoading: false,
      data: {
        members: 1, churches: 1, contributions: 0, projects: 0, announcements: 0,
        dailyMessage: null,
        availability: {
          members: availability('AVAILABLE', 1),
          churches: availability('AVAILABLE', 1),
          contributions: availability('ERROR', undefined, 'PROVIDER_ERROR'),
          projects: availability('AVAILABLE', 0),
          announcements: availability('AVAILABLE', 0),
        },
      },
    }
    render(<Dashboard />)
    expect(screen.getByText('dashboard.fallbackUnavailable')).toBeInTheDocument()
    expect(screen.queryByText(/PROVIDER_ERROR/)).not.toBeInTheDocument()
  })
})
