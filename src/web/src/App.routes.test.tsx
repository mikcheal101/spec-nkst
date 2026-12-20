import { render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, useLocation } from 'react-router-dom'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
}))
vi.mock('react-hot-toast', () => ({ default: { error: vi.fn(), success: vi.fn() } }))

let mockUser: any = null
vi.mock('./context/AuthContext', () => ({
  useAuth: () => ({ user: mockUser, loading: false, login: vi.fn(), logout: vi.fn() }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))
vi.mock('./hooks/useAuth', () => ({
  useLogin: vi.fn(() => ({ mutateAsync: vi.fn() })),
  useLogout: vi.fn(() => ({ mutateAsync: vi.fn() })),
}))
vi.mock('./pages/Dashboard', () => ({ default: () => <div data-testid="dashboard" /> }))
vi.mock('./pages/Members', () => ({ default: () => <div data-testid="members" /> }))
vi.mock('./pages/PersonDetail', () => ({ default: () => <div data-testid="person-detail" /> }))
vi.mock('./pages/Pastors', () => ({ default: () => <div /> }))
vi.mock('./pages/PastorDetail', () => ({ default: () => <div /> }))
vi.mock('./pages/Elders', () => ({ default: () => <div /> }))
vi.mock('./pages/Deacons', () => ({ default: () => <div /> }))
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
vi.mock('./shared/components/LanguageSwitcher', () => ({ default: () => <div /> }))
vi.mock('./components/SecurityGate', () => ({ default: ({ children }: any) => <>{children}</> }))
vi.mock('./pages/Onboarding', () => ({
  default: () => <div />,
  OnboardingRoute: ({ children }: any) => <>{children}</>,
}))
import App from './App'
import { navItems } from './components/LayoutNav'

function renderAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  )
}

function renderAtWithTrace(path: string) {
  const seen: string[] = []
  function Probe() {
    seen.push(useLocation().pathname)
    return null
  }
  render(
    <MemoryRouter initialEntries={[path]}>
      <Probe />
      <App />
    </MemoryRouter>,
  )
  return seen
}

afterEach(() => {
  mockUser = null
})

describe('013 route guards (/members)', () => {
  it('reaches /members with only the named MEMBERS:VIEW permission', () => {
    mockUser = { username: 'viewer', permissions: ['MEMBERS:VIEW'], roles: ['ADMIN'] }
    renderAt('/members')
    expect(screen.getByTestId('members')).toBeInTheDocument()
  })

  it('denies /members for a MEMBERS:READ-only principal: the list endpoint needs VIEW', () => {
    // MemberController GET /members is @perm.has(..., 'MEMBERS', 'VIEW'); READ alone
    // gets a 403 and would land on an empty directory.
    mockUser = { username: 'manager', permissions: ['MEMBERS:READ'], roles: ['ADMIN'] }
    renderAt('/members')
    expect(screen.queryByTestId('members')).not.toBeInTheDocument()
    expect(screen.getByTestId('dashboard')).toBeInTheDocument()
  })

  it('reaches /members with the legacy can_view_members alias alone', () => {
    mockUser = { username: 'legacy', permissions: ['can_view_members'], roles: ['ADMIN'] }
    renderAt('/members')
    expect(screen.getByTestId('members')).toBeInTheDocument()
  })

  it('admits /members/:id for a MEMBERS:READ-only user: GET /members/{id} needs READ', () => {
    mockUser = { username: 'manager', permissions: ['MEMBERS:READ'], roles: ['ADMIN'] }
    renderAt('/members/1')
    expect(screen.getByTestId('person-detail')).toBeInTheDocument()
  })

  it('allows /members/:id for a MEMBERS:VIEW viewer', () => {
    mockUser = { username: 'viewer', permissions: ['MEMBERS:VIEW'], roles: ['ADMIN'] }
    renderAt('/members/1')
    expect(screen.getByTestId('person-detail')).toBeInTheDocument()
  })
})

describe('by-user directory route guard (/members/by-user/:userId)', () => {
  it('reaches the page with MEMBERS:VIEW: the directory endpoint needs VIEW', () => {
    // MemberController GET /members/directory/by-user/{userId} is
    // @perm.has(..., 'MEMBERS', 'VIEW'); READ alone is a guaranteed 403.
    mockUser = { username: 'viewer', permissions: ['MEMBERS:VIEW'], roles: ['ADMIN'] }
    renderAt('/members/by-user/7')
    expect(screen.getByTestId('person-detail')).toBeInTheDocument()
  })

  it('reaches the page with the legacy can_view_members alias alone', () => {
    mockUser = { username: 'legacy', permissions: ['can_view_members'], roles: ['ADMIN'] }
    renderAt('/members/by-user/7')
    expect(screen.getByTestId('person-detail')).toBeInTheDocument()
  })

  it('denies a MEMBERS:READ-only principal', () => {
    mockUser = { username: 'manager', permissions: ['MEMBERS:READ'], roles: ['ADMIN'] }
    renderAt('/members/by-user/7')
    expect(screen.queryByTestId('person-detail')).not.toBeInTheDocument()
    expect(screen.getByTestId('dashboard')).toBeInTheDocument()
  })
})

describe('portal role gate and removed admins route', () => {
  it('blocks a plain member before permission checks with no portal data', () => {
    mockUser = { username: 'member', permissions: ['MEMBERS:VIEW'], roles: ['MEMBER'] }
    renderAt('/members')
    expect(screen.getByRole('alert')).toHaveTextContent('Access denied')
    expect(screen.queryByTestId('members')).not.toBeInTheDocument()
  })

  it('admits an elder with the same permission', () => {
    mockUser = { username: 'elder', permissions: ['MEMBERS:VIEW'], roles: ['ELDER'] }
    renderAt('/members')
    expect(screen.getByTestId('members')).toBeInTheDocument()
  })

  it('denies a leadership title alone with no portal role', () => {
    mockUser = { username: 'leader', permissions: ['MEMBERS:VIEW'], roles: [], leadershipTitles: ['Usher Lead'] }
    renderAt('/members')
    expect(screen.getByRole('alert')).toHaveTextContent('Access denied')
    expect(screen.queryByTestId('members')).not.toBeInTheDocument()
  })

  it('routes /admins to the unknown-route path with no invite feature', () => {
    mockUser = { username: 'admin', permissions: ['MEMBERS:VIEW'], roles: ['ADMIN'] }
    renderAt('/admins')
    expect(screen.getByTestId('dashboard')).toBeInTheDocument()
    expect(screen.queryByText(/invite admin/i)).not.toBeInTheDocument()
    expect(screen.queryByText(/church admins/i)).not.toBeInTheDocument()
  })

  it('T041 US3: /admins resolves to not-found with no admin content and zero nav links', () => {
    mockUser = { username: 'admin', permissions: ['MEMBERS:VIEW'], roles: ['ADMIN'] }
    renderAt('/admins')
    expect(screen.queryByText(/church admins/i)).not.toBeInTheDocument()
    expect(screen.queryByText(/invite admin/i)).not.toBeInTheDocument()
    expect(navItems.filter((item) => item.to === '/admins')).toHaveLength(0)
  })
})

describe('legacy admin routes (explicit redirects, no login hop)', () => {
  it.each(['/admins', '/invite-admin'])('%s lands on the dashboard without a /login hop', async (path) => {
    mockUser = { username: 'admin', permissions: ['MEMBERS:VIEW'], roles: ['ADMIN'] }
    const seen = renderAtWithTrace(path)
    await screen.findByTestId('dashboard')
    await waitFor(() => expect(seen[seen.length - 1]).toBe('/dashboard'))
    expect(seen).not.toContain('/login')
    expect(screen.queryByText(/church admins/i)).not.toBeInTheDocument()
    expect(screen.queryByText(/invite admin/i)).not.toBeInTheDocument()
  })
})
