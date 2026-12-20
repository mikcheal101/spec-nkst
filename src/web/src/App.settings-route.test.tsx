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
import { SETTINGS_TAB_PERMISSIONS } from './pages/settings/settingsAccess'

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
    mockUser = { username: 'member', permissions: ['MEMBERS:READ'], roles: ['ADMIN'], churchId: '1' }
    renderAt('/settings')
    expect(screen.queryByTestId('settings-page')).not.toBeInTheDocument()
    expect(screen.getByTestId('dashboard')).toBeInTheDocument()
  })

  // One authority model: every authority that can mount a tab must also pass
  // the route gate, otherwise the tab is unreachable for its own principal.
  const TAB_AUTHORITIES = [...new Set(Object.values(SETTINGS_TAB_PERMISSIONS).flat())]
  it.each(TAB_AUTHORITIES)('admits the tab authority %s', (permission) => {
    mockUser = { username: 'authority', permissions: [permission], roles: ['ADMIN'], churchId: '1' }
    renderAt('/settings')
    expect(screen.getByTestId('settings-page')).toBeInTheDocument()
    expect(screen.queryByTestId('dashboard')).not.toBeInTheDocument()
  })
})
