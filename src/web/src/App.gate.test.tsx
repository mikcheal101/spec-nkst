import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
}))

let mockUser: any = null
let mockLoading = false

vi.mock('./context/AuthContext', () => ({
  useAuth: () => ({ user: mockUser, loading: mockLoading, login: vi.fn(), logout: vi.fn() }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))
vi.mock('./pages/Dashboard', () => ({ default: () => <div data-testid="dashboard" /> }))
vi.mock('./pages/Members', () => ({ default: () => <div data-testid="members" /> }))
vi.mock('./pages/SearchResults', () => ({ default: () => <div data-testid="search" /> }))
vi.mock('./pages/Login', () => ({ default: () => <div data-testid="login" /> }))
vi.mock('./pages/FirstLogin', () => ({
  default: () => <div data-testid="first-login" />,
  FirstLoginRoute: ({ children }: any) => <>{children}</>,
}))
vi.mock('./pages/Onboarding', () => ({
  default: () => <div data-testid="onboarding" />,
  OnboardingRoute: ({ children }: any) => <>{children}</>,
}))
vi.mock('./components/Layout', () => ({ default: ({ children }: any) => <div>{children}</div> }))
vi.mock('./components/SecurityGate', () => ({ default: ({ children }: any) => <>{children}</> }))
vi.mock('./components/TierGate', () => ({ default: ({ children }: any) => <>{children}</> }))
vi.mock('./components/TierSessionBootstrapper', () => ({ default: () => <div data-testid="bootstrapper" /> }))
vi.mock('./shared/components/PermissionRoute', () => ({ default: ({ children }: any) => <>{children}</> }))
vi.mock('./shared/components/LanguageSwitcher', () => ({ default: () => <div className="language-switcher" /> }))

import App from './App'

function renderAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  )
}

beforeEach(() => {
  mockUser = null
  mockLoading = false
})

describe('App portal gate role spellings', () => {
  it('admits CHURCH_ADMIN staff', () => {
    mockUser = { username: 'ca', roles: ['CHURCH_ADMIN'] }
    renderAt('/dashboard')
    expect(screen.getByTestId('dashboard')).toBeInTheDocument()
    expect(screen.getByTestId('bootstrapper')).toBeInTheDocument()
  })

  it('admits lowercase and padded spellings', () => {
    mockUser = { username: 's', roles: ['  admin  '] }
    const first = renderAt('/dashboard')
    expect(screen.getByTestId('dashboard')).toBeInTheDocument()
    first.unmount()
    mockUser = { username: 's', roles: ['role_deacon'] }
    renderAt('/dashboard')
    expect(screen.getByTestId('dashboard')).toBeInTheDocument()
  })

  it('denies null role entries fail-closed', () => {
    mockUser = { username: 'n', roles: [null, undefined] }
    renderAt('/dashboard')
    expect(screen.getByRole('alert')).toHaveTextContent('Access denied')
    expect(screen.queryByTestId('dashboard')).not.toBeInTheDocument()
  })

  it('denies missing and non-array roles', () => {
    mockUser = { username: 'noroles' }
    const first = renderAt('/dashboard')
    expect(screen.getByRole('alert')).toBeInTheDocument()
    first.unmount()
    mockUser = { username: 'strroles', roles: 'ADMIN' }
    renderAt('/dashboard')
    expect(screen.getByRole('alert')).toBeInTheDocument()
  })
})

describe('App portal gate leadership titles denied', () => {
  it('denies a titles array without a portal role', () => {
    mockUser = { username: 't', roles: ['MEMBER'], titles: ['Choir Member'] }
    renderAt('/members')
    expect(screen.getByRole('alert')).toHaveTextContent('Access denied')
    expect(screen.queryByTestId('members')).not.toBeInTheDocument()
  })

  it('denies a singular leadershipTitle without a portal role', () => {
    mockUser = { username: 't', roles: [], leadershipTitle: 'Usher' }
    renderAt('/members')
    expect(screen.getByRole('alert')).toHaveTextContent('Access denied')
    expect(screen.queryByTestId('members')).not.toBeInTheDocument()
  })

  it('denies blank titles only', () => {
    mockUser = { username: 'b', roles: [], leadershipTitles: ['   ', ''] }
    renderAt('/dashboard')
    expect(screen.getByRole('alert')).toHaveTextContent('Access denied')
    expect(screen.queryByTestId('dashboard')).not.toBeInTheDocument()
  })

  it('denies blank singular title', () => {
    mockUser = { username: 'b', roles: ['MEMBER'], leadershipTitle: '   ' }
    renderAt('/dashboard')
    expect(screen.getByRole('alert')).toBeInTheDocument()
  })
})

describe('App public and protected guards', () => {
  it('shows loading on protected route while auth loads', () => {
    mockLoading = true
    renderAt('/dashboard')
    expect(screen.getByText('common.loading')).toBeInTheDocument()
    expect(screen.queryByTestId('dashboard')).not.toBeInTheDocument()
  })

  it('sends password rotation users to first login', () => {
    mockUser = { username: 'r', roles: ['ADMIN'], mustChangePassword: true }
    renderAt('/login')
    expect(screen.getByTestId('first-login')).toBeInTheDocument()
  })

  it('sends profile-missing users to onboarding', () => {
    mockUser = { username: 'o', roles: ['ADMIN'], securityState: { onboardingMissing: ['PROFILE'] } }
    renderAt('/login')
    expect(screen.getByTestId('onboarding')).toBeInTheDocument()
  })
})

describe('App route table', () => {
  it('renders search for admitted staff', () => {
    mockUser = { username: 's', roles: ['ELDER'] }
    renderAt('/search')
    expect(screen.getByTestId('search')).toBeInTheDocument()
  })

  it('denies search for plain members with no portal data', () => {
    mockUser = { username: 'm', roles: ['MEMBER'] }
    renderAt('/search')
    expect(screen.getByRole('alert')).toBeInTheDocument()
    expect(screen.queryByTestId('search')).not.toBeInTheDocument()
  })
})
