import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key }),
}))

const mockNavigate = vi.fn()
let mockLocationState: unknown = { from: '/settings' }
vi.mock('react-router-dom', () => ({
  useNavigate: () => mockNavigate,
  useLocation: () => ({ pathname: '/onboarding', search: '', state: mockLocationState }),
  Navigate: (props: any) => <div data-testid="navigate" data-to={props.to} />,
}))

const mockStatus = vi.fn()
const mockUpdate = vi.fn()
let mockPending = false
vi.mock('../hooks/useSecurityState', () => ({
  useOnboardingStatus: () => mockStatus(),
  useUpdateOnboardingProfile: () => ({ mutateAsync: mockUpdate, isPending: mockPending }),
}))

const mockRefreshSession = vi.fn()
let mockUser: any = { username: 'super-admin' }
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({ user: mockUser, loading: false, refreshSession: mockRefreshSession }),
}))

vi.mock('../components/AuthLayout', () => ({
  default: ({ children }: any) => <div>{children}</div>,
}))

import Onboarding, { OnboardingRoute } from './Onboarding'

function fullStatus(overrides: Record<string, unknown> = {}) {
  return {
    data: {
      onboardingRequired: true, passwordChangeRequired: false, profileRequired: true,
      missing: ['PROFILE'], fullName: 'Ada N. Operator', email: '', phoneNumber: '08012345678',
      ...overrides,
    },
    isLoading: false,
    isError: false,
  }
}

beforeEach(() => {
  vi.clearAllMocks()
  mockLocationState = { from: '/settings' }
  mockUser = { username: 'super-admin' }
  mockPending = false
  mockStatus.mockReturnValue(fullStatus())
  mockUpdate.mockResolvedValue({ missing: [] })
  mockRefreshSession.mockResolvedValue(true)
})

// Cover status, user, and route branches.
describe('Onboarding branches', () => {
  it('shows pending steps when status data is missing', () => {
    mockStatus.mockReturnValue({ data: undefined, isLoading: false, isError: false })
    render(<Onboarding />)
    expect(screen.getByTestId('onboarding-step-password')).toHaveAttribute('aria-current', 'step')
    expect(screen.getByText('onboarding.passwordFirst')).toBeInTheDocument()
  })

  it('marks both steps done when no work remains', () => {
    mockStatus.mockReturnValue(fullStatus({ profileRequired: false, missing: [] as string[] }))
    render(<Onboarding />)
    expect(screen.getByTestId('onboarding-stepper-position')).toHaveTextContent('Step 2 of 2')
    expect(screen.queryByText('onboarding.passwordFirst')).not.toBeInTheDocument()
  })

  it('keeps profile active when PROFILE is still missing', () => {
    mockStatus.mockReturnValue(fullStatus({ profileRequired: false, missing: ['PROFILE'] }))
    render(<Onboarding />)
    expect(screen.getByTestId('onboarding-step-profile')).toHaveAttribute('aria-current', 'step')
  })

  it('renders without a user name', () => {
    mockUser = null
    mockStatus.mockReturnValue(fullStatus({ email: 'ada@example.org' }))
    render(<Onboarding />)
    expect(screen.getByText('onboarding.signedInAs')).toBeInTheDocument()
  })

  it('sends a first-login return route to the dashboard', async () => {
    mockLocationState = { from: '/first-login' }
    mockStatus.mockReturnValue(fullStatus({ email: 'ada@example.org' }))
    const user = userEvent.setup()
    render(<Onboarding />)
    await user.click(screen.getByText('onboarding.save'))
    await screen.findByTestId('onboarding-success')
    await user.click(screen.getByText('onboarding.success.continue'))
    await waitFor(() => expect(mockNavigate).toHaveBeenLastCalledWith('/dashboard', { replace: true }))
  })
})

describe('OnboardingRoute rotation guard', () => {
  it('sends a rotation-required user to first-login', () => {
    mockUser = { username: 'temporary-user', mustChangePassword: true }
    render(<OnboardingRoute><div>form</div></OnboardingRoute>)
    expect(screen.getByTestId('navigate')).toHaveAttribute('data-to', '/first-login')
    expect(screen.queryByText('form')).not.toBeInTheDocument()
  })
})
