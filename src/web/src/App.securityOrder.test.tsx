import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
}))
vi.mock('react-hot-toast', () => ({ default: { error: vi.fn(), success: vi.fn() } }))

let mockUser: any = null
let mockLoading = false

vi.mock('./context/AuthContext', () => ({
  useAuth: () => ({ user: mockUser, loading: mockLoading, login: vi.fn(), logout: vi.fn() }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))
vi.mock('./pages/Dashboard', () => ({ default: () => <div data-testid="dashboard" /> }))
vi.mock('./pages/Login', () => ({ default: () => <div data-testid="login" /> }))
vi.mock('./pages/FirstLogin', async (importOriginal) => {
  const actual = await importOriginal<typeof import('./pages/FirstLogin')>()
  return { ...actual, default: () => <div data-testid="first-login" /> }
})
vi.mock('./pages/Onboarding', async (importOriginal) => {
  const actual = await importOriginal<typeof import('./pages/Onboarding')>()
  return { ...actual, default: () => <div data-testid="onboarding" /> }
})
vi.mock('./components/Layout', () => ({ default: ({ children }: any) => <div>{children}</div> }))
vi.mock('./components/TierGate', () => ({ default: ({ children }: any) => <>{children}</> }))
vi.mock('./components/TierSessionBootstrapper', () => ({ default: () => <div data-testid="bootstrapper" /> }))
vi.mock('./shared/components/LanguageSwitcher', () => ({ default: () => <div /> }))

import App from './App'

function rotationUser() {
  return {
    username: 'temporary-user',
    roles: ['MEMBER'],
    mustChangePassword: true,
    securityState: {
      mustChangePassword: true,
      onboardingMissing: [],
      onboardingRequired: false,
      credentialState: 'ACTIVE',
    },
  }
}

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

describe('App security order over portal gate', () => {
  it('lands a rotation-required user with no portal role on first-login', () => {
    mockUser = rotationUser()
    renderAt('/dashboard')
    expect(screen.getByTestId('first-login')).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(screen.queryByTestId('dashboard')).not.toBeInTheDocument()
  })

  it('lands a rotation-required user visiting onboarding on first-login', () => {
    mockUser = rotationUser()
    renderAt('/onboarding')
    expect(screen.getByTestId('first-login')).toBeInTheDocument()
    expect(screen.queryByTestId('onboarding')).not.toBeInTheDocument()
  })
})
