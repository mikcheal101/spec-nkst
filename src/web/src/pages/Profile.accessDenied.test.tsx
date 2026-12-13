import { describe, it, expect, vi, beforeEach } from 'vitest'
import { render, screen } from '@testing-library/react'
import Profile from './Profile'
import { ApiError } from '../shared/utils/error'

const mockRefetch = vi.fn()

let profileState: any

vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({ user: { username: 'u', phoneNumber: '1234567', roles: [] }, updateProfileContext: vi.fn() }),
}))
vi.mock('../hooks/useAuth', () => ({
  useProfile: () => profileState,
  useUpdateProfile: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useChangePassword: () => ({ mutateAsync: vi.fn(), isPending: false }),
}))
vi.mock('../hooks/useSecurityState', () => ({
  useOnboardingStatus: () => ({ data: undefined, isLoading: true }),
  useUpdateOnboardingProfile: () => ({ mutateAsync: vi.fn(), isPending: false }),
}))
vi.mock('../services/api', () => ({ authApi: { stepUp: vi.fn() } }))
vi.mock('../shared/utils/swal', () => ({ showSuccessToast: vi.fn(), showErrorToast: vi.fn() }))
vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (k: string) => k }) }))

beforeEach(() => {
  vi.clearAllMocks()
  profileState = {
    data: { firstName: 'A', lastName: 'B', middleName: '', email: 'a@b.com', phoneNumber: '1234567', username: 'u' },
    isLoading: false,
    isError: false,
    error: null,
    refetch: mockRefetch,
  }
})

describe('Profile access-denied mapping', () => {
  it('renders denial panel for 403 with no Retry and no data', async () => {
    profileState = { data: undefined, isLoading: false, isError: true, error: new ApiError('denied', { status: 403 }), refetch: mockRefetch }
    render(<Profile />)
    expect(await screen.findByTestId('profile-access-denied')).toBeInTheDocument()
    expect(screen.getByText('profile.accessDeniedTitle')).toBeInTheDocument()
    expect(screen.getByText('profile.accessDeniedBody')).toBeInTheDocument()
    expect(screen.queryByText('common.retry')).not.toBeInTheDocument()
    expect(screen.queryByDisplayValue('A')).not.toBeInTheDocument()
    expect(screen.queryByTestId('profile-load-error')).not.toBeInTheDocument()
  })

  it('renders denial panel for 404 with no Retry and no data', async () => {
    profileState = { data: undefined, isLoading: false, isError: true, error: new ApiError('missing', { status: 404 }), refetch: mockRefetch }
    render(<Profile />)
    expect(await screen.findByTestId('profile-access-denied')).toBeInTheDocument()
    expect(screen.queryByText('common.retry')).not.toBeInTheDocument()
    expect(screen.queryByTestId('profile-load-error')).not.toBeInTheDocument()
  })

  it('keeps load-error with Retry for 500 faults', async () => {
    profileState = { data: undefined, isLoading: false, isError: true, error: new ApiError('boom', { status: 500 }), refetch: mockRefetch }
    render(<Profile />)
    expect(await screen.findByTestId('profile-load-error')).toBeInTheDocument()
    expect(screen.getByText('common.retry')).toBeInTheDocument()
    expect(screen.queryByTestId('profile-access-denied')).not.toBeInTheDocument()
  })

  it('fills state with no banner on 200 clean load', async () => {
    render(<Profile />)
    expect(await screen.findByDisplayValue('A')).toBeInTheDocument()
    expect(screen.queryByTestId('profile-access-denied')).not.toBeInTheDocument()
    expect(screen.queryByTestId('profile-load-error')).not.toBeInTheDocument()
  })
})
