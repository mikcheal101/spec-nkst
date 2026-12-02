import { render, screen } from '@testing-library/react'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key }),
}))

let mockLocation = { pathname: '/settings', search: '?tab=members' }
const mockNavigate = vi.fn()
vi.mock('react-router-dom', () => ({
  useLocation: () => mockLocation,
  Navigate: (props: any) => {
    mockNavigate(props)
    return <div data-testid="navigate" data-to={props.to} />
  },
}))

const mockUseAuth = vi.fn()
vi.mock('../context/AuthContext', () => ({
  useAuth: () => mockUseAuth(),
}))

import SecurityGate from './SecurityGate'
import type { SecurityState } from '../shared/utils/securityState'

function state(overrides: Partial<SecurityState> = {}): SecurityState {
  return {
    mustChangePassword: false,
    onboardingRequired: false,
    onboardingMissing: [],
    credentialState: 'ACTIVE',
    credentialEpoch: 1,
    ...overrides,
  }
}

beforeEach(() => {
  vi.clearAllMocks()
  mockLocation = { pathname: '/settings', search: '?tab=members' }
})

describe('SecurityGate', () => {
  it('shows the loading screen while auth is loading', () => {
    mockUseAuth.mockReturnValue({ user: null, loading: true })
    render(<SecurityGate><div>admin</div></SecurityGate>)
    expect(screen.getByText('common.loading')).toBeInTheDocument()
    expect(screen.queryByText('admin')).not.toBeInTheDocument()
  })

  it('redirects unauthenticated users to login', () => {
    mockUseAuth.mockReturnValue({ user: null, loading: false })
    render(<SecurityGate><div>admin</div></SecurityGate>)
    expect(screen.getByTestId('navigate')).toHaveAttribute('data-to', '/login')
    expect(screen.queryByText('admin')).not.toBeInTheDocument()
  })

  it('redirects a rotation-required session to first-login from a deep link', () => {
    mockUseAuth.mockReturnValue({
      user: { username: 'root', securityState: state({ mustChangePassword: true, onboardingRequired: true, onboardingMissing: ['PASSWORD'] }) },
      loading: false,
    })
    render(<SecurityGate><div>admin</div></SecurityGate>)
    expect(screen.getByTestId('navigate')).toHaveAttribute('data-to', '/first-login')
    expect(mockNavigate).toHaveBeenCalledWith(expect.objectContaining({
      state: { from: '/settings?tab=members' },
    }))
    expect(screen.queryByText('admin')).not.toBeInTheDocument()
  })

  it('redirects a profile-gated session to onboarding from a deep link', () => {
    mockUseAuth.mockReturnValue({
      user: { username: 'root', securityState: state({ onboardingRequired: true, onboardingMissing: ['PROFILE'] }) },
      loading: false,
    })
    render(<SecurityGate><div>admin</div></SecurityGate>)
    expect(screen.getByTestId('navigate')).toHaveAttribute('data-to', '/onboarding')
    expect(screen.queryByText('admin')).not.toBeInTheDocument()
  })

  it('fails closed to login when the security state is malformed or absent', () => {
    mockUseAuth.mockReturnValue({ user: { username: 'root', securityStateGated: true, securityStateIssue: 'MALFORMED' }, loading: false })
    render(<SecurityGate><div>admin</div></SecurityGate>)
    expect(screen.getByTestId('navigate')).toHaveAttribute('data-to', '/login')
    expect(screen.queryByText('admin')).not.toBeInTheDocument()
  })

  it('renders children for an ungated active session', () => {
    mockUseAuth.mockReturnValue({ user: { username: 'admin', securityState: state() }, loading: false })
    render(<SecurityGate><div>admin</div></SecurityGate>)
    expect(screen.getByText('admin')).toBeInTheDocument()
    expect(screen.queryByTestId('navigate')).not.toBeInTheDocument()
  })
})
