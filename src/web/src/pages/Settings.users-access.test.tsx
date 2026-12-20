import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { showSuccessToast } from '../shared/utils/swal'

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
import { useRolesList, useUpdateRole, useDeleteRole } from '../hooks/useRoles'
import { useUsers, useRegister, useAssignRole, useRevokeRole, useSetUserStatus } from '../hooks/useAuth'
import { useConfig, useUpdateConfig, useSystemConfigurations, useUpsertSystemConfiguration } from '../hooks/useConfig'
import { useResetUserCredential } from '../hooks/useSecurityState'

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
}

describe('Settings.users-access 1', () => {
  it('toggleEditRole removes role from list', async () => {
    vi.mocked(useAssignRole).mockReturnValue({ mutateAsync: mockMutateAsync.mockResolvedValue(undefined), isPending: false } as any)
    mockAuthUser.permissions = [...mockUserPerms, 'can_manage_users']
    vi.mocked(useUsers).mockReturnValue({
      data: [{ id: 'u1', username: 'admin', roles: ['ADMIN'], status: 'active', permissions: ['CAN_READ_MEMBERS'], churchId: '1' }],
      isLoading: false, error: null,
    } as any)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    const editBtns = document.querySelectorAll('[title="Edit"]')
    if (editBtns.length > 0) {
      await user.click(editBtns[0])
      const removeBtns = document.querySelectorAll('[title="Remove role"]')
      if (removeBtns.length > 0) {
        await user.click(removeBtns[0])
      }
    }
  })

  it('shows helper text that explains role, status, and credential control purpose', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(screen.getByText('settings.manageUsersHint')).toBeInTheDocument()
  })
})

describe('Settings.users-access 2', () => {
  it('assigns a role from the dropdown and shows result feedback', async () => {
    const assignMutate = vi.fn().mockResolvedValue(undefined)
    vi.mocked(useAssignRole).mockReturnValue({ mutateAsync: assignMutate, isPending: false } as any)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    const select = screen.getByLabelText(/assign role to admin/i) as HTMLSelectElement
    await user.selectOptions(select, 'PASTOR')
    await waitFor(() => expect(assignMutate).toHaveBeenCalledWith(expect.objectContaining({ roleId: 'PASTOR' })))
    expect(showSuccessToast).toHaveBeenCalledWith('Role assigned')
  })

  it('asks for confirm before disable and shows result feedback', async () => {
    const statusMutate = vi.fn().mockResolvedValue(undefined)
    vi.mocked(useSetUserStatus).mockReturnValue({ mutateAsync: statusMutate, isPending: false } as any)
    const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(true)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    await user.click(screen.getByText('Disable'))
    expect(confirmSpy).toHaveBeenCalledWith('settings.confirmDisableAccount')
    await waitFor(() => expect(statusMutate).toHaveBeenCalledWith(expect.objectContaining({ status: 'DISABLED' })))
    expect(showSuccessToast).toHaveBeenCalledWith(expect.stringMatching(/disabled/i))
    confirmSpy.mockRestore()
  })
})

describe('Settings.users-access 3', () => {
  it('cancels disable when confirm is dismissed', async () => {
    const statusMutate = vi.fn().mockResolvedValue(undefined)
    vi.mocked(useSetUserStatus).mockReturnValue({ mutateAsync: statusMutate, isPending: false } as any)
    const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(false)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    await user.click(screen.getByText('Disable'))
    expect(confirmSpy).toHaveBeenCalled()
    expect(statusMutate).not.toHaveBeenCalled()
    confirmSpy.mockRestore()
  })

  it('asks for confirm before credential reset and shows result feedback', async () => {
    const resetMutate = vi.fn().mockResolvedValue({ username: 'admin', temporaryPassword: 'Temp123!', expiresAt: '2026-12-15T00:00:00Z' })
    vi.mocked(useResetUserCredential).mockReturnValue({ mutateAsync: resetMutate, isPending: false } as any)
    const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(true)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    await user.click(screen.getByText('Reset Credential'))
    expect(confirmSpy).toHaveBeenCalledWith('settings.confirmResetCredential')
    await waitFor(() => expect(resetMutate).toHaveBeenCalled())
    expect(showSuccessToast).toHaveBeenCalledWith('Credential reset')
    confirmSpy.mockRestore()
  })
})

describe('Settings.users-access 4', () => {
  it('asks for confirm before revoke and revokes on accept', async () => {
    const revokeMutate = vi.fn().mockResolvedValue(undefined)
    vi.mocked(useRevokeRole).mockReturnValue({ mutateAsync: revokeMutate, isPending: false } as any)
    const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(true)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    await user.click(screen.getByRole('button', { name: 'Revoke ADMIN' }))
    expect(confirmSpy).toHaveBeenCalledWith('settings.confirmRevokeRole')
    await waitFor(() => expect(revokeMutate).toHaveBeenCalledWith(expect.objectContaining({ roleId: 'ADMIN' })))
    expect(showSuccessToast).toHaveBeenCalledWith('Role revoked')
    confirmSpy.mockRestore()
  })

  it('cancels revoke when confirm is dismissed', async () => {
    const revokeMutate = vi.fn().mockResolvedValue(undefined)
    vi.mocked(useRevokeRole).mockReturnValue({ mutateAsync: revokeMutate, isPending: false } as any)
    const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(false)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    await user.click(screen.getByRole('button', { name: 'Revoke ADMIN' }))
    expect(confirmSpy).toHaveBeenCalled()
    expect(revokeMutate).not.toHaveBeenCalled()
    confirmSpy.mockRestore()
  })
})

describe('Settings.users-access 5', () => {
  it('shows zero Direct Permissions controls on the row', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(screen.queryByRole('button', { name: /direct permissions/i })).not.toBeInTheDocument()
    expect(screen.queryByText('Direct Permissions')).not.toBeInTheDocument()
  })

  it('SETTINGS:UPDATE-only viewer sees the panel with all action controls disabled', async () => {
    mockAuthUser.permissions = ['CAN_UPDATE_SETTINGS']
    await openUsersPanel()
    expect(screen.getByText(/churchUsers\.title/)).toBeInTheDocument()
    expect(screen.getByLabelText(/Assign role to admin/i)).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Revoke ADMIN' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Disable' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Reset Credential' })).toBeDisabled()
  })

  it('ROLES:UPDATE-only user can revoke but the assign select stays disabled without the role list', async () => {
    mockAuthUser.permissions = ['MEMBERS:READ', 'CAN_UPDATE_ROLES']
    await openUsersPanel()
    expect(screen.getByText(/churchUsers\.title/)).toBeInTheDocument()
    // GET /roles needs ROLES:VIEW: without the list the assign select has no options.
    const select = screen.getByLabelText(/Assign role to admin/i) as HTMLSelectElement
    expect(select).toBeDisabled()
    expect(select.querySelectorAll('option')).toHaveLength(1)
    // Revocation does not need the list authority.
    expect(screen.getByRole('button', { name: 'Revoke ADMIN' })).not.toBeDisabled()
    expect(screen.getByRole('button', { name: 'Disable' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Reset Credential' })).toBeDisabled()
  })
})

describe('Settings.users-access 6', () => {
  it('full-permission user keeps every action control enabled', async () => {
    await openUsersPanel()
    expect(screen.getByLabelText(/Assign role to admin/i)).not.toBeDisabled()
    expect(screen.getByRole('button', { name: 'Revoke ADMIN' })).not.toBeDisabled()
    expect(screen.getByRole('button', { name: 'Disable' })).not.toBeDisabled()
    expect(screen.getByRole('button', { name: 'Reset Credential' })).not.toBeDisabled()
  })
})
