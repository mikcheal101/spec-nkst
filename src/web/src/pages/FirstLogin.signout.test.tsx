import { render, screen, waitFor } from '@testing-library/react'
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

function seedSession() {
  localStorage.setItem('accessToken', 'seed-access')
  localStorage.setItem('refreshToken', 'seed-refresh')
}

beforeEach(() => {
  vi.clearAllMocks()
  localStorage.clear()
  mockLogin.mockResolvedValue(null)
  mockLogout.mockReturnValue(new Promise<void>(() => {}))
})

describe('FirstLogin immediate sign-out (US2)', () => {
  it('clears tokens and session state immediately without waiting for server logout', async () => {
    seedSession()
    const user = userEvent.setup()
    render(<FirstLogin />)

    await user.click(screen.getByText('firstLogin.signOut'))

    expect(mockLogout).toHaveBeenCalledTimes(1)
    expect(mockClearSession).toHaveBeenCalledTimes(1)
    expect(localStorage.getItem('accessToken')).toBeNull()
    expect(localStorage.getItem('refreshToken')).toBeNull()
  })

  it('navigates to /login exactly once within 2 seconds with no hang or double navigation', async () => {
    seedSession()
    const initialHref = window.location.href
    const user = userEvent.setup()
    render(<FirstLogin />)
    const startedAt = performance.now()

    await user.click(screen.getByText('firstLogin.signOut'))

    await waitFor(
      () => expect(mockNavigate).toHaveBeenCalledWith('/login', { replace: true }),
      { timeout: 2000 },
    )
    expect(performance.now() - startedAt).toBeLessThan(2000)

    await user.click(screen.getByText('firstLogin.signOut'))
    expect(mockNavigate).toHaveBeenCalledTimes(1)
    expect(window.location.href).toBe(initialHref)
  })
})
