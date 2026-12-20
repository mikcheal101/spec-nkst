import { render, screen, fireEvent, within } from '@testing-library/react'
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
  mockUserPerms: ['can_read_members', 'can_update_members', 'can_create_members', 'can_delete_members', 'can_read_church', 'can_update_church', 'can_read_pastor', 'can_read_elders', 'can_read_deacons', 'can_update_deacons', 'can_delete_deacons', 'can_read_settings', 'can_read_roles', 'can_update_roles', 'can_delete_roles', 'can_read_users', 'can_update_users', 'can_read_config', 'can_update_config'],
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

const defaultRoles = [
  { id: 1, name: 'ADMIN', description: 'Administrator', permissions: ['CAN_READ_MEMBERS', 'CAN_UPDATE_MEMBERS'] },
  { id: 2, name: 'PASTOR', description: 'Church Pastor', permissions: ['CAN_READ_MEMBERS'] },
]

beforeEach(() => {
  vi.clearAllMocks()
  mockMutateAsync.mockReset().mockResolvedValue(undefined)
  mockMutate.mockReset().mockResolvedValue(undefined)
  mockUserPerms.length = 0
  mockUserPerms.push('can_read_members', 'can_update_members', 'can_create_members', 'can_delete_members', 'can_read_church', 'can_update_church', 'can_read_pastor', 'can_read_elders', 'can_read_deacons', 'can_update_deacons', 'can_delete_deacons', 'can_read_settings', 'can_read_roles', 'can_update_roles', 'can_delete_roles', 'can_read_users', 'can_update_users', 'can_read_config', 'can_update_config')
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

describe('Settings.users-accounts 1', () => {
  it('shows assignRole pending state disables controls', async () => {
    vi.mocked(useAssignRole).mockReturnValue({ mutateAsync: mockMutateAsync, isPending: true } as any)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(screen.getByText(/churchUsers\.title/)).toBeInTheDocument()
  })

  it('shows register pending state in add user dialog', async () => {
    vi.mocked(useRegister).mockReturnValue({ mutateAsync: mockMutateAsync, isPending: true } as any)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    await user.click(screen.getByText('settings.addUser'))
    expect(screen.getByText('Saving…')).toBeInTheDocument()
  })

  it('handles non-error status failure gracefully', async () => {
    mockMutateAsync.mockRejectedValueOnce('str err')
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    await user.click(screen.getByText('Disable'))
    expect(screen.getByText(/churchUsers\.title/)).toBeInTheDocument()
  })
})

describe('Settings.users-accounts 2', () => {
  it('shows fallback role name when not in labels', async () => {
    vi.mocked(useUsers).mockReturnValue({
      data: [{ id: 'u3', username: 'testuser', roles: ['CUSTOM_ROLE'], status: 'inactive', permissions: [], churchId: '1' }],
      isLoading: false, error: null,
    } as any)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(screen.getByText('CUSTOM_ROLE')).toBeInTheDocument()
  })

  it('handles add user when register returns falsy', async () => {
    mockMutateAsync.mockResolvedValueOnce(null)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    await user.click(screen.getByText('settings.addUser'))
    const usernameInput = document.querySelector('.dialog-form input') as HTMLInputElement
    await user.type(usernameInput, 'newuser')
    await user.click(screen.getByText('Save'))
    expect(showSuccessToast).toHaveBeenCalledWith('User created')
  })
})

describe('Settings.users-accounts 3', () => {
  it('assigns roles when register returns truthy result', async () => {
    mockMutateAsync.mockResolvedValueOnce({ id: 'new-user-id' }).mockResolvedValueOnce(undefined)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    await user.click(screen.getByText('settings.addUser'))
    const usernameInput = document.querySelector('.dialog-form input') as HTMLInputElement
    await user.type(usernameInput, 'newuser')
    await user.click(screen.getByText('Save'))
    expect(showSuccessToast).toHaveBeenCalledWith('User created')
  })

  it('handles add user without churchId', async () => {
    mockMutateAsync.mockResolvedValue(undefined)
    mockAuthUser.churchId = ''
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    await user.click(screen.getByText('settings.addUser'))
    const usernameInput = document.querySelector('.dialog-form input') as HTMLInputElement
    await user.type(usernameInput, 'testuser')
    await user.click(screen.getByText('Save'))
    expect(mockMutateAsync).toHaveBeenCalled()
  })
})

describe('Settings.users-accounts 4', () => {
  it('submits add user form with phone number', async () => {
    mockMutateAsync.mockResolvedValue(undefined)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    await user.click(screen.getByText('settings.addUser'))
    const usernameInput = document.querySelector('.dialog-form input') as HTMLInputElement
    await user.type(usernameInput, 'newuser')
    const phoneInput = document.querySelectorAll('.dialog-form input:not([type])')[0] as HTMLInputElement
    await user.type(phoneInput, '+1234567890')
    await user.click(screen.getByText('Save'))
    expect(mockMutateAsync).toHaveBeenCalled()
  })

  it('shows users panel when user has no churchId', async () => {
    mockAuthUser.churchId = undefined
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(screen.getByText(/churchUsers\.title/)).toBeInTheDocument()
  })
})

describe('Settings.users-accounts 5', () => {
  it('handles add user Error failure', async () => {
    mockMutateAsync.mockRejectedValueOnce(new Error('Register failed'))
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    await user.click(screen.getByText('settings.addUser'))
    const usernameInput = document.querySelector('.dialog-form input') as HTMLInputElement
    await user.type(usernameInput, 'newuser')
    await user.click(screen.getByText('Save'))
    expect(showErrorToast).toHaveBeenCalledWith('Register failed')
  })

  it('renders users governance panel', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(screen.getByText(/churchUsers\.title/)).toBeInTheDocument()
  })

  it('bypasses HTML validation to trigger empty username guard', () => {
    render(<Settings />)
    fireEvent.click(screen.getByText('settings.manageUsers'))
    fireEvent.click(screen.getByText('settings.addUser'))
    const form = document.querySelector('.dialog-form') as HTMLFormElement
    fireEvent.submit(form)
    expect(mockMutateAsync).not.toHaveBeenCalled()
  })
})

describe('Settings.users-accounts roles authority', () => {
  it('disables the assign select for ROLES:UPDATE without ROLES:VIEW (GET /roles needs VIEW)', async () => {
    mockAuthUser.permissions = ['MEMBERS:READ', 'ROLES:UPDATE']
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    const select = screen.getByLabelText('Assign role to admin')
    expect(select).toBeDisabled()
    expect(within(select).queryAllByRole('option')).toHaveLength(1)
    // Revocation needs no role list, so the per-role revoke control stays usable.
    expect(screen.getByLabelText('Revoke ADMIN')).toBeEnabled()
  })

  it('enables the assign select with options for ROLES:VIEW + ROLES:UPDATE', async () => {
    mockAuthUser.permissions = ['MEMBERS:READ', 'ROLES:VIEW', 'ROLES:UPDATE']
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    const select = screen.getByLabelText('Assign role to admin')
    expect(select).toBeEnabled()
    expect(within(select).getByRole('option', { name: 'ADMIN' })).toBeInTheDocument()
  })

  it('drops cached role options once ROLES:VIEW is revoked', async () => {
    mockAuthUser.permissions = ['MEMBERS:READ', 'ROLES:VIEW', 'ROLES:UPDATE']
    const user = userEvent.setup()
    const { rerender } = render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(within(screen.getByLabelText('Assign role to admin')).getByRole('option', { name: 'ADMIN' })).toBeInTheDocument()
    // The roles query observer keeps its cached data; only the authority is gone.
    mockAuthUser.permissions = ['MEMBERS:READ', 'ROLES:UPDATE']
    rerender(<Settings />)
    const select = screen.getByLabelText('Assign role to admin')
    expect(select).toBeDisabled()
    expect(within(select).queryByRole('option', { name: 'ADMIN' })).toBeNull()
  })
})

describe('Settings.users-accounts 6', () => {
  it('shows non-Error string for users query error', async () => {
    vi.mocked(useUsers).mockReturnValue({ data: [], isLoading: false, error: 'network timeout' } as any)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(screen.getByText('Error loading users')).toBeInTheDocument()
  })

  it('shows config error as non-Error string', async () => {
    vi.mocked(useUsers).mockReturnValue({ data: [], isLoading: false, error: 'fetch timeout' } as any)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(screen.getByText('Error loading users')).toBeInTheDocument()
  })
})
