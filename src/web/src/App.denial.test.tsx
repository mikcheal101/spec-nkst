import { render, screen } from '@testing-library/react'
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
vi.mock('./pages/Login', () => ({ default: () => <div data-testid="login" /> }))
vi.mock('./pages/ForgotPassword', () => ({ default: () => <div /> }))
vi.mock('./pages/ResetPassword', () => ({ default: () => <div /> }))
vi.mock('./pages/FirstLogin', () => ({
  default: () => <div />,
  FirstLoginRoute: ({ children }: any) => <>{children}</>,
}))
vi.mock('./pages/Onboarding', () => ({
  default: () => <div />,
  OnboardingRoute: ({ children }: any) => <>{children}</>,
}))
vi.mock('./components/Layout', () => ({ default: ({ children }: any) => <div>{children}</div> }))
vi.mock('./components/SecurityGate', () => ({ default: ({ children }: any) => <>{children}</> }))
vi.mock('./components/TierGate', () => ({ default: ({ children }: any) => <>{children}</> }))
vi.mock('./components/TierSessionBootstrapper', () => ({ default: () => null }))
vi.mock('./shared/components/LanguageSwitcher', () => ({ default: () => <div /> }))

import App from './App'
import { elder, plainBaptised, plainNonBaptised } from './test/fixtures/portalRoles'

function PathProbe({ ref }: { ref: { path: string } }) {
  const location = useLocation()
  ref.path = location.pathname
  return null
}

function renderAt(path: string) {
  const ref = { path: '' }
  render(
    <MemoryRouter initialEntries={[path]}>
      <PathProbe ref={ref} />
      <App />
    </MemoryRouter>,
  )
  return ref
}

function expectSessionKept(expectedUsername: string) {
  expect(mockUser).not.toBeNull()
  expect(mockUser.username).toBe(expectedUsername)
}

function expectNoLoginRedirect(ref: { path: string }) {
  expect(screen.queryByTestId('login')).not.toBeInTheDocument()
  expect(ref.path).toBe('/dashboard')
}

function expectSafeNextAction() {
  expect(screen.getByRole('link', { name: /return home|home|mobile/i })).toBeInTheDocument()
}

afterEach(() => {
  mockUser = null
})

describe('US1 inline denial page (T011)', () => {
  it('denies plain baptised inline with session kept and safe next action', () => {
    mockUser = { ...plainBaptised }
    const ref = renderAt('/dashboard')
    expect(screen.getByRole('alert')).toHaveTextContent(/access denied|unauthorized/i)
    expect(screen.queryByTestId('dashboard')).not.toBeInTheDocument()
    expectSessionKept('plain-baptised')
    expectNoLoginRedirect(ref)
    expectSafeNextAction()
  })

  it('denies plain non-baptised inline with session kept and safe next action', () => {
    mockUser = { ...plainNonBaptised }
    const ref = renderAt('/dashboard')
    expect(screen.getByRole('alert')).toHaveTextContent(/access denied|unauthorized/i)
    expect(screen.queryByTestId('dashboard')).not.toBeInTheDocument()
    expectSessionKept('plain-non-baptised')
    expectNoLoginRedirect(ref)
    expectSafeNextAction()
  })

  it('admits an authorized elder with no denial page', () => {
    mockUser = { ...elder, permissions: ['can_read_announcements'] }
    renderAt('/dashboard')
    expect(screen.getByTestId('dashboard')).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })
})
