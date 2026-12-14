import { describe, it, expect, vi, beforeEach } from 'vitest'
import { render, screen } from '@testing-library/react'
import Profile from './Profile'
import { ApiError } from '../shared/utils/error'

const mockRefetch = vi.fn()

let profileState: any

let mockUser: any = { username: 'u', phoneNumber: '1234567', roles: [] }
let statusState: any = { data: undefined, isLoading: true }

vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({ user: mockUser, updateProfileContext: vi.fn() }),
}))
vi.mock('../hooks/useAuth', () => ({
  useProfile: () => profileState,
  useUpdateProfile: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useChangePassword: () => ({ mutateAsync: vi.fn(), isPending: false }),
}))
vi.mock('../hooks/useSecurityState', () => ({
  useOnboardingStatus: () => statusState,
  useUpdateOnboardingProfile: () => ({ mutateAsync: vi.fn(), isPending: false }),
}))
vi.mock('react-router-dom', () => ({
  Link: ({ to, children }: any) => <a href={to}>{children}</a>,
}))
vi.mock('../services/api', () => ({ authApi: { stepUp: vi.fn() } }))
vi.mock('../shared/utils/swal', () => ({ showSuccessToast: vi.fn(), showErrorToast: vi.fn() }))
vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (k: string) => k }) }))

beforeEach(() => {
  vi.clearAllMocks()
  mockUser = { username: 'u', phoneNumber: '1234567', roles: [] }
  statusState = { data: undefined, isLoading: true }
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

// US1 secondary isolation. Secondary 403/404 never denies the main form.
describe('US1 isolated secondary failure', () => {
  beforeEach(() => {
    mockUser = {
      username: 'u',
      phoneNumber: '1234567',
      roles: ['SUPER_ADMIN'],
      securityState: { mustChangePassword: false, onboardingRequired: false, onboardingMissing: [] },
      securityStateGated: false,
      mustChangePassword: false,
    }
  })

  it('keeps the main form usable with a neutral fallback on secondary 403', async () => {
    statusState = { data: undefined, isLoading: false, isError: true, error: new ApiError('denied', { status: 403 }) }
    render(<Profile />)
    expect(await screen.findByDisplayValue('A')).toBeInTheDocument()
    expect(await screen.findByTestId('account-profile-unavailable')).toBeInTheDocument()
    expect(screen.queryByTestId('profile-access-denied')).not.toBeInTheDocument()
    expect(screen.queryByTestId('profile-load-error')).not.toBeInTheDocument()
  })

  it('keeps the main form usable with a neutral fallback on secondary 404', async () => {
    statusState = { data: undefined, isLoading: false, isError: true, error: new ApiError('missing', { status: 404 }) }
    render(<Profile />)
    expect(await screen.findByDisplayValue('A')).toBeInTheDocument()
    expect(await screen.findByTestId('account-profile-unavailable')).toBeInTheDocument()
    expect(screen.queryByTestId('profile-access-denied')).not.toBeInTheDocument()
    expect(screen.queryByTestId('profile-load-error')).not.toBeInTheDocument()
  })
})
