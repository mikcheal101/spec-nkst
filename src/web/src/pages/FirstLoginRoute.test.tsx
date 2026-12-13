import { render, screen } from '@testing-library/react'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))

let mockLocationState: unknown = { from: '/members?page=2' }
vi.mock('react-router-dom', () => ({
  useNavigate: () => vi.fn(),
  useLocation: () => ({ pathname: '/first-login', search: '', state: mockLocationState }),
  Navigate: (props: any) => <div data-testid="navigate" data-to={props.to} data-replace={String(props.replace)} />,
}))

let mockUser: any = { username: 'temporary-user', mustChangePassword: true }
let mockLoading = false
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({
    user: mockUser,
    loading: mockLoading,
    login: vi.fn(),
    logout: vi.fn(),
    hasPermission: () => false,
    refreshPermissions: vi.fn(),
  }),
}))

import { FirstLoginRoute } from './FirstLoginRoute'

beforeEach(() => {
  vi.clearAllMocks()
  mockLocationState = { from: '/members?page=2' }
  mockUser = { username: 'temporary-user', mustChangePassword: true }
  mockLoading = false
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
