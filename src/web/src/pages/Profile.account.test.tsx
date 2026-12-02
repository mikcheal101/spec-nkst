import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key }),
}))
vi.mock('react-router-dom', () => ({
  Link: ({ to, children }: any) => <a href={to}>{children}</a>,
}))
vi.mock('../shared/utils/swal', () => ({
  showSuccessToast: vi.fn(),
  showErrorToast: vi.fn(),
}))

const mockUpdateAccount = vi.fn()
const mockStatus = vi.fn()
vi.mock('../hooks/useSecurityState', () => ({
  useOnboardingStatus: () => mockStatus(),
  useUpdateOnboardingProfile: () => ({ mutateAsync: mockUpdateAccount, isPending: false }),
}))
const mockProfileResult = {
  data: { firstName: 'Ada', lastName: 'Operator', middleName: '', email: 'ada@example.org', phoneNumber: '08012345678', username: 'super-admin' },
  isLoading: false,
  isError: false,
  error: null,
  refetch: vi.fn(),
}
vi.mock('../hooks/useAuth', () => ({
  // Return a stable object: Profile syncs form state from `profile` in an effect keyed on its
  // identity, so a fresh object per render would loop forever.
  useProfile: () => mockProfileResult,
  useUpdateProfile: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useChangePassword: () => ({ mutateAsync: vi.fn(), isPending: false }),
}))
vi.mock('../services/api', () => ({ authApi: { stepUp: vi.fn() } }))

let mockUser: any
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({ user: mockUser, updateProfileContext: vi.fn() }),
}))

import Profile from './Profile'
import { ApiError } from '../shared/utils/error'

function completeStatus(overrides: Record<string, unknown> = {}) {
  return {
    data: {
      onboardingRequired: false,
      passwordChangeRequired: false,
      profileRequired: false,
      missing: [],
      fullName: 'Ada N. Operator',
      email: 'ada@example.org',
      phoneNumber: '08012345678',
      ...overrides,
    },
    isLoading: false,
  }
}

beforeEach(() => {
  vi.clearAllMocks()
  mockUser = {
    username: 'super-admin',
    roles: ['SUPER_ADMIN'],
    securityState: { mustChangePassword: false, onboardingRequired: false, onboardingMissing: [], credentialState: 'ACTIVE', credentialEpoch: 2 },
  }
  mockStatus.mockReturnValue(completeStatus())
  mockUpdateAccount.mockResolvedValue(completeStatus().data)
})

describe('Profile account section', () => {
  it('displays the persisted onboarding profile after onboarding', async () => {
    render(<Profile />)

    expect(await screen.findByTestId('account-profile-section')).toBeInTheDocument()
    expect(screen.getByLabelText('onboarding.fields.fullName')).toHaveValue('Ada N. Operator')
    expect(screen.getByLabelText('onboarding.fields.email')).toHaveValue('ada@example.org')
    expect(screen.getByLabelText('onboarding.fields.phoneNumber')).toHaveValue('08012345678')
  })

  it('warns before sending an explicit clear and requires a second save', async () => {
    const user = userEvent.setup()
    render(<Profile />)

    await screen.findByTestId('account-profile-section')
    const clearButtons = screen.getAllByText('profile.account.clear')
    await user.click(clearButtons[1]) // email
    await user.click(screen.getByTestId('account-profile-save'))

    expect(mockUpdateAccount).not.toHaveBeenCalled()
    expect(screen.getByText('profile.account.clearWarning')).toBeInTheDocument()
    expect(screen.getByText('profile.account.confirmClear')).toBeInTheDocument()

    await user.click(screen.getByText('profile.account.confirmClear'))
    await waitFor(() => expect(mockUpdateAccount).toHaveBeenCalledWith({
      fullName: 'Ada N. Operator',
      email: '',
      phoneNumber: '08012345678',
    }))
  })

  it('cannot silently remove a field while already incomplete and shows guidance', async () => {
    mockStatus.mockReturnValue(completeStatus({ profileRequired: true, missing: ['PROFILE'], email: null }))
    mockUpdateAccount.mockRejectedValue(new ApiError('clear', {
      status: 400,
      code: 'PROFILE_CLEAR_NOT_ALLOWED',
    }))
    render(<Profile />)

    expect(await screen.findByText('profile.account.incomplete')).toBeInTheDocument()
    expect(screen.getByText('profile.account.goToOnboarding')).toBeInTheDocument()
    const clearButtons = screen.getAllByText('profile.account.clear') as HTMLButtonElement[]
    expect(clearButtons.every((button) => button.disabled)).toBe(true)
  })
})
