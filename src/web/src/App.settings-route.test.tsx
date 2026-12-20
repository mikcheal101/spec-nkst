import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'

// Route-level proof for /settings using the real PermissionRoute and the real
// App route table: an AUDIT:READ-only principal (the audit view's least
// privilege) must reach the page, and a principal with neither SETTINGS:READ
// nor AUDIT:READ must still be redirected to /dashboard.

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
}))

let mockUser: any = null

vi.mock('./context/AuthContext', () => ({
  useAuth: () => ({ user: mockUser, loading: false }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))
vi.mock('react-hot-toast', () => ({ default: { error: vi.fn(), success: vi.fn() } }))
vi.mock('./pages/Dashboard', () => ({ default: () => <div data-testid="dashboard" /> }))
vi.mock('./pages/Settings', () => ({ default: () => <div data-testid="settings-page" /> }))
vi.mock('./pages/Login', () => ({ default: () => <div data-testid="login" /> }))
vi.mock('./pages/FirstLogin', () => ({
  default: () => <div />,
  FirstLoginRoute: ({ children }: any) => <>{children}</>,
}))
vi.mock('./pages/Onboarding', () => ({
  default: () => <div />,
  OnboardingRoute: ({ children }: any) => <>{children}</>,
}))
vi.mock('./components/Layout', () => ({ default: ({ children }: any) => <div>{children}</div> }))
vi.mock('./components/SecurityGate', () => ({ default: ({ children }: any) => <>{children}</> }))
vi.mock('./components/TierGate', () => ({ default: ({ children }: any) => <>{children}</> }))
vi.mock('./components/TierSessionBootstrapper', () => ({ default: () => null }))
vi.mock('./shared/components/LanguageSwitcher', () => ({ default: () => null }))

import App from './App'

function renderAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  )
}

beforeEach(() => {
  mockUser = null
})

describe('App /settings route guard', () => {
  it('admits an AUDIT:READ-only principal', () => {
    mockUser = { username: 'auditor', permissions: ['AUDIT:READ'], roles: ['ADMIN'], churchId: '1' }
    renderAt('/settings')
    expect(screen.getByTestId('settings-page')).toBeInTheDocument()
    expect(screen.queryByTestId('dashboard')).not.toBeInTheDocument()
  })

  it('admits the backend legacy alias CAN_READ_AUDIT', () => {
    mockUser = { username: 'auditor', permissions: ['CAN_READ_AUDIT'], roles: ['ADMIN'], churchId: '1' }
    renderAt('/settings')
    expect(screen.getByTestId('settings-page')).toBeInTheDocument()
  })

  it('keeps admitting SETTINGS readers', () => {
    mockUser = { username: 'admin', permissions: ['can_read_settings'], roles: ['ADMIN'], churchId: '1' }
    renderAt('/settings')
    expect(screen.getByTestId('settings-page')).toBeInTheDocument()
  })

  it('still redirects a principal with no settings authority', () => {
    mockUser = { username: 'member', permissions: ['PROJECTS:READ'], roles: ['ADMIN'], churchId: '1' }
    renderAt('/settings')
    expect(screen.queryByTestId('settings-page')).not.toBeInTheDocument()
    expect(screen.getByTestId('dashboard')).toBeInTheDocument()
  })

  // Explicit expectations, independent of settingsAccess.ts: each entry is the
  // authority a backend endpoint accepts (or one it does not) and whether
  // /settings must admit it. A wrong group in settingsAccess fails here.
  const ROUTE_CASES: Array<[permission: string, admitted: boolean]> = [
    // GET /roles: hasAuthority('can_view_roles') -> ROLES:VIEW after normalize.
    ['ROLES:VIEW', true],
    ['CAN_VIEW_ROLES', true],
    ['ROLES:READ', false],
    ['ROLES:UPDATE', false],
    ['ROLES:DELETE', false],
    // GET /users: MEMBERS:READ, MEMBERS:VIEW, can_view_members,
    // SETTINGS:READ, can_read_settings.
    ['MEMBERS:READ', true],
    ['MEMBERS:VIEW', true],
    ['CAN_VIEW_MEMBERS', true],
    ['SETTINGS:READ', true],
    ['CAN_READ_SETTINGS', true],
    ['USERS:READ', false],
    ['USERS:UPDATE', false],
    // GET /system-configurations: SETTINGS:READ, can_read_settings,
    // SETTINGS:VIEW, can_view_settings. SETTINGS:UPDATE only authorizes PUT.
    ['SETTINGS:VIEW', true],
    ['CAN_VIEW_SETTINGS', true],
    ['SETTINGS:UPDATE', false],
    ['CONFIG:READ', false],
    ['CONFIG:UPDATE', false],
    // Audit view.
    ['AUDIT:READ', true],
    ['CAN_READ_AUDIT', true],
    // Unrelated authority.
    ['PROJECTS:READ', false],
  ]
  it.each(ROUTE_CASES)('route admission for %s is %s', (permission, admitted) => {
    mockUser = { username: 'authority', permissions: [permission], roles: ['ADMIN'], churchId: '1' }
    renderAt('/settings')
    if (admitted) {
      expect(screen.getByTestId('settings-page')).toBeInTheDocument()
      expect(screen.queryByTestId('dashboard')).not.toBeInTheDocument()
    } else {
      expect(screen.queryByTestId('settings-page')).not.toBeInTheDocument()
      expect(screen.getByTestId('dashboard')).toBeInTheDocument()
    }
  })
})
