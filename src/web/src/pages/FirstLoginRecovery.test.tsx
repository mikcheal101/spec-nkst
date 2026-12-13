import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))

const mockNavigate = vi.fn()
vi.mock('react-router-dom', () => ({
  useNavigate: () => mockNavigate,
  useLocation: () => ({ pathname: '/first-login', search: '', state: null }),
  Navigate: (props: any) => <div data-testid="navigate" data-to={props.to} />,
}))

const mockMutation = vi.fn()
vi.mock('../hooks/useSecurityState', () => ({
  useFirstLoginChangePassword: () => ({ mutateAsync: mockMutation, isPending: false }),
}))

const mockLogin = vi.fn()
const mockLogout = vi.fn()
const mockClearSession = vi.fn()
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({
    user: { username: 'temporary-user', mustChangePassword: true },
    loading: false,
    login: mockLogin,
    logout: mockLogout,
    clearSession: mockClearSession,
    hasPermission: () => false,
    refreshPermissions: vi.fn(),
  }),
}))

vi.mock('../components/AuthLayout', () => ({
  default: ({ children }: any) => <div>{children}</div>,
}))

vi.mock('../shared/utils/swal', () => ({
  showErrorToast: vi.fn(),
}))

import FirstLogin from './FirstLogin'
import { ApiError } from '../shared/utils/error'

async function submitRotation(user: ReturnType<typeof userEvent.setup>) {
  await user.type(screen.getByLabelText('firstLogin.currentPassword'), 'Old!Passw0rd12')
  await user.type(screen.getByLabelText('firstLogin.newPassword'), 'New!Passw0rd34')
  await user.type(screen.getByLabelText('firstLogin.confirmPassword'), 'New!Passw0rd34')
  await user.click(screen.getByText('firstLogin.submit'))
}

async function reachRefreshFailure(user: ReturnType<typeof userEvent.setup>) {
  mockMutation.mockResolvedValue({ changed: true })
  mockLogin.mockResolvedValue('Session refresh failed')
  render(<FirstLogin />)
  await submitRotation(user)
  return screen.findByText('firstLogin.signInAgainAction')
}

beforeEach(() => {
  vi.clearAllMocks()
  localStorage.clear()
  mockLogin.mockResolvedValue(null)
})

describe('FirstLogin refresh-failure recovery', () => {
  it('shows the sign-in action only when rotation won but refresh lost', async () => {
    const user = userEvent.setup()
    const action = await reachRefreshFailure(user)
    expect(action).toBeInTheDocument()
    expect(screen.getByText('firstLogin.signInAgain')).toBeInTheDocument()
  })

  it('hides the sign-in action when rotation itself fails', async () => {
    const user = userEvent.setup()
    mockMutation.mockRejectedValue(new ApiError('policy', {
      status: 400,
      code: 'PASSWORD_POLICY_VIOLATION',
      details: { violations: [{ code: 'TOO_SHORT' }] },
    }))
    render(<FirstLogin />)
    await submitRotation(user)
    expect(await screen.findByText('firstLogin.violations.TOO_SHORT')).toBeInTheDocument()
    expect(screen.queryByText('firstLogin.signInAgainAction')).not.toBeInTheDocument()
  })

  it('clears tokens then reaches login on activation', async () => {
    const user = userEvent.setup()
    const action = await reachRefreshFailure(user)
    localStorage.setItem('accessToken', 'stale-access')
    localStorage.setItem('refreshToken', 'stale-refresh')
    await user.click(action)
    expect(localStorage.getItem('accessToken')).toBeNull()
    expect(localStorage.getItem('refreshToken')).toBeNull()
    expect(mockClearSession).toHaveBeenCalled()
    expect(mockNavigate).toHaveBeenCalledWith('/login', { replace: true })
  })

  it('stays safe with empty tokens and double activation', async () => {
    const user = userEvent.setup()
    const action = await reachRefreshFailure(user)
    localStorage.clear()
    await user.click(action)
    await user.click(screen.getByText('firstLogin.signInAgainAction'))
    expect(mockNavigate).toHaveBeenCalledWith('/login', { replace: true })
  })

  it('redirects to login at once on sign-out', async () => {
    const user = userEvent.setup()
    mockMutation.mockResolvedValue({ changed: true })
    render(<FirstLogin />)
    await user.click(screen.getByText('firstLogin.signOut'))
    expect(mockLogout).toHaveBeenCalled()
    expect(mockNavigate).toHaveBeenCalledWith('/login', { replace: true })
  })
})
