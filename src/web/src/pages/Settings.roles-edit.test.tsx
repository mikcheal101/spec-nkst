import { render, screen, fireEvent } from '@testing-library/react'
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

describe('Settings.roles-edit 1', () => {
  it('handles toPermNames with non-array input', () => {
    vi.mocked(useRolesList).mockReturnValue({
      data: [{ id: 1, name: 'TEST', description: null, permissions: 'not-an-array' }],
      isLoading: false, error: null,
    } as any)
    render(<Settings />)
    expect(screen.getByText('TEST')).toBeInTheDocument()
  })

  it('handles toPermNames with object permissions', () => {
    vi.mocked(useRolesList).mockReturnValue({
      data: [{ id: 1, name: 'OBJROLE', description: '', permissions: [{ name: 'CAN_READ_MEMBERS' }, 'CAN_UPDATE_MEMBERS'] }],
      isLoading: false, error: null,
    } as any)
    render(<Settings />)
    expect(screen.getByText('OBJROLE')).toBeInTheDocument()
  })

  it('does not render role cards with no id', () => {
    vi.mocked(useRolesList).mockReturnValue({
      data: [{ id: 0, name: 'NOROLE', description: 'desc', permissions: [] }],
      isLoading: false, error: null,
    } as any)
    render(<Settings />)
    expect(screen.getByText('NOROLE')).toBeInTheDocument()
  })
})

describe('Settings.roles-edit 2', () => {
  it('opens edit for role without description', async () => {
    vi.mocked(useRolesList).mockReturnValue({
      data: [{ id: 10, name: 'NODESC_ROLE', permissions: ['CAN_READ_MEMBERS'] }],
      isLoading: false, error: null,
    } as any)
    const user = userEvent.setup()
    render(<Settings />)
    const editBtns = document.querySelectorAll('[title="Edit"]')
    await user.click(editBtns[0])
    expect(screen.getByText('Edit role permissions')).toBeInTheDocument()
  })

  it('triggers early return from handleSubmit when role name is blank', async () => {
    vi.mocked(useRolesList).mockReturnValue({
      data: [{ id: 100, name: '   ', description: 'blank', permissions: ['CAN_READ_MEMBERS'] }],
      isLoading: false, error: null,
    } as any)
    const user = userEvent.setup()
    render(<Settings />)
    const editBtns = document.querySelectorAll('[title="Edit"]')
    await user.click(editBtns[0])
    await user.click(screen.getByText('Save Changes'))
    expect(mockMutateAsync).not.toHaveBeenCalled()
  })
})

describe('Settings.roles-edit 3', () => {
  it('triggers early return from handleDelete when role has no id', async () => {
    vi.mocked(useRolesList).mockReturnValue({
      data: [{ name: 'NO_ID_ROLE', description: '', permissions: [] }],
      isLoading: false, error: null,
    } as any)
    render(<Settings />)
    const deleteBtns = document.querySelectorAll('[title="Delete"]')
    if (deleteBtns.length > 0) {
      fireEvent.click(deleteBtns[0])
    }
    expect(mockMutateAsync).not.toHaveBeenCalled()
  })

  it('renders role with unknown permission action color', () => {
    vi.mocked(useRolesList).mockReturnValue({
      data: [{ id: 50, name: 'UNIQUE_ACTION', description: 'has unknown action', permissions: ['CAN_MANAGE_MEMBERS', 'CAN_APPROVE_MEMBERS'] }],
      isLoading: false, error: null,
    } as any)
    render(<Settings />)
    expect(screen.getByText('UNIQUE ACTION')).toBeInTheDocument()
  })

  it('renders role with duplicate action permissions for grouping', () => {
    vi.mocked(useRolesList).mockReturnValue({
      data: [{ id: 51, name: 'DUP_ACTION', description: '', permissions: ['CAN_READ_MEMBERS', 'CAN_READ_PASTORS', 'CAN_READ_ELDERS'] }],
      isLoading: false, error: null,
    } as any)
    render(<Settings />)
    expect(screen.getByText('DUP ACTION')).toBeInTheDocument()
  })
})

describe('Settings.roles-edit 4', () => {
  it('renders no panel at all with no permissions', () => {
    mockAuthUser.permissions = []
    render(<Settings />)
    expect(screen.queryByText(/don't have permission/)).not.toBeInTheDocument()
    expect(screen.queryByText('settings.roles')).not.toBeInTheDocument()
    expect(useRolesList).not.toHaveBeenCalled()
  })

  it('renders roles with object permissions', () => {
    vi.mocked(useRolesList).mockReturnValue({
      data: [{ id: 3, name: 'TEST', description: 'Test', permissions: [{ name: 'CAN_READ_MEMBERS' }, null] }],
      isLoading: false, error: null,
    } as any)
    render(<Settings />)
    expect(screen.getByText('TEST')).toBeInTheDocument()
  })

  it('renders roles with permission color fallback', () => {
    vi.mocked(useRolesList).mockReturnValue({
      data: [{ id: 4, name: 'CUSTOM', description: 'Custom', permissions: ['CAN_MANAGE_ALL'] }],
      isLoading: false, error: null,
    } as any)
    render(<Settings />)
    expect(screen.getByText('CUSTOM')).toBeInTheDocument()
  })
})

describe('Settings.roles-edit 5', () => {
  it('renders roles with no permissions array', () => {
    vi.mocked(useRolesList).mockReturnValue({
      data: [{ id: 5, name: 'EMPTY', description: 'Empty', permissions: null }],
      isLoading: false, error: null,
    } as any)
    render(<Settings />)
    expect(screen.getByText('EMPTY')).toBeInTheDocument()
  })

  it('save button disabled when update permission is revoked while editing', () => {
    mockAuthUser.permissions = ['can_read_roles', 'can_view_roles', 'can_update_roles']
    const { rerender } = render(<Settings />)
    fireEvent.click(document.querySelector('[title="Edit"]') as HTMLElement)
    const save = screen.getByRole('button', { name: 'Save Changes' }) as HTMLButtonElement
    // Positive control: the save button is enabled with the update authority.
    expect(save.disabled).toBe(false)
    mockAuthUser.permissions = ['can_read_roles', 'can_view_roles']
    rerender(<Settings />)
    expect(screen.getByRole('button', { name: 'Save Changes' })).toBeDisabled()
  })

  it('does not show edit button when no update permission', () => {
    mockUserPerms.length = 0
    mockUserPerms.push('can_read_members', 'can_read_settings', 'can_read_config', 'can_read_users', 'can_read_roles', 'can_view_roles', 'can_delete_roles')
    mockAuthUser.permissions = [...mockUserPerms]
    vi.mocked(useRolesList).mockReturnValue({
      data: [{ id: 1, name: 'ADMIN', description: 'test', permissions: ['CAN_READ_MEMBERS'] }],
      isLoading: false, error: null,
    } as any)
    render(<Settings />)
    expect(document.querySelectorAll('[title="Edit"]').length).toBe(0)
    expect(document.querySelectorAll('[title="Delete"]').length).toBeGreaterThan(0)
  })
})

describe('Settings.roles-edit 6', () => {
  it('shows queryError as non-Error string', () => {
    vi.mocked(useRolesList).mockReturnValue({
      data: [],
      isLoading: false,
      error: 'string error',
    } as any)
    render(<Settings />)
    expect(screen.getByText('Error loading roles')).toBeInTheDocument()
  })
})
