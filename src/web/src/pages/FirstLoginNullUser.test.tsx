import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))

const mockNavigate = vi.fn()
vi.mock('react-router-dom', () => ({
  useNavigate: () => mockNavigate,
  useLocation: () => ({ pathname: '/first-login', search: '', state: { from: '/members' } }),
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
    user: null,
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

beforeEach(() => {
  vi.clearAllMocks()
  mockLogin.mockResolvedValue(null)
  mockMutation.mockResolvedValue({ changed: true })
})

describe('FirstLogin null user', () => {
  it('signs in with empty name when no user is stored', async () => {
    const user = userEvent.setup()
    render(<FirstLogin />)
    await user.type(screen.getByLabelText('firstLogin.currentPassword'), 'Old!Passw0rd12')
    await user.type(screen.getByLabelText('firstLogin.newPassword'), 'New!Passw0rd34')
    await user.type(screen.getByLabelText('firstLogin.confirmPassword'), 'New!Passw0rd34')
    await user.click(screen.getByText('firstLogin.submit'))

    await vi.waitFor(() => expect(mockLogin).toHaveBeenCalledWith('', 'New!Passw0rd34', { reload: false }))
    expect(mockNavigate).toHaveBeenCalledWith('/members', { replace: true })
  })
})
