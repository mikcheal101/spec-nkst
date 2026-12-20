import { render, screen, fireEvent, waitFor } from '@testing-library/react'
import { showSuccessToast, showErrorToast } from '../shared/utils/swal'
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

const { mockUserPerms, mockAuthUser } = vi.hoisted(() => ({
  mockUserPerms: ['can_read_members', 'can_update_members', 'can_create_members', 'can_delete_members', 'can_read_church', 'can_update_church', 'can_read_pastor', 'can_read_elders', 'can_read_deacons', 'can_update_deacons', 'can_delete_deacons', 'can_read_settings', 'can_read_roles', 'can_view_roles', 'can_update_roles', 'can_delete_roles', 'can_read_users', 'can_update_users', 'can_read_config', 'can_update_config'],
  mockAuthUser: { username: 'admin', permissions: [] as string[], churchId: '1', roles: ['ADMIN'] } as any,
}))

vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({
    user: mockAuthUser,
    login: vi.fn(),
    logout: vi.fn(),
    loading: false,
    refreshPermissions: vi.fn(),
    hasPermission: (req: any) => {
      const reqs = Array.isArray(req) ? req : [req]
      const perms: string[] = (mockAuthUser.permissions || []).map((p: string) => String(p).toUpperCase())
      const legacy: Record<string,string> = {
        CAN_READ_USERS:'USERS:READ',CAN_UPDATE_USERS:'USERS:UPDATE',CAN_MANAGE_USERS:'USERS:UPDATE',CAN_VIEW_USERS:'USERS:VIEW',
        CAN_READ_ROLES:'ROLES:READ',CAN_UPDATE_ROLES:'ROLES:UPDATE',CAN_DELETE_ROLES:'ROLES:DELETE',CAN_VIEW_ROLES:'ROLES:VIEW',
        CAN_READ_SETTINGS:'SETTINGS:READ',CAN_UPDATE_SETTINGS:'SETTINGS:UPDATE',CAN_VIEW_SETTINGS:'SETTINGS:VIEW',CAN_MANAGE_SETTINGS:'SETTINGS:UPDATE',
        CAN_READ_CONFIG:'CONFIG:READ',CAN_UPDATE_CONFIG:'CONFIG:UPDATE',CAN_MANAGE_CONFIG:'CONFIG:UPDATE',
        CAN_READ_MEMBERS:'MEMBERS:READ',CAN_UPDATE_MEMBERS:'MEMBERS:UPDATE',CAN_CREATE_MEMBERS:'MEMBERS:CREATE',CAN_DELETE_MEMBERS:'MEMBERS:DELETE',
        CAN_READ_CHURCH:'CHURCHES:READ',CAN_UPDATE_CHURCH:'CHURCHES:UPDATE',CAN_CREATE_CHURCH:'CHURCHES:CREATE',CAN_DELETE_CHURCH:'CHURCHES:DELETE',
      }
      const canon = new Set(perms.map(p => legacy[p] || p))
      if (perms.includes('CAN_MANAGE_USERS')) { ['USERS:READ','USERS:UPDATE','USERS:VIEW','ROLES:READ'].forEach(x=>canon.add(x)) }
      // If test gave broad admin-like perms, be permissive for UI gating checks
      if (perms.includes('CAN_READ_SETTINGS') || perms.includes('CAN_UPDATE_SETTINGS')) { ['SETTINGS:READ','SETTINGS:VIEW','SETTINGS:UPDATE','CONFIG:READ','CONFIG:UPDATE'].forEach(x=>canon.add(x)) }
      if (perms.includes('CAN_READ_USERS') || perms.includes('CAN_UPDATE_USERS')) { ['USERS:READ','USERS:VIEW','USERS:UPDATE'].forEach(x=>canon.add(x)) }
      if (perms.includes('CAN_READ_ROLES')) { ['ROLES:READ'].forEach(x=>canon.add(x)) }
      return reqs.every((r: string) => canon.has(String(r).toUpperCase()))
    },
  }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))
vi.mock('../services/api', async () => { const actual = await vi.importActual<any>('../services/api'); return { ...actual, auditApi: { listEvents: vi.fn().mockResolvedValue({ data: [] }) } } })
vi.mock('../shared/utils/swal', () => ({
  showSuccessToast: vi.fn(),
  showErrorToast: vi.fn(),
  showConfirm: vi.fn().mockResolvedValue(true),
}))

const mockMutateAsync = vi.fn().mockResolvedValue(undefined)
const mockMutate = vi.fn().mockResolvedValue(undefined)
vi.mock('../hooks/useRoles', () => ({
  useRolesList: vi.fn(),
  useUpdateRole: vi.fn(),
  useDeleteRole: vi.fn(),
}))
vi.mock('../hooks/useAuth', () => ({
  useUsers: vi.fn(),
  useRegister: vi.fn(),
  useAssignRole: vi.fn(),
  useRevokeRole: vi.fn(),
  useSetUserStatus: vi.fn(),
}))
vi.mock('../hooks/useSecurityState', () => ({
  useResetUserCredential: vi.fn(() => ({ mutateAsync: vi.fn(), isPending: false })),
}))
vi.mock('../hooks/useConfig', () => ({
  useConfig: vi.fn(),
  useUpdateConfig: vi.fn(),
  useSystemConfigurations: vi.fn(),
  useUpsertSystemConfiguration: vi.fn(),
}))

import Settings from './Settings'
import UsersPanel from './settings/UsersPanel'
import RolesPanel from './settings/RolesPanel'
import { useRolesList, useUpdateRole, useDeleteRole } from '../hooks/useRoles'
import { useUsers, useRegister, useAssignRole, useRevokeRole, useSetUserStatus } from '../hooks/useAuth'
import { useConfig, useUpdateConfig, useSystemConfigurations, useUpsertSystemConfiguration } from '../hooks/useConfig'

const defaultRoles = [
  { id: 1, name: 'ADMIN', description: 'Administrator', permissions: ['CAN_READ_MEMBERS', 'CAN_UPDATE_MEMBERS'] },
  { id: 2, name: 'PASTOR', description: 'Church Pastor', permissions: ['CAN_READ_MEMBERS'] },
]

beforeEach(() => {
  vi.clearAllMocks()
  mockMutateAsync.mockReset().mockResolvedValue(undefined)
  mockMutate.mockReset().mockResolvedValue(undefined)
  mockUserPerms.length = 0
  mockUserPerms.push('can_read_members', 'can_update_members', 'can_create_members', 'can_delete_members', 'can_read_church', 'can_update_church', 'can_read_pastor', 'can_read_elders', 'can_read_deacons', 'can_update_deacons', 'can_delete_deacons', 'can_read_settings', 'can_read_roles', 'can_view_roles', 'can_update_roles', 'can_delete_roles', 'can_read_users', 'can_update_users', 'can_read_config', 'can_update_config')
  mockAuthUser.username = 'admin'
  mockAuthUser.permissions = [...mockUserPerms]
  mockAuthUser.churchId = '1'
  mockAuthUser.roles = ['ADMIN']
  vi.mocked(useRolesList).mockReturnValue({ data: defaultRoles, isLoading: false, error: null } as any)
  vi.mocked(useUpdateRole).mockReturnValue({ mutateAsync: mockMutateAsync, isPending: false } as any)
  vi.mocked(useDeleteRole).mockReturnValue({ mutateAsync: mockMutateAsync, isPending: false } as any)
  vi.mocked(useUsers).mockReturnValue({ data: [{ id: 'u1', username: 'admin', roles: ['ADMIN'], status: 'active', permissions: ['CAN_READ_MEMBERS'], churchId: '1' }], isLoading: false, error: null } as any)
  vi.mocked(useRegister).mockReturnValue({ mutateAsync: mockMutateAsync, isPending: false } as any)
  vi.mocked(useAssignRole).mockReturnValue({ mutateAsync: mockMutateAsync, isPending: false } as any)
  vi.mocked(useRevokeRole).mockReturnValue({ mutateAsync: mockMutateAsync, isPending: false } as any)
  vi.mocked(useSetUserStatus).mockReturnValue({ mutateAsync: mockMutateAsync, isPending: false } as any)
  vi.mocked(useConfig).mockReturnValue({ data: { churchName: 'Test Church', churchAddress: '123 St', defaultCurrency: 'NGN' }, isLoading: false } as any)
  vi.mocked(useUpdateConfig).mockReturnValue({ mutate: mockMutate, mutateAsync: mockMutateAsync, isPending: false } as any)
  vi.mocked(useSystemConfigurations).mockReturnValue({ data: [], isLoading: false, error: null } as any)
  vi.mocked(useUpsertSystemConfiguration).mockReturnValue({ mutateAsync: mockMutateAsync, isPending: false } as any)
})

async function openUsersPanel() {
  const user = userEvent.setup()
  render(<Settings />)
  await user.click(screen.getByText('settings.manageUsers'))
  return user
}

    async function openStepUpDialog() {
      vi.mocked(useUsers).mockReturnValue({
        data: [{ id: 'u9', username: 'boss', roles: ['SUPER_ADMIN'], status: 'ACTIVE', permissions: [], churchId: '1' }],
        isLoading: false, error: null,
      } as any)
      const statusMutate = vi.fn().mockResolvedValue(undefined)
      vi.mocked(useSetUserStatus).mockReturnValue({ mutateAsync: statusMutate, isPending: false } as any)
      const { authApi } = await import('../services/api')
      const stepUpSpy = vi.spyOn(authApi, 'stepUp').mockResolvedValue({ data: { stepUpToken: 'tok' }, error: null } as any)
      const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(true)
      const user = userEvent.setup()
      render(<Settings />)
      await user.click(screen.getByText('settings.manageUsers'))
      await user.click(screen.getByRole('button', { name: 'Disable' }))
      return { user, statusMutate, confirmSpy, stepUpSpy }
    }

describe('Settings.access-gates 1', () => {
  it('shows audit tab for authorized users', async () => {
    mockAuthUser.permissions = [...mockUserPerms, 'AUDIT:READ']
    render(<Settings />)
    expect(screen.getByText('Audit Logs')).toBeInTheDocument()
  })

    it('queues step-up instead of mutating for protected targets', async () => {
      const { statusMutate, confirmSpy, stepUpSpy } = await openStepUpDialog()
      try {
        // Protected SUPER_ADMIN target queues step-up instead of mutating directly.
        expect(statusMutate).not.toHaveBeenCalled()
        expect(screen.getByText('Step-up Confirmation')).toBeInTheDocument()
      } finally {
        confirmSpy.mockRestore()
        stepUpSpy.mockRestore()
      }
    })
})

describe('Settings.access-gates 2', () => {
    it('re-checks the gate on confirm and never calls the mutation when revoked', async () => {
      const { user, statusMutate, confirmSpy, stepUpSpy } = await openStepUpDialog()
      try {
        // Permissions are revoked before the step-up confirm completes.
        mockAuthUser.permissions = ['CAN_UPDATE_SETTINGS']
        const passwordInput = document.querySelector('#settings-step-up-password') as HTMLInputElement
        await user.type(passwordInput, 'correct-horse')
        await user.click(screen.getByRole('button', { name: 'Confirm' }))
        await waitFor(() => expect(showErrorToast).toHaveBeenCalledWith('Not authorized'))
        expect(statusMutate).not.toHaveBeenCalled()
      } finally {
        confirmSpy.mockRestore()
        stepUpSpy.mockRestore()
      }
    })

  it('SETTINGS-only user sees Add unavailable', async () => {
    mockAuthUser.permissions = ['CAN_UPDATE_SETTINGS']
    await openUsersPanel()
    expect(screen.getByText(/churchUsers\.title/)).toBeInTheDocument()
    expect(screen.queryByText('settings.addUser')).not.toBeInTheDocument()
  })

  it('ROLES-only user cannot reach the users tab: GET /users does not accept ROLES:*', () => {
    mockAuthUser.permissions = ['CAN_UPDATE_ROLES']
    render(<Settings />)
    expect(screen.queryByText('settings.manageUsers')).not.toBeInTheDocument()
    expect(useUsers).not.toHaveBeenCalled()
  })

  it('never fetches or renders users without a GET /users authority', () => {
    // Cached ['users'] rows outlive a revocation; the panel must consume them
    // only while the same authority set the backend checks is still held.
    mockAuthUser.permissions = []
    vi.mocked(useUsers).mockReturnValue({
      data: [{ id: 'u1', username: 'cached-user', roles: [], status: 'ACTIVE', permissions: [], churchId: '1' }],
      isLoading: false, error: null,
    } as any)
    render(<UsersPanel />)
    expect(useUsers).toHaveBeenCalledWith({ enabled: false })
    expect(screen.queryByText('cached-user')).not.toBeInTheDocument()
  })
})

describe('Settings.access-gates 3', () => {
  it('USERS-only submit with a picked role does not call assignRoleMut', async () => {
    mockAuthUser.permissions = ['MEMBERS:READ', 'CAN_UPDATE_USERS']
    const registerMutate = vi.fn().mockResolvedValue({ id: 'new-id', username: 'newuser' })
    const assignMutate = vi.fn().mockResolvedValue(undefined)
    vi.mocked(useRegister).mockReturnValue({ mutateAsync: registerMutate, isPending: false } as any)
    vi.mocked(useAssignRole).mockReturnValue({ mutateAsync: assignMutate, isPending: false } as any)
    const user = await openUsersPanel()
    await user.click(screen.getByText('settings.addUser'))
    const usernameInput = document.querySelector('#settings-new-username') as HTMLInputElement
    await user.type(usernameInput, 'newuser')
    const roleSelect = document.querySelector('#settings-new-role') as HTMLSelectElement
    fireEvent.change(roleSelect, { target: { value: 'PASTOR' } })
    await user.click(screen.getByText('Save'))
    await waitFor(() => expect(registerMutate).toHaveBeenCalled())
    await waitFor(() => expect(showSuccessToast).toHaveBeenCalledWith('User created'))
    expect(assignMutate).not.toHaveBeenCalled()
  })

  it('USERS-only user sees the Add-dialog role picker disabled', async () => {
    mockAuthUser.permissions = ['MEMBERS:READ', 'CAN_UPDATE_USERS']
    const user = await openUsersPanel()
    await user.click(screen.getByText('settings.addUser'))
    expect(document.querySelector('#settings-new-role')).toBeDisabled()
  })
})

describe('Settings.access-gates 4', () => {
  it('assign select is disabled without assign authority, so no mutation can fire', async () => {
    mockAuthUser.permissions = ['MEMBERS:READ', 'CAN_UPDATE_USERS']
    const assignMutate = vi.fn().mockResolvedValue(undefined)
    vi.mocked(useAssignRole).mockReturnValue({ mutateAsync: assignMutate, isPending: false } as any)
    await openUsersPanel()
    const select = screen.getByLabelText(/assign role to admin/i) as HTMLSelectElement
    expect(select).toBeDisabled()
    fireEvent.change(select, { target: { value: 'PASTOR' } })
    expect(assignMutate).not.toHaveBeenCalled()
  })

  it('hides the audit tab from SETTINGS:READ-only users and never calls auditApi.listEvents', async () => {
    const { auditApi } = await import('../services/api')
    mockAuthUser.permissions = ['CAN_READ_SETTINGS']
    render(<Settings />)
    expect(screen.queryByText('Audit Logs')).not.toBeInTheDocument()
    expect(auditApi.listEvents).not.toHaveBeenCalled()
  })

  it('lands an AUDIT-only user on the audit tab without mounting the roles panel', async () => {
    const { auditApi } = await import('../services/api')
    mockAuthUser.permissions = ['AUDIT:READ']
    render(<Settings />)
    expect(screen.getByText('Audit Logs')).toHaveAttribute('aria-current', 'true')
    await waitFor(() => expect(auditApi.listEvents).toHaveBeenCalled())
    expect(useRolesList).not.toHaveBeenCalled()
  })

  it('hides the Roles tab from an AUDIT-only principal and never reads roles', async () => {
    mockAuthUser.permissions = ['AUDIT:READ']
    const user = userEvent.setup()
    render(<Settings />)
    const rolesTab = screen.queryByText('settings.roles')
    if (rolesTab) await user.click(rolesTab)
    expect(rolesTab).not.toBeInTheDocument()
    expect(useRolesList).not.toHaveBeenCalled()
    expect(screen.queryByText('ADMIN')).not.toBeInTheDocument()
  })

  it('does not mount the roles tab for ROLES:UPDATE-only: GET /roles needs ROLES:VIEW', () => {
    mockAuthUser.permissions = ['ROLES:UPDATE']
    render(<Settings />)
    expect(screen.queryByText('settings.roles')).not.toBeInTheDocument()
    expect(useRolesList).not.toHaveBeenCalled()
  })

  it('RolesPanel still denies the list without ROLES:VIEW when mounted directly', () => {
    mockAuthUser.permissions = ['ROLES:UPDATE']
    render(<RolesPanel />)
    expect(useRolesList).toHaveBeenCalledWith({ enabled: false })
    expect(screen.getByText("You don't have permission to view roles.")).toBeInTheDocument()
  })

  it('leaves the Roles tab when a permission refresh revokes roles', () => {
    const { rerender } = render(<Settings />)
    expect(screen.getByText('settings.roles')).toHaveAttribute('aria-current', 'true')
    vi.mocked(useRolesList).mockClear()
    mockAuthUser.permissions = ['AUDIT:READ']
    rerender(<Settings />)
    expect(screen.queryByText('settings.roles')).not.toBeInTheDocument()
    expect(screen.getByText('Audit Logs')).toHaveAttribute('aria-current', 'true')
    expect(useRolesList).not.toHaveBeenCalled()
  })
})
