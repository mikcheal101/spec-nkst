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
vi.mock('../hooks/useSecurityState', () => ({
  useOnboardingStatus: () => mockStatus(),
  useUpdateOnboardingProfile: () => ({ mutateAsync: mockUpdate, isPending: false }),
}))

const mockRefreshSession = vi.fn()
let mockUser: any = { username: 'super-admin', securityState: { onboardingMissing: ['PROFILE'] } }
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({ user: mockUser, refreshSession: mockRefreshSession }),
}))

vi.mock('../components/AuthLayout', () => ({
  default: ({ title, children }: any) => <div><h2>{title}</h2>{children}</div>,
}))

import Onboarding, { OnboardingRoute } from './Onboarding'
import { ApiError } from '../shared/utils/error'

function status(overrides: Record<string, unknown> = {}) {
  return {
    data: {
      onboardingRequired: true,
      passwordChangeRequired: false,
      profileRequired: true,
      missing: ['PROFILE'],
      fullName: 'Ada N. Operator',
      email: '',
      phoneNumber: '08012345678',
      ...overrides,
    },
    isLoading: false,
    isError: false,
  }
}

beforeEach(() => {
  vi.clearAllMocks()
  mockLocationState = { from: '/settings' }
  mockUser = { username: 'super-admin', securityState: { onboardingMissing: ['PROFILE'] } }
  mockStatus.mockReturnValue(status())
  mockUpdate.mockResolvedValue({
    onboardingRequired: false,
    passwordChangeRequired: false,
    profileRequired: false,
    missing: [],
    fullName: 'Ada N. Operator',
    email: 'ada@example.org',
    phoneNumber: '08012345678',
  })
  mockRefreshSession.mockResolvedValue(true)
})

describe('Onboarding', () => {
  it('renders the two independent steps and prefills interrupted values', () => {
    render(<Onboarding />)

    expect(screen.getByText('onboarding.title')).toBeInTheDocument()
    expect(screen.getByTestId('onboarding-step-password')).toHaveTextContent('onboarding.steps.password')
    expect(screen.getByTestId('onboarding-step-profile')).toHaveTextContent('onboarding.steps.profile')
    expect(screen.getByLabelText('onboarding.fields.fullName')).toHaveValue('Ada N. Operator')
    expect(screen.getByLabelText('onboarding.fields.email')).toHaveValue('')
    expect(screen.getByLabelText('onboarding.fields.phoneNumber')).toHaveValue('08012345678')
  })

  it('validates each field before calling the API', async () => {
    mockStatus.mockReturnValue(status({ fullName: '', email: '', phoneNumber: '' }))
    const user = userEvent.setup()
    render(<Onboarding />)

    await user.click(screen.getByText('onboarding.save'))

    expect(mockUpdate).not.toHaveBeenCalled()
    expect(screen.getByText('onboarding.errors.fullNameRequired')).toBeInTheDocument()
    expect(screen.getByText('onboarding.errors.emailRequired')).toBeInTheDocument()
    expect(screen.getByText('onboarding.errors.phoneRequired')).toBeInTheDocument()
  })

  it('rejects an invalid email and phone without calling the API', async () => {
    mockStatus.mockReturnValue(status({ fullName: 'Ada', email: '', phoneNumber: '' }))
    const user = userEvent.setup()
    render(<Onboarding />)

    await user.type(screen.getByLabelText('onboarding.fields.email'), 'not-an-email')
    await user.type(screen.getByLabelText('onboarding.fields.phoneNumber'), '12ab')
    await user.click(screen.getByText('onboarding.save'))

    expect(mockUpdate).not.toHaveBeenCalled()
    expect(screen.getByText('onboarding.errors.emailInvalid')).toBeInTheDocument()
    expect(screen.getByText('onboarding.errors.phoneInvalid')).toBeInTheDocument()
  })

  it('saves all three values, refreshes the session, and confirms success', async () => {
    const user = userEvent.setup()
    render(<Onboarding />)

    await user.type(screen.getByLabelText('onboarding.fields.email'), 'ADA@Example.ORG')
    await user.click(screen.getByText('onboarding.save'))

    await waitFor(() => expect(mockUpdate).toHaveBeenCalledWith({
      fullName: 'Ada N. Operator',
      email: 'ada@example.org',
      phoneNumber: '08012345678',
    }))
    expect(mockRefreshSession).toHaveBeenCalled()
    expect(await screen.findByTestId('onboarding-success')).toBeInTheDocument()
    expect(screen.getByText('onboarding.success.title')).toBeInTheDocument()

    await user.click(screen.getByText('onboarding.success.continue'))
    expect(mockNavigate).toHaveBeenCalledWith('/settings', { replace: true })
  })

  it('shows conflict guidance without disclosing the other account', async () => {
    mockUpdate.mockRejectedValue(new ApiError('conflict', {
      status: 409,
      code: 'EMAIL_ALREADY_EXISTS',
    }))
    const user = userEvent.setup()
    render(<Onboarding />)

    await user.type(screen.getByLabelText('onboarding.fields.email'), 'taken@example.org')
    await user.click(screen.getByText('onboarding.save'))

    expect(await screen.findByText('onboarding.conflicts.email')).toBeInTheDocument()
    expect(screen.queryByText(/another account/i)).not.toBeInTheDocument()
  })

  it('shows explicit clear guidance returned by the server', async () => {
    mockUpdate.mockRejectedValue(new ApiError('clear', {
      status: 400,
      code: 'PROFILE_CLEAR_NOT_ALLOWED',
    }))
    const user = userEvent.setup()
    render(<Onboarding />)

    await user.type(screen.getByLabelText('onboarding.fields.email'), 'ada@example.org')
    await user.click(screen.getByText('onboarding.save'))

    expect(await screen.findByText('onboarding.errors.clearNotAllowed')).toBeInTheDocument()
  })

  it('shows the password step as pending and links to first-login', async () => {
    mockStatus.mockReturnValue(status({ passwordChangeRequired: true, missing: ['PASSWORD', 'PROFILE'] }))
    const user = userEvent.setup()
    render(<Onboarding />)

    expect(screen.getByTestId('onboarding-step-password')).toHaveTextContent('onboarding.steps.passwordPending')
    await user.click(screen.getByText('onboarding.goToPassword'))
    expect(mockNavigate).toHaveBeenCalledWith('/first-login', expect.objectContaining({ replace: true }))
  })

  it('OnboardingRoute requires authentication but still renders a completed session', () => {
    mockUser = { username: 'super-admin' }
    const { unmount } = render(<OnboardingRoute><div>form</div></OnboardingRoute>)
    expect(screen.getByText('form')).toBeInTheDocument()
    unmount()

    mockUser = null
    render(<OnboardingRoute><div>form</div></OnboardingRoute>)
    expect(screen.getByTestId('navigate')).toHaveAttribute('data-to', '/login')
  })
})
