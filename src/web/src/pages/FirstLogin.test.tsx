import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))

const mockNavigate = vi.fn()
let mockLocationState: unknown = { from: '/members?page=2' }
vi.mock('react-router-dom', () => ({
  useNavigate: () => mockNavigate,
  useLocation: () => ({ pathname: '/first-login', search: '', state: mockLocationState }),
  Navigate: (props: any) => <div data-testid="navigate" data-to={props.to} data-replace={String(props.replace)} />,
}))

const mockMutation = vi.fn()
vi.mock('../hooks/useSecurityState', () => ({
  useFirstLoginChangePassword: () => ({ mutateAsync: mockMutation, isPending: false }),
}))

const mockLogin = vi.fn()
const mockLogout = vi.fn()
let mockUser: any = { username: 'temporary-user', mustChangePassword: true }
let mockLoading = false
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({
    user: mockUser,
    loading: mockLoading,
    login: mockLogin,
    logout: mockLogout,
    hasPermission: () => false,
    refreshPermissions: vi.fn(),
  }),
}))

vi.mock('../components/AuthLayout', () => ({
  default: ({ title, children }: any) => <div><h2>{title}</h2>{children}</div>,
}))

vi.mock('../shared/utils/swal', () => ({
  showErrorToast: vi.fn(),
}))

import FirstLogin, { FirstLoginRoute } from './FirstLogin'
import { ApiError } from '../shared/utils/error'

function fillForm(current = 'Old!Passw0rd1', next = 'New!Passw0rd2', confirm = next) {
  return {
    current: screen.getByLabelText('firstLogin.currentPassword'),
    next: screen.getByLabelText('firstLogin.newPassword'),
    confirm: screen.getByLabelText('firstLogin.confirmPassword'),
    values: { current, next, confirm },
  }
}

beforeEach(() => {
  vi.clearAllMocks()
  mockLocationState = { from: '/members?page=2' }
  mockUser = { username: 'temporary-user', mustChangePassword: true }
  mockLoading = false
  mockLogin.mockResolvedValue(null)
})

describe('FirstLogin rotation', () => {
  it('renders the rotation form, policy guidance, and no step-up field', () => {
    render(<FirstLogin />)

    expect(screen.getByText('firstLogin.title')).toBeInTheDocument()
    expect(screen.getByLabelText('firstLogin.currentPassword')).toBeInTheDocument()
    expect(screen.getByLabelText('firstLogin.newPassword')).toBeInTheDocument()
    expect(screen.getByLabelText('firstLogin.confirmPassword')).toBeInTheDocument()
    expect(screen.getByText('firstLogin.policy')).toBeInTheDocument()
    expect(screen.getByText('firstLogin.submit')).toBeInTheDocument()
    expect(screen.queryByLabelText(/step-up/i)).not.toBeInTheDocument()
  })

  it('blocks a confirmation mismatch before calling the API', async () => {
    const user = userEvent.setup()
    render(<FirstLogin />)
    const fields = fillForm()

    await user.type(fields.current, fields.values.current)
    await user.type(fields.next, fields.values.next)
    await user.type(fields.confirm, 'Different!Passw0rd3')
    await user.click(screen.getByText('firstLogin.submit'))

    expect(mockMutation).not.toHaveBeenCalled()
    expect(screen.getByText('firstLogin.violations.MISMATCH')).toBeInTheDocument()
  })

  it('maps server policy violations to localized guidance', async () => {
    mockMutation.mockRejectedValue(new ApiError('policy', {
      status: 400,
      code: 'PASSWORD_POLICY_VIOLATION',
      details: { violations: [{ code: 'TOO_SHORT' }, { code: 'MISSING_SYMBOL' }] },
    }))
    const user = userEvent.setup()
    render(<FirstLogin />)
    const fields = fillForm()

    await user.type(fields.current, fields.values.current)
    await user.type(fields.next, fields.values.next)
    await user.type(fields.confirm, fields.values.confirm)
    await user.click(screen.getByText('firstLogin.submit'))

    expect(await screen.findByText('firstLogin.violations.TOO_SHORT')).toBeInTheDocument()
    expect(screen.getByText('firstLogin.violations.MISSING_SYMBOL')).toBeInTheDocument()
    expect(mockLogin).not.toHaveBeenCalled()
  })

  it('shows expired-credential recovery guidance', async () => {
    mockMutation.mockRejectedValue(new ApiError('expired', {
      status: 401,
      code: 'AUTH_TEMPORARY_CREDENTIAL_EXPIRED',
    }))
    const user = userEvent.setup()
    render(<FirstLogin />)
    const fields = fillForm()

    await user.type(fields.current, fields.values.current)
    await user.type(fields.next, fields.values.next)
    await user.type(fields.confirm, fields.values.confirm)
    await user.click(screen.getByText('firstLogin.submit'))

    expect(await screen.findByText('firstLogin.expiredTitle')).toBeInTheDocument()
    expect(screen.getByText('firstLogin.expiredGuidance')).toBeInTheDocument()
  })

  it('signs in with the new password and resumes the requested route', async () => {
    mockMutation.mockResolvedValue({ securityState: {} })
    const user = userEvent.setup()
    render(<FirstLogin />)
    const fields = fillForm()

    await user.type(fields.current, fields.values.current)
    await user.type(fields.next, fields.values.next)
    await user.type(fields.confirm, fields.values.confirm)
    await user.click(screen.getByText('firstLogin.submit'))

    await vi.waitFor(() => expect(mockLogin).toHaveBeenCalledWith('temporary-user', 'New!Passw0rd2', { reload: false }))
    expect(mockNavigate).toHaveBeenCalledWith('/members?page=2', { replace: true })
  })

  it('falls back to sign-in guidance when the post-rotation session cannot start', async () => {
    mockMutation.mockResolvedValue({ securityState: {} })
    mockLogin.mockResolvedValue('Rate limited')
    const user = userEvent.setup()
    render(<FirstLogin />)
    const fields = fillForm()

    await user.type(fields.current, fields.values.current)
    await user.type(fields.next, fields.values.next)
    await user.type(fields.confirm, fields.values.confirm)
    await user.click(screen.getByText('firstLogin.submit'))

    expect(await screen.findByText('firstLogin.signInAgain')).toBeInTheDocument()
    expect(mockNavigate).not.toHaveBeenCalled()
  })

  it('requires all three fields before calling the API', async () => {
    const user = userEvent.setup()
    render(<FirstLogin />)

    await user.click(screen.getByText('firstLogin.submit'))

    expect(mockMutation).not.toHaveBeenCalled()
    expect(screen.getByText('firstLogin.requiredFields')).toBeInTheDocument()
  })

  it('explains that an ineligible account cannot rotate', async () => {
    mockMutation.mockRejectedValue(new ApiError('ineligible', {
      status: 401,
      code: 'AUTH_ACCOUNT_NOT_ELIGIBLE',
    }))
    const user = userEvent.setup()
    render(<FirstLogin />)
    const fields = fillForm()

    await user.type(fields.current, fields.values.current)
    await user.type(fields.next, fields.values.next)
    await user.type(fields.confirm, fields.values.confirm)
    await user.click(screen.getByText('firstLogin.submit'))

    expect(await screen.findByText('firstLogin.notEligible')).toBeInTheDocument()
  })

  it('maps unknown policy entries to their message or the generic violation label', async () => {
    mockMutation.mockRejectedValue(new ApiError('policy', {
      status: 400,
      code: 'PASSWORD_POLICY_VIOLATION',
      details: {
        violations: [
          { code: 'NOT_A_REAL_CODE' },
          { message: 'Custom policy detail' },
          null,
          { code: 'MISSING_NUMBER' },
        ],
      },
    }))
    const user = userEvent.setup()
    render(<FirstLogin />)
    const fields = fillForm()

    await user.type(fields.current, fields.values.current)
    await user.type(fields.next, fields.values.next)
    await user.type(fields.confirm, fields.values.confirm)
    await user.click(screen.getByText('firstLogin.submit'))

    expect(await screen.findByText('Custom policy detail')).toBeInTheDocument()
    expect(screen.getAllByText('firstLogin.violations.UNKNOWN')).toHaveLength(2)
    expect(screen.getByText('firstLogin.violations.MISSING_NUMBER')).toBeInTheDocument()
  })

  it('shows an API message or the generic fallback for other failures', async () => {
    mockMutation.mockRejectedValueOnce(new ApiError('Rotation failed', { status: 500 }))
    const user = userEvent.setup()
    const { unmount } = render(<FirstLogin />)
    let fields = fillForm()

    await user.type(fields.current, fields.values.current)
    await user.type(fields.next, fields.values.next)
    await user.type(fields.confirm, fields.values.confirm)
    await user.click(screen.getByText('firstLogin.submit'))
    expect(await screen.findByText('Rotation failed')).toBeInTheDocument()
    unmount()

    mockMutation.mockRejectedValueOnce(new Error('socket closed'))
    render(<FirstLogin />)
    fields = fillForm()
    await user.type(fields.current, fields.values.current)
    await user.type(fields.next, fields.values.next)
    await user.type(fields.confirm, fields.values.confirm)
    await user.click(screen.getByText('firstLogin.submit'))
    expect(await screen.findByText('firstLogin.genericError')).toBeInTheDocument()
  })

  it('signs out from the rotation page', async () => {
    const user = userEvent.setup()
    render(<FirstLogin />)

    await user.click(screen.getByText('firstLogin.signOut'))
    expect(mockLogout).toHaveBeenCalled()
  })

  it('resumes the dashboard when no safe return route is supplied', async () => {
    mockLocationState = null
    mockMutation.mockResolvedValue({ securityState: {} })
    const user = userEvent.setup()
    render(<FirstLogin />)
    const fields = fillForm()

    await user.type(fields.current, fields.values.current)
    await user.type(fields.next, fields.values.next)
    await user.type(fields.confirm, fields.values.confirm)
    await user.click(screen.getByText('firstLogin.submit'))

    await vi.waitFor(() => expect(mockNavigate).toHaveBeenCalledWith('/dashboard', { replace: true }))
  })

  it('never returns a rotation page to itself', async () => {
    mockLocationState = { from: '/first-login' }
    mockMutation.mockResolvedValue({ securityState: {} })
    const user = userEvent.setup()
    render(<FirstLogin />)
    const fields = fillForm()

    await user.type(fields.current, fields.values.current)
    await user.type(fields.next, fields.values.next)
    await user.type(fields.confirm, fields.values.confirm)
    await user.click(screen.getByText('firstLogin.submit'))

    await vi.waitFor(() => expect(mockNavigate).toHaveBeenCalledWith('/dashboard', { replace: true }))
  })
})

describe('FirstLoginRoute guard', () => {
  it('shows the loading screen while the session resolves', () => {
    mockLoading = true
    render(<FirstLoginRoute><div>form</div></FirstLoginRoute>)
    expect(screen.getByText('common.loading')).toBeInTheDocument()
    expect(screen.queryByText('form')).not.toBeInTheDocument()
  })
  it('redirects unauthenticated visitors to sign-in', () => {
    mockUser = null
    render(<FirstLoginRoute><div>form</div></FirstLoginRoute>)
    expect(screen.getByTestId('navigate')).toHaveAttribute('data-to', '/login')
  })

  it('allows a rotation-required session', () => {
    render(<FirstLoginRoute><div>form</div></FirstLoginRoute>)
    expect(screen.getByText('form')).toBeInTheDocument()
  })

  it('redirects an active session away to the requested route', () => {
    mockUser = { username: 'active', mustChangePassword: false }
    render(<FirstLoginRoute><div>form</div></FirstLoginRoute>)
    expect(screen.getByTestId('navigate')).toHaveAttribute('data-to', '/members?page=2')
    expect(screen.queryByText('form')).not.toBeInTheDocument()
  })
})
