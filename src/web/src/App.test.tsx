import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'

vi.mock('react-i18n', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
}))

let mockUser: any = null
let mockLoading = false
const mockLogout = vi.fn()
const mockLogin = vi.fn()

vi.mock('./context/AuthContext', () => ({
  useAuth: () => ({ user: mockUser, loading: mockLoading, login: mockLogin, logout: mockLogout }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))
vi.mock('./hooks/useAuth', () => ({
  useLogin: vi.fn(() => ({ mutateAsync: vi.fn() })),
  useLogout: vi.fn(() => ({ mutateAsync: vi.fn() })),
}))
vi.mock('./pages/Dashboard', () => ({ default: () => <div data-testid="dashboard" /> }))
vi.mock('./pages/Members', () => ({ default: () => <div /> }))
vi.mock('./pages/Pastors', () => ({ default: () => <div /> }))
vi.mock('./pages/PastorDetail', () => ({ default: () => <div /> }))
vi.mock('./pages/Elders', () => ({ default: () => <div /> }))
vi.mock('./pages/Deacons', () => ({ default: () => <div /> }))
vi.mock('./pages/PersonDetail', () => ({ default: () => <div /> }))
vi.mock('./pages/Announcements', () => ({ default: () => <div /> }))
vi.mock('./pages/Contributions', () => ({ default: () => <div /> }))
vi.mock('./pages/Projects', () => ({ default: () => <div /> }))
vi.mock('./pages/Churches', () => ({ default: () => <div /> }))
vi.mock('./pages/ChurchDetail', () => ({ default: () => <div /> }))
vi.mock('./pages/Notifications', () => ({ default: () => <div /> }))
vi.mock('./pages/Settings', () => ({ default: () => <div /> }))
vi.mock('./pages/Profile', () => ({ default: () => <div /> }))
vi.mock('./pages/Login', () => ({ default: () => <div data-testid="login" /> }))
vi.mock('./pages/ForgotPassword', () => ({ default: () => <div /> }))
vi.mock('./pages/ResetPassword', () => ({ default: () => <div /> }))
vi.mock('./components/Layout', () => ({ default: ({ children }: any) => <div>{children}</div> }))
vi.mock('./shared/components/LanguageSwitcher', () => ({ default: () => <div className="language-switcher" /> }))
vi.mock('./components/SecurityGate', () => ({ default: ({ children }: any) => <>{children}</> }))
vi.mock('./pages/Onboarding', () => ({
  default: () => <div data-testid="onboarding" />,
  OnboardingRoute: ({ children }: any) => <>{children}</>,
}))
vi.mock('./shared/components/PermissionRoute', () => ({ default: ({ children }: any) => <>{children}</> }))

import App from './App'

beforeEach(() => {
  vi.clearAllMocks()
  mockUser = null
  mockLoading = false
})

describe('App', () => {
  it('shows LanguageSwitcher when no user', () => {
    render(
      <MemoryRouter initialEntries={['/login']}>
        <App />
      </MemoryRouter>
    )
    expect(document.querySelector('.language-switcher')).toBeInTheDocument()
  })

  it('hides LanguageSwitcher when user is logged in', () => {
    mockUser = { username: 'admin', permissions: [], churchId: '1', roles: ['ADMIN'] }
    render(
      <MemoryRouter initialEntries={['/dashboard']}>
        <App />
      </MemoryRouter>
    )
    expect(document.querySelector('.language-switcher')).not.toBeInTheDocument()
  })

  it('renders routes container', () => {
    const { container } = render(
      <MemoryRouter initialEntries={['/login']}>
        <App />
      </MemoryRouter>
    )
    expect(container.querySelector('.language-switcher')).toBeInTheDocument()
  })

  it('redirects root to login', () => {
    render(
      <MemoryRouter initialEntries={['/']}>
        <App />
      </MemoryRouter>
    )
    expect(document.querySelector('.language-switcher')).toBeInTheDocument()
  })

  it('renders wildcard route redirects to login', () => {
    render(
      <MemoryRouter initialEntries={['/nonexistent']}>
        <App />
      </MemoryRouter>
    )
    expect(document.querySelector('.language-switcher')).toBeInTheDocument()
  })

  it('shows loading screen while auth is loading', () => {
    mockLoading = true
    render(
      <MemoryRouter initialEntries={['/login']}>
        <App />
      </MemoryRouter>
    )
    expect(screen.getByText('common.loading')).toBeInTheDocument()
  })

  it('redirects logged-in users away from public routes', () => {
    mockUser = { username: 'admin', permissions: [], churchId: '1', roles: ['ADMIN'] }
    render(
      <MemoryRouter initialEntries={['/login']}>
        <App />
      </MemoryRouter>
    )
    expect(screen.getByTestId('dashboard')).toBeInTheDocument()
  })
})

describe('App portal role gate', () => {
  it('denies a plain member with no portal data', () => {
    mockUser = { username: 'member', permissions: ['can_view_members'], churchId: '1', roles: ['MEMBER'] }
    render(
      <MemoryRouter initialEntries={['/dashboard']}>
        <App />
      </MemoryRouter>
    )
    expect(screen.getByRole('alert')).toHaveTextContent('Access denied')
    expect(screen.queryByTestId('dashboard')).not.toBeInTheDocument()
  })

  it('denies a role-less user fail-closed', () => {
    mockUser = { username: 'plain', permissions: ['can_view_members'], churchId: '1', roles: [] }
    render(
      <MemoryRouter initialEntries={['/dashboard']}>
        <App />
      </MemoryRouter>
    )
    expect(screen.getByRole('alert')).toBeInTheDocument()
    expect(screen.queryByTestId('dashboard')).not.toBeInTheDocument()
  })

  it('admits each allowed staff role', () => {
    for (const role of ['ELDER', 'ADMIN', 'SUPER_ADMIN', 'PASTOR', 'DEACON']) {
      mockUser = { username: 'staff', permissions: [], churchId: '1', roles: [role] }
      const { unmount } = render(
        <MemoryRouter initialEntries={['/dashboard']}>
          <App />
        </MemoryRouter>
      )
      expect(screen.getByTestId('dashboard')).toBeInTheDocument()
      unmount()
    }
  })

  it('admits a ROLE_ prefixed staff role', () => {
    mockUser = { username: 'elder', permissions: [], churchId: '1', roles: ['ROLE_ELDER'] }
    render(
      <MemoryRouter initialEntries={['/dashboard']}>
        <App />
      </MemoryRouter>
    )
    expect(screen.getByTestId('dashboard')).toBeInTheDocument()
  })

  it('denies an assigned leadership title without a staff role', () => {
    mockUser = { username: 'leader', permissions: [], churchId: '1', roles: ['MEMBER'], leadershipTitles: ['Choir Leader'] }
    render(
      <MemoryRouter initialEntries={['/dashboard']}>
        <App />
      </MemoryRouter>
    )
    expect(screen.getByRole('alert')).toHaveTextContent('Access denied')
    expect(screen.queryByTestId('dashboard')).not.toBeInTheDocument()
  })

  it('treats /admins as unknown and never shows admin content', () => {
    mockUser = { username: 'admin', permissions: [], churchId: '1', roles: ['ADMIN'] }
    render(
      <MemoryRouter initialEntries={['/admins']}>
        <App />
      </MemoryRouter>
    )
    expect(screen.queryByText(/church admins/i)).not.toBeInTheDocument()
    expect(screen.queryByText(/invite admin/i)).not.toBeInTheDocument()
    expect(screen.getByTestId('dashboard')).toBeInTheDocument()
  })
})
