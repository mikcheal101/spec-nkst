import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key }),
}))

const mockNavigate = vi.fn()
vi.mock('react-router-dom', () => ({
  useNavigate: () => mockNavigate,
  useLocation: () => ({ pathname: '/onboarding', search: '', state: null }),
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
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({ user: null, loading: false, refreshSession: mockRefreshSession }),
}))

import OnboardingProfileForm from './OnboardingProfileForm'

beforeEach(() => {
  vi.clearAllMocks()
  mockPending = false
  mockStatus.mockReturnValue({ data: undefined, isLoading: false, isError: false })
  mockUpdate.mockResolvedValue({ missing: [] })
  mockRefreshSession.mockResolvedValue(true)
})

// Cover pending, missing status, and empty success branches.
describe('OnboardingProfileForm branches', () => {
  it('shows the saving state and locks the form', () => {
    mockPending = true
    mockStatus.mockReturnValue({
      data: { fullName: 'Ada', email: 'ada@example.org', phoneNumber: '0801' },
      isLoading: false,
      isError: false,
    })
    render(<OnboardingProfileForm target="/dashboard" />)
    expect(screen.getByText('onboarding.saving')).toBeInTheDocument()
    expect(screen.getByText('onboarding.saving')).toBeDisabled()
  })

  it('keeps empty fields when status data is missing', () => {
    render(<OnboardingProfileForm target="/dashboard" />)
    expect(screen.getByLabelText('onboarding.fields.fullName')).toHaveValue('')
    expect(screen.getByLabelText('onboarding.fields.email')).toHaveValue('')
  })

  it('shows success with empty values when status is missing', async () => {
    const user = userEvent.setup()
    render(<OnboardingProfileForm target="/dashboard" />)
    await user.type(screen.getByLabelText('onboarding.fields.fullName'), 'Ada Operator')
    await user.type(screen.getByLabelText('onboarding.fields.email'), 'ada@example.org')
    await user.type(screen.getByLabelText('onboarding.fields.phoneNumber'), '08012345678')
    await user.click(screen.getByText('onboarding.save'))
    expect(await screen.findByTestId('onboarding-success')).toBeInTheDocument()
  })
})
