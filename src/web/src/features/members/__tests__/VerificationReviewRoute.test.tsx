/**
 * 026 US3 route-level test: /verification-review is guarded by
 * VerificationReviewGuard so an expired (unauthenticated) session can only
 * land on /login, and a session without verification authority is denied
 * before any queue fetch. (Protected nesting was reverted: it rendered an
 * inline denial for members instead of the specified /dashboard redirect.)
 */
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
}))
vi.mock('react-hot-toast', () => ({ default: { error: vi.fn(), success: vi.fn() } }))

let mockUser: any = null
vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => ({ user: mockUser, loading: false, login: vi.fn(), logout: vi.fn() }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))
vi.mock('../../../components/Layout', () => ({ default: ({ children }: any) => <div>{children}</div> }))
vi.mock('../../../components/TierSessionBootstrapper', () => ({ default: () => null }))
vi.mock('../../../shared/components/LanguageSwitcher', () => ({ default: () => <div /> }))
vi.mock('../../../pages/Dashboard', () => ({ default: () => <div data-testid="dashboard" /> }))
vi.mock('../../../pages/Members', () => ({ default: () => <div /> }))
vi.mock('../../../pages/PersonDetail', () => ({ default: () => <div /> }))
vi.mock('../../../pages/Pastors', () => ({ default: () => <div /> }))
vi.mock('../../../pages/PastorDetail', () => ({ default: () => <div /> }))
vi.mock('../../../pages/Elders', () => ({ default: () => <div /> }))
vi.mock('../../../pages/Deacons', () => ({ default: () => <div /> }))
vi.mock('../../../pages/Announcements', () => ({ default: () => <div /> }))
vi.mock('../../../pages/CommunicantApprovals', () => ({ default: () => <div /> }))
vi.mock('../../../pages/Contributions', () => ({ default: () => <div /> }))
vi.mock('../../../pages/Projects', () => ({ default: () => <div /> }))
vi.mock('../../../pages/Churches', () => ({ default: () => <div /> }))
vi.mock('../../../pages/ChurchDetail', () => ({ default: () => <div /> }))
vi.mock('../../../pages/Notifications', () => ({ default: () => <div /> }))
vi.mock('../../../pages/Settings', () => ({ default: () => <div /> }))
vi.mock('../../../pages/Profile', () => ({ default: () => <div /> }))
vi.mock('../../../pages/Login', () => ({ default: () => <div data-testid="login" /> }))
vi.mock('../../../pages/ForgotPassword', () => ({ default: () => <div /> }))
vi.mock('../../../pages/ResetPassword', () => ({ default: () => <div /> }))
vi.mock('../../../pages/FirstLogin', () => ({
  default: () => <div />,
  FirstLoginRoute: ({ children }: any) => <>{children}</>,
}))
vi.mock('../../../pages/Onboarding', () => ({
  default: () => <div />,
  OnboardingRoute: ({ children }: any) => <>{children}</>,
}))
vi.mock('../../../pages/SearchResults', () => ({ default: () => <div /> }))
vi.mock('../../../pages/members/VerificationReviewQueue', () => ({
  VerificationReviewQueue: () => <div data-testid="verification-queue" />,
}))

import App from '../../../App'

function validSecurityState() {
  return {
    mustChangePassword: false,
    onboardingRequired: false,
    onboardingMissing: [],
    credentialState: 'ACTIVE',
    credentialEpoch: 1,
  }
}

function renderAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  )
}

afterEach(() => {
  mockUser = null
})

describe('026 /verification-review route guard', () => {
  it('sends an expired (unauthenticated) session to /login with no fetch', () => {
    mockUser = null
    const fetchSpy = vi.spyOn(globalThis, 'fetch').mockRejectedValue(new Error('must not fetch'))
    renderAt('/verification-review')

    expect(screen.getByTestId('login')).toBeInTheDocument()
    expect(screen.queryByTestId('verification-queue')).not.toBeInTheDocument()
    expect(fetchSpy).not.toHaveBeenCalled()
  })

  it('denies a member without verification authority to /dashboard with no fetch', () => {
    mockUser = {
      username: 'plain-member',
      roles: ['ADMIN'],
      permissions: ['MEMBERS:READ'],
      hasAuthority: false,
      securityState: validSecurityState(),
    }
    const fetchSpy = vi.spyOn(globalThis, 'fetch').mockRejectedValue(new Error('must not fetch'))
    renderAt('/verification-review')

    expect(screen.getByTestId('dashboard')).toBeInTheDocument()
    expect(screen.queryByTestId('verification-queue')).not.toBeInTheDocument()
    expect(fetchSpy).not.toHaveBeenCalled()
  })

  it('renders the queue for a clerk with verification authority', () => {
    mockUser = {
      username: 'clerk',
      roles: ['ADMIN'],
      permissions: ['MEMBERS:UPDATE'],
      hasAuthority: true,
      securityState: validSecurityState(),
    }
    renderAt('/verification-review')

    expect(screen.getByTestId('verification-queue')).toBeInTheDocument()
    expect(screen.queryByTestId('login')).not.toBeInTheDocument()
  })
})
