import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return { ...actual, useNavigate: () => vi.fn(), useParams: () => ({ id: '1' }), useSearchParams: () => [new URLSearchParams(), vi.fn()] }
})
vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn() } }))
vi.mock('../shared/utils/swal', () => ({ showSuccessToast: vi.fn(), showErrorToast: vi.fn(), showConfirm: vi.fn().mockResolvedValue(true) }))
vi.mock('../services/api', async () => { const actual = await vi.importActual<any>('../services/api'); return { ...actual, auditApi: { listEvents: vi.fn().mockResolvedValue({ data: [] }) } } })

const mockAuthUser: any = { username: 'limited', permissions: [], churchId: '1', roles: ['CHURCH_ADMIN'] }
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({ user: mockAuthUser, loading: false, hasPermission: (req: any) => {
    const reqs = Array.isArray(req) ? req : [req]
    const perms = new Set((mockAuthUser.permissions||[]).map((p:string)=>String(p).toUpperCase()))
    return reqs.every((r:string)=>perms.has(String(r).toUpperCase()))
  }, refreshPermissions: vi.fn(), login: vi.fn(), logout: vi.fn() }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))

vi.mock('../hooks/useRoles', () => ({ useRolesList: vi.fn(() => ({ data: [], isLoading: false, error: null })), useUpdateRole: () => ({ mutateAsync: vi.fn(), isPending: false }), useDeleteRole: () => ({ mutateAsync: vi.fn(), isPending: false }) }))
vi.mock('../hooks/useAuth', () => ({ useUsers: () => ({ data: [], isLoading: false, error: null }), useRegister: () => ({ mutateAsync: vi.fn(), isPending: false }), useAssignRole: () => ({ mutateAsync: vi.fn(), isPending: false }), useRevokeRole: () => ({ mutateAsync: vi.fn(), isPending: false }), useSetUserStatus: () => ({ mutateAsync: vi.fn(), isPending: false }) }))
vi.mock('../hooks/useSecurityState', () => ({ useResetUserCredential: () => ({ mutateAsync: vi.fn(), isPending: false }) }))
vi.mock('../hooks/useConfig', () => ({ useConfig: () => ({ data: {}, isLoading: false }), useUpdateConfig: () => ({ mutate: vi.fn(), mutateAsync: vi.fn(), isPending: false }), useSystemConfigurations: () => ({ data: [], isLoading: false, error: null }), useUpsertSystemConfiguration: () => ({ mutateAsync: vi.fn(), isPending: false }) }))

import Settings from './Settings'
import { useRolesList } from '../hooks/useRoles'

const NO_ROLES_MESSAGE = "You don't have permission to view roles."

beforeEach(() => {
  vi.clearAllMocks()
  mockAuthUser.permissions = []
})

describe('Settings governance authorization', () => {
  it('hides every tab and panel when unauthorized', () => {
    render(<Settings />)
    expect(screen.queryByText('Audit Logs')).not.toBeInTheDocument()
    expect(screen.queryByText('settings.systemConfig')).not.toBeInTheDocument()
    expect(screen.queryByText('settings.roles')).not.toBeInTheDocument()
    expect(screen.queryByText(NO_ROLES_MESSAGE)).not.toBeInTheDocument()
  })

  it('shows the config tab for a SETTINGS:READ holder (positive control)', () => {
    mockAuthUser.permissions = ['SETTINGS:READ']
    render(<Settings />)
    expect(screen.getByText('settings.systemConfig')).toBeInTheDocument()
  })

  it('shows audit tab for an AUDIT:READ holder without settings roles', async () => {
    mockAuthUser.permissions = ['AUDIT:READ']
    render(<Settings />)
    expect(screen.getByText('Audit Logs')).toBeInTheDocument()
  })
})

describe('Settings roles authority alignment', () => {
  it('enables the roles list for a ROLES:VIEW-only holder', async () => {
    mockAuthUser.permissions = ['ROLES:VIEW']
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.roles'))
    expect(useRolesList).toHaveBeenLastCalledWith({ enabled: true })
    expect(screen.queryByText(NO_ROLES_MESSAGE)).not.toBeInTheDocument()
  })

  it('keeps the roles list disabled for a ROLES:READ-only holder', async () => {
    mockAuthUser.permissions = ['ROLES:READ']
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.roles'))
    expect(useRolesList).toHaveBeenLastCalledWith({ enabled: false })
    expect(screen.getByText(NO_ROLES_MESSAGE)).toBeInTheDocument()
  })

  it('disables the users-panel roles read without ROLES:VIEW', async () => {
    mockAuthUser.permissions = ['USERS:READ']
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(useRolesList).toHaveBeenLastCalledWith({ enabled: false })
  })

  it('enables the users-panel roles read with ROLES:VIEW', async () => {
    mockAuthUser.permissions = ['USERS:READ', 'ROLES:VIEW']
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(useRolesList).toHaveBeenLastCalledWith({ enabled: true })
  })
})
