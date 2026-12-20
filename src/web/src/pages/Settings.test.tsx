import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { showErrorToast } from '../shared/utils/swal'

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

describe('Settings 1', () => {
  it('renders settings page', () => {
    render(<Settings />)
    expect(screen.getByText('settings.title')).toBeInTheDocument()
    expect(screen.getByText('settings.roles')).toBeInTheDocument()
  })

  it('switches to users tab', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(screen.getByText(/churchUsers\.title/)).toBeInTheDocument()
  })

  it('switches to config tab', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.systemConfig'))
    expect(screen.getByText('Church Name')).toBeInTheDocument()
  })

  it('shows roles list', () => {
    render(<Settings />)
    expect(screen.getByText('ADMIN')).toBeInTheDocument()
    expect(screen.getByText('PASTOR')).toBeInTheDocument()
    expect(screen.getByText('Administrator')).toBeInTheDocument()
    expect(screen.getByText('Church Pastor')).toBeInTheDocument()
  })
})

describe('Settings 2', () => {
  it('opens edit form for a role', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    const editBtns = document.querySelectorAll('[title="Edit"]')
    await user.click(editBtns[0])
    expect(screen.getByText('Edit role permissions')).toBeInTheDocument()
  })

  it('lists all permission groups including announcements when editing a role', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    const editBtns = document.querySelectorAll('[title="Edit"]')
    await user.click(editBtns[0])
    expect(screen.getByText('Edit role permissions')).toBeInTheDocument()
    expect(screen.getByText('Announcements')).toBeInTheDocument()
    expect(screen.getByText('Contributions')).toBeInTheDocument()
    expect(screen.getByText('Projects')).toBeInTheDocument()
    expect(screen.getByText('Notifications')).toBeInTheDocument()
    expect(screen.getByText('Members')).toBeInTheDocument()
    expect(screen.getByText('Churches')).toBeInTheDocument()
  })

  it('saves role changes', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    const editBtns = document.querySelectorAll('[title="Edit"]')
    await user.click(editBtns[0])
    await user.click(screen.getByText('Save Changes'))
    expect(mockMutateAsync).toHaveBeenCalled()
  })
})

describe('Settings 3', () => {
  it('handles role save error', async () => {
    mockMutateAsync.mockRejectedValueOnce(new Error('Save failed'))
    const user = userEvent.setup()
    render(<Settings />)
    const editBtns = document.querySelectorAll('[title="Edit"]')
    await user.click(editBtns[0])
    await user.click(screen.getByText('Save Changes'))
    expect(showErrorToast).toHaveBeenCalledWith('Save failed')
  })

  it('handles role save non-Error', async () => {
    mockMutateAsync.mockRejectedValueOnce('str err')
    const user = userEvent.setup()
    render(<Settings />)
    const editBtns = document.querySelectorAll('[title="Edit"]')
    await user.click(editBtns[0])
    await user.click(screen.getByText('Save Changes'))
    expect(showErrorToast).toHaveBeenCalledWith('Operation failed')
  })

  it('cancels role edit', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    const editBtns = document.querySelectorAll('[title="Edit"]')
    await user.click(editBtns[0])
    const cancelBtns = screen.getAllByText('Cancel')
    await user.click(cancelBtns[cancelBtns.length - 1])
    expect(screen.queryByText('Edit role permissions')).not.toBeInTheDocument()
  })
})

describe('Settings 4', () => {
  it('deletes a role', async () => {
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    const user = userEvent.setup()
    render(<Settings />)
    const deleteBtns = document.querySelectorAll('[title="Delete"]')
    await user.click(deleteBtns[0])
    expect(mockMutateAsync).toHaveBeenCalled()
    vi.restoreAllMocks()
  })

  it('deletes role error', async () => {
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    mockMutateAsync.mockRejectedValueOnce(new Error('Delete failed'))
    const user = userEvent.setup()
    render(<Settings />)
    const deleteBtns = document.querySelectorAll('[title="Delete"]')
    await user.click(deleteBtns[0])
    expect(showErrorToast).toHaveBeenCalledWith('Delete failed')
  })

  it('shows audit tab for authorized admin and loads audit logs', async () => {
    const { auditApi } = await import('../services/api')
    ;(auditApi.listEvents as any).mockResolvedValue({ data: { events: [{ id: 1, action: 'ROLE_PERMISSIONS_UPDATED', actorUsername: 'sa', outcome: 'SUCCESS', occurredAt: '2026-01-01T00:00:00Z' }], total: 1, page: 0, size: 20 } })
    mockAuthUser.permissions = [...mockUserPerms, 'AUDIT:READ']
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('Audit Logs'))
    await waitFor(() => expect(screen.getByText('ROLE_PERMISSIONS_UPDATED')).toBeInTheDocument())
  })
})

describe('Settings 5', () => {
  it('shows only the users tab for a members reader: GET /users accepts MEMBERS:READ', () => {
    mockAuthUser.permissions = ['CAN_READ_MEMBERS']
    render(<Settings />)
    expect(screen.getByText('settings.manageUsers')).toBeInTheDocument()
    expect(screen.queryByText('settings.systemConfig')).not.toBeInTheDocument()
    expect(screen.queryByText('Audit Logs')).not.toBeInTheDocument()
  })

  it('hides config/users/audit tabs when user lacks governance permissions', () => {
    mockAuthUser.permissions = ['PROJECTS:READ']
    render(<Settings />)
    expect(screen.queryByText('settings.manageUsers')).not.toBeInTheDocument()
    expect(screen.queryByText('settings.systemConfig')).not.toBeInTheDocument()
    expect(screen.queryByText('Audit Logs')).not.toBeInTheDocument()
  })

  it('deletes role non-Error', async () => {
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    mockMutateAsync.mockRejectedValueOnce('str err')
    const user = userEvent.setup()
    render(<Settings />)
    const deleteBtns = document.querySelectorAll('[title="Delete"]')
    await user.click(deleteBtns[0])
    expect(showErrorToast).toHaveBeenCalledWith('Delete failed')
    vi.restoreAllMocks()
  })

  it('cancels role delete', async () => {
    vi.spyOn(window, 'confirm').mockReturnValue(false)
    const user = userEvent.setup()
    render(<Settings />)
    const deleteBtns = document.querySelectorAll('[title="Delete"]')
    await user.click(deleteBtns[0])
    expect(mockMutateAsync).not.toHaveBeenCalled()
    vi.restoreAllMocks()
  })
})
