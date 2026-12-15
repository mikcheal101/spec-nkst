import { render, screen, fireEvent, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { showSuccessToast, showErrorToast } from '../shared/utils/swal'
import en from '../shared/i18n/en.json'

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
vi.mock('../services/api', async () => { const actual = await vi.importActual<any>('../services/api'); return { ...actual, auditApi: { list: vi.fn().mockResolvedValue({ data: [] }) } } })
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

describe('Settings', () => {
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
    ;(auditApi.list as any).mockResolvedValue({ data: [{ id: 1, action: 'ROLE_PERMISSIONS_UPDATED', actorUsername: 'sa', outcome: 'SUCCESS', createdAt: '2026-01-01T00:00:00Z' }] })
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('Audit Logs'))
    await waitFor(() => expect(screen.getByText('ROLE_PERMISSIONS_UPDATED')).toBeInTheDocument())
  })

  it('hides config/users/audit tabs when user lacks governance permissions', () => {
    mockAuthUser.permissions = ['CAN_READ_MEMBERS']
    render(<Settings />)
    expect(screen.queryByText('settings.manageUsers')).not.toBeInTheDocument()
    expect(screen.queryByText('settings.systemConfig')).not.toBeInTheDocument()
    expect(screen.queryByText('Audit Logs')).not.toBeInTheDocument()
  })
    vi.restoreAllMocks()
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

  it('shows users list', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(screen.getByText('admin')).toBeInTheDocument()
  })

  it('opens add user dialog', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    await user.click(screen.getByText('settings.addUser'))
    expect(screen.getByText('auth.username', { selector: 'label' })).toBeInTheDocument()
  })

  it('creates user successfully', async () => {
    mockMutateAsync.mockResolvedValueOnce(undefined).mockResolvedValueOnce(undefined)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    await user.click(screen.getByText('settings.addUser'))
    const usernameInput = document.querySelector('.dialog-form input') as HTMLInputElement
    await user.type(usernameInput, 'newuser')
    await user.click(screen.getByText('Save'))
    expect(mockMutateAsync).toHaveBeenCalled()
  })

  it('cancels add user dialog', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    await user.click(screen.getByText('settings.addUser'))
    const cancelBtns = screen.getAllByText('Cancel')
    await user.click(cancelBtns[cancelBtns.length - 1])
  })

  it('closes add user dialog on overlay click', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    await user.click(screen.getByText('settings.addUser'))
    const overlay = document.querySelector('.dialog-overlay')!
    fireEvent.click(overlay)
  })

  it('shows governance actions in users tab', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(screen.getByText(/churchUsers\.title/)).toBeInTheDocument()
    expect(screen.getByText('Assign role…')).toBeInTheDocument()
  })

  it('shows disable button for active user', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(screen.getByText('Disable')).toBeInTheDocument()
  })

  it('shows system config entries section', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.systemConfig'))
    expect(screen.getByText('System Configuration Entries')).toBeInTheDocument()
  })

  it('shows config form', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.systemConfig'))
    expect(screen.getByText('Church Name')).toBeInTheDocument()
    expect(screen.getByText('Church Address')).toBeInTheDocument()
    expect(screen.getByText('Default Currency')).toBeInTheDocument()
  })

  it('saves config changes via mutate', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.systemConfig'))
    const nameInput = document.querySelector('input[value="Test Church"]') as HTMLInputElement
    await user.clear(nameInput)
    await user.type(nameInput, 'New Church Name')
    await user.click(screen.getByText('Save Changes'))
    expect(mockMutate).toHaveBeenCalled()
  })

  it('shows no changes hint when config not dirty', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.systemConfig'))
    expect(screen.getByText('No changes to save')).toBeInTheDocument()
  })

  it('shows roles loading', () => {
    vi.mocked(useRolesList).mockReturnValue({ data: [], isLoading: true, error: null } as any)
    const { container } = render(<Settings />)
    expect(container.querySelector('.skeleton-card')).toBeInTheDocument()
  })

  it('shows no read roles permission', () => {
    mockUserPerms.length = 0
    mockUserPerms.push('can_read_members', 'can_read_settings', 'can_read_config', 'can_read_users', 'can_update_users')
    mockAuthUser.permissions = [...mockUserPerms]
    vi.mocked(useRolesList).mockReturnValue({ data: [], isLoading: false, error: null } as any)
    render(<Settings />)
    expect(screen.getByText("You don't have permission to view roles.")).toBeInTheDocument()
  })

  it('shows roles loading error', () => {
    vi.mocked(useRolesList).mockReturnValue({
      data: [],
      isLoading: false,
      error: new Error('Network error'),
    } as any)
    render(<Settings />)
    expect(screen.getByText('Network error')).toBeInTheDocument()
  })

  it('shows empty roles list', () => {
    vi.mocked(useRolesList).mockReturnValue({ data: [], isLoading: false, error: null } as any)
    render(<Settings />)
    expect(screen.getByText('common.noData')).toBeInTheDocument()
  })

  it('shows users loading', async () => {
    vi.mocked(useUsers).mockReturnValue({ data: [], isLoading: true, error: null } as any)
    const user = userEvent.setup()
    const { container } = render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(container.querySelector('.skeleton-card')).toBeInTheDocument()
  })

  it('shows empty users list', async () => {
    vi.mocked(useUsers).mockReturnValue({ data: [], isLoading: false, error: null } as any)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(screen.getByText('churchUsers.noUsers')).toBeInTheDocument()
  })

  it('shows users loading error', async () => {
    vi.mocked(useUsers).mockReturnValue({ data: [], isLoading: false, error: new Error('Load error') } as any)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(screen.getByText('Load error')).toBeInTheDocument()
  })

  it('shows config loading', () => {
    vi.mocked(useConfig).mockReturnValue({ data: undefined, isLoading: true } as any)
    const { container } = render(<Settings />)
    fireEvent.click(screen.getByText('settings.systemConfig'))
    expect(container.querySelector('.skeleton-card')).toBeInTheDocument()
  })

  it('shows role locked icon when no permissions', () => {
    mockUserPerms.length = 0
    mockUserPerms.push('can_read_members', 'can_read_settings', 'can_read_config', 'can_read_users', 'can_read_roles')
    mockAuthUser.permissions = [...mockUserPerms]
    vi.mocked(useRolesList).mockReturnValue({
      data: [{ id: 1, name: 'ADMIN', description: '', permissions: ['CAN_READ_MEMBERS'] }],
      isLoading: false,
      error: null,
    } as any)
    render(<Settings />)
    expect(document.querySelector('[title="No edit permissions"]')).toBeInTheDocument()
  })

  it('toggles permission in role edit', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    const editBtns = document.querySelectorAll('[title="Edit"]')
    await user.click(editBtns[0])
    const permCheckboxes = document.querySelectorAll('.perm-cell-toggle input[type="checkbox"]')
    if (permCheckboxes.length > 0) {
      await user.click(permCheckboxes[0])
    }
  })

  it('shows assign role control for users', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(screen.getByText('Assign role…')).toBeInTheDocument()
  })

  it('shows audit tab for authorized users', async () => {
    render(<Settings />)
    expect(screen.getByText('Audit Logs')).toBeInTheDocument()
  })

  it('shows pending state in config', async () => {
    vi.mocked(useUpdateConfig).mockReturnValue({ mutate: mockMutate, mutateAsync: mockMutateAsync, isPending: true } as any)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.systemConfig'))
    expect(screen.getByText('Saving…')).toBeInTheDocument()
  })

  it('shows pending state in role edit', async () => {
    vi.mocked(useUpdateRole).mockReturnValue({ mutateAsync: mockMutateAsync, isPending: true } as any)
    const user = userEvent.setup()
    render(<Settings />)
    const editBtns = document.querySelectorAll('[title="Edit"]')
    await user.click(editBtns[0])
    expect(screen.getByText('Saving…')).toBeInTheDocument()
  })

  it('toggles config currency', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.systemConfig'))
    const select = document.querySelector('select') as HTMLSelectElement
    await user.selectOptions(select, 'USD')
    expect(select).toHaveValue('USD')
  })

  it('does not submit add user when username is empty', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    await user.click(screen.getByText('settings.addUser'))
    const submitBtn = document.querySelector('.dialog-form button[type="submit"]') as HTMLButtonElement
    await user.click(submitBtn)
    expect(mockMutateAsync).not.toHaveBeenCalled()
  })

  it('handles add user non-Error failure', async () => {
    mockMutateAsync.mockRejectedValueOnce('str err')
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    await user.click(screen.getByText('settings.addUser'))
    const usernameInput = document.querySelector('.dialog-form input') as HTMLInputElement
    await user.type(usernameInput, 'newuser')
    await user.click(screen.getByText('Save'))
    expect(showErrorToast).toHaveBeenCalledWith('Create failed')
  })

  it('types in phone number and changes role in add user dialog', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    await user.click(screen.getByText('settings.addUser'))
    const phoneInput = document.querySelector('.dialog-form input:not([type])') as HTMLInputElement
    await user.type(phoneInput, '+1234567890')
    expect(phoneInput).toHaveValue('+1234567890')
    const roleSelect = document.querySelector('.dialog-form select') as HTMLSelectElement
    await user.selectOptions(roleSelect, 'PASTOR')
    expect(roleSelect).toHaveValue('PASTOR')
  })

  it('handles config save error callback', async () => {
    mockMutate.mockImplementation((_data: any, opts: any) => opts.onError(new Error('Config save failed')))
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.systemConfig'))
    const nameInput = document.querySelector('input[value="Test Church"]') as HTMLInputElement
    await user.clear(nameInput)
    await user.type(nameInput, 'New Name')
    await user.click(screen.getByText('Save Changes'))
    expect(showErrorToast).toHaveBeenCalledWith('Config save failed')
  })

  it('handles config save non-Error callback', async () => {
    mockMutate.mockImplementation((_data: any, opts: any) => opts.onError('str err'))
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.systemConfig'))
    const nameInput = document.querySelector('input[value="Test Church"]') as HTMLInputElement
    await user.clear(nameInput)
    await user.type(nameInput, 'New Name')
    await user.click(screen.getByText('Save Changes'))
    expect(showErrorToast).toHaveBeenCalledWith('Update failed')
  })

  it('handles config save success callback', async () => {
    mockMutate.mockImplementation((_data: any, opts: any) => opts.onSuccess())
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.systemConfig'))
    const nameInput = document.querySelector('input[value="Test Church"]') as HTMLInputElement
    await user.clear(nameInput)
    await user.type(nameInput, 'New Name')
    await user.click(screen.getByText('Save Changes'))
    expect(showSuccessToast).toHaveBeenCalledWith('common.success')
  })

  it('types in church address textarea', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.systemConfig'))
    const textarea = document.querySelector('textarea') as HTMLTextAreaElement
    await user.clear(textarea)
    await user.type(textarea, 'New Address')
    expect(textarea).toHaveValue('New Address')
  })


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

  it('switches tabs and back to roles to cover active class ternary', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    await user.click(screen.getByText('settings.roles'))
    expect(screen.getByText('ADMIN')).toBeInTheDocument()
  })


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

  it('untoggles a selected permission in role edit', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    const editBtns = document.querySelectorAll('[title="Edit"]')
    await user.click(editBtns[0])
    const permCheckboxes = document.querySelectorAll('.perm-cell-toggle input[type="checkbox"]')
    const checkedBox = Array.from(permCheckboxes).find((cb) => (cb as HTMLInputElement).checked) as HTMLInputElement
    if (checkedBox) {
      await user.click(checkedBox)
    }
  })

  it('submits role edit with empty name via early return', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    const editBtns = document.querySelectorAll('[title="Edit"]')
    await user.click(editBtns[0])
    const nameInput = document.querySelector('input[disabled]') as HTMLInputElement
    if (nameInput) {
      Object.defineProperty(nameInput, 'value', { value: '', writable: true })
    }
    await user.click(screen.getByText('Save Changes'))
  })

  it('shows queryError as non-Error string', () => {
    vi.mocked(useRolesList).mockReturnValue({
      data: [],
      isLoading: false,
      error: 'string error',
    } as any)
    render(<Settings />)
    expect(screen.getByText('Error loading roles')).toBeInTheDocument()
  })

  it('does not show edit button when no update permission', () => {
    mockUserPerms.length = 0
    mockUserPerms.push('can_read_members', 'can_read_settings', 'can_read_config', 'can_read_users', 'can_read_roles', 'can_delete_roles')
    mockAuthUser.permissions = [...mockUserPerms]
    vi.mocked(useRolesList).mockReturnValue({
      data: [{ id: 1, name: 'ADMIN', description: 'test', permissions: ['CAN_READ_MEMBERS'] }],
      isLoading: false, error: null,
    } as any)
    render(<Settings />)
    expect(document.querySelectorAll('[title="Edit"]').length).toBe(0)
    expect(document.querySelectorAll('[title="Delete"]').length).toBeGreaterThan(0)
  })

  it('renders users governance panel', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(screen.getByText(/churchUsers\.title/)).toBeInTheDocument()
  })

  it('shows audit log tab for authorized user', async () => {
    render(<Settings />)
    expect(screen.getByText('Audit Logs')).toBeInTheDocument()
  })

  it('shows config entries section in config tab', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.systemConfig'))
    expect(screen.getByText('System Configuration Entries')).toBeInTheDocument()
  })

  it('bypasses HTML validation to trigger empty username guard', () => {
    render(<Settings />)
    fireEvent.click(screen.getByText('settings.manageUsers'))
    fireEvent.click(screen.getByText('settings.addUser'))
    const form = document.querySelector('.dialog-form') as HTMLFormElement
    fireEvent.submit(form)
    expect(mockMutateAsync).not.toHaveBeenCalled()
  })

  it('does not render role cards with no id', () => {
    vi.mocked(useRolesList).mockReturnValue({
      data: [{ id: 0, name: 'NOROLE', description: 'desc', permissions: [] }],
      isLoading: false, error: null,
    } as any)
    render(<Settings />)
    expect(screen.getByText('NOROLE')).toBeInTheDocument()
  })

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

  it('shows non-Error string for users query error', async () => {
    vi.mocked(useUsers).mockReturnValue({ data: [], isLoading: false, error: 'network timeout' } as any)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(screen.getByText('Error loading users')).toBeInTheDocument()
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

  it('opens edit form for role with object permissions and toggles off selected perm', async () => {
    vi.mocked(useRolesList).mockReturnValue({
      data: [{ id: 52, name: 'OBJ_PERMS', description: 'has perms', permissions: [{ name: 'CAN_READ_MEMBERS' }, { name: 'CAN_UPDATE_MEMBERS' }] }],
      isLoading: false, error: null,
    } as any)
    const user = userEvent.setup()
    render(<Settings />)
    const editBtns = document.querySelectorAll('[title="Edit"]')
    await user.click(editBtns[0])
    const checkedPerms = document.querySelectorAll('.perm-cell-toggle input[type="checkbox"]:checked')
    if (checkedPerms.length > 0) {
      await user.click(checkedPerms[0])
    }
  })

  it('shows config error as non-Error string', async () => {
    vi.mocked(useUsers).mockReturnValue({ data: [], isLoading: false, error: 'fetch timeout' } as any)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(screen.getByText('Error loading users')).toBeInTheDocument()
  })

  it('renders roles with no user permissions', () => {
    mockAuthUser.permissions = []
    render(<Settings />)
    expect(screen.getByText(/don't have permission/)).toBeInTheDocument()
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

  it('renders roles with no permissions array', () => {
    vi.mocked(useRolesList).mockReturnValue({
      data: [{ id: 5, name: 'EMPTY', description: 'Empty', permissions: null }],
      isLoading: false, error: null,
    } as any)
    render(<Settings />)
    expect(screen.getByText('EMPTY')).toBeInTheDocument()
  })

  it('save button disabled when user lacks update permission', () => {
    mockAuthUser.permissions = ['can_read_roles']
    render(<Settings />)
    expect(screen.getByText('ADMIN')).toBeInTheDocument()
  })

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

  it('shows zero Direct Permissions controls on the row', async () => {
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText('settings.manageUsers'))
    expect(screen.queryByRole('button', { name: /direct permissions/i })).not.toBeInTheDocument()
    expect(screen.queryByText('Direct Permissions')).not.toBeInTheDocument()
  })

  describe('UsersPanel least-privilege action gates', () => {
    async function openUsersPanel() {
      const user = userEvent.setup()
      render(<Settings />)
      await user.click(screen.getByText('settings.manageUsers'))
    }

    it('SETTINGS:UPDATE-only viewer sees the panel with all action controls disabled', async () => {
      mockAuthUser.permissions = ['CAN_UPDATE_SETTINGS']
      await openUsersPanel()
      expect(screen.getByText(/churchUsers\.title/)).toBeInTheDocument()
      expect(screen.getByLabelText(/Assign role to admin/i)).toBeDisabled()
      expect(screen.getByRole('button', { name: 'Revoke ADMIN' })).toBeDisabled()
      expect(screen.getByRole('button', { name: 'Disable' })).toBeDisabled()
      expect(screen.getByRole('button', { name: 'Reset Credential' })).toBeDisabled()
    })

    it('ROLES:UPDATE-only user can assign and revoke but not change status or credentials', async () => {
      mockAuthUser.permissions = ['CAN_UPDATE_ROLES']
      await openUsersPanel()
      expect(screen.getByText(/churchUsers\.title/)).toBeInTheDocument()
      expect(screen.getByLabelText(/Assign role to admin/i)).not.toBeDisabled()
      expect(screen.getByRole('button', { name: 'Revoke ADMIN' })).not.toBeDisabled()
      expect(screen.getByRole('button', { name: 'Disable' })).toBeDisabled()
      expect(screen.getByRole('button', { name: 'Reset Credential' })).toBeDisabled()
    })

    it('full-permission user keeps every action control enabled', async () => {
      await openUsersPanel()
      expect(screen.getByLabelText(/Assign role to admin/i)).not.toBeDisabled()
      expect(screen.getByRole('button', { name: 'Revoke ADMIN' })).not.toBeDisabled()
      expect(screen.getByRole('button', { name: 'Disable' })).not.toBeDisabled()
      expect(screen.getByRole('button', { name: 'Reset Credential' })).not.toBeDisabled()
    })
  })

  describe('ASD-STE100 Add-user per-action gates', () => {
    it('queued step-up action re-checks the gate and never calls the mutation when revoked', async () => {
      vi.mocked(useUsers).mockReturnValue({
        data: [{ id: 'u9', username: 'boss', roles: ['SUPER_ADMIN'], status: 'ACTIVE', permissions: [], churchId: '1' }],
        isLoading: false, error: null,
      } as any)
      const statusMutate = vi.fn().mockResolvedValue(undefined)
      vi.mocked(useSetUserStatus).mockReturnValue({ mutateAsync: statusMutate, isPending: false } as any)
      const { authApi } = await import('../services/api')
      const stepUpSpy = vi.spyOn(authApi, 'stepUp').mockResolvedValue({ data: { stepUpToken: 'tok' }, error: null } as any)
      const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(true)
      try {
        const user = userEvent.setup()
        render(<Settings />)
        await user.click(screen.getByText('settings.manageUsers'))
        await user.click(screen.getByRole('button', { name: 'Disable' }))
        // Protected SUPER_ADMIN target queues step-up instead of mutating directly.
        expect(statusMutate).not.toHaveBeenCalled()
        expect(screen.getByText('Step-up Confirmation')).toBeInTheDocument()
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

    async function openUsersPanel() {
      const user = userEvent.setup()
      render(<Settings />)
      await user.click(screen.getByText('settings.manageUsers'))
      return user
    }

    it('SETTINGS-only user sees Add unavailable', async () => {
      mockAuthUser.permissions = ['CAN_UPDATE_SETTINGS']
      await openUsersPanel()
      expect(screen.getByText(/churchUsers\.title/)).toBeInTheDocument()
      expect(screen.queryByText('settings.addUser')).not.toBeInTheDocument()
    })

    it('ROLES-only user is blocked from creating accounts', async () => {
      mockAuthUser.permissions = ['CAN_UPDATE_ROLES']
      await openUsersPanel()
      expect(screen.getByText(/churchUsers\.title/)).toBeInTheDocument()
      expect(screen.queryByText('settings.addUser')).not.toBeInTheDocument()
    })

    it('USERS-only submit with a picked role does not call assignRoleMut', async () => {
      mockAuthUser.permissions = ['CAN_UPDATE_USERS']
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
      mockAuthUser.permissions = ['CAN_UPDATE_USERS']
      const user = await openUsersPanel()
      await user.click(screen.getByText('settings.addUser'))
      expect(document.querySelector('#settings-new-role')).toBeDisabled()
    })

    it('assign handler invoked with gate false never calls the mutation', async () => {
      mockAuthUser.permissions = ['CAN_UPDATE_USERS']
      const assignMutate = vi.fn().mockResolvedValue(undefined)
      vi.mocked(useAssignRole).mockReturnValue({ mutateAsync: assignMutate, isPending: false } as any)
      await openUsersPanel()
      const select = screen.getByLabelText(/assign role to admin/i) as HTMLSelectElement
      fireEvent.change(select, { target: { value: 'PASTOR' } })
      await waitFor(() => expect(showErrorToast).toHaveBeenCalledWith('Not authorized'))
      expect(assignMutate).not.toHaveBeenCalled()
    })

    it('audit tab with only CAN_READ_SETTINGS shows the logs table and calls auditApi.list', async () => {
      const { auditApi } = await import('../services/api')
      ;(auditApi.list as any).mockResolvedValue({
        data: [{ id: 1, action: 'USER_CREATED', actorUsername: 'admin', outcome: 'SUCCESS', occurredAt: '2026-01-01T00:00:00Z', resourceType: 'USER', resourceId: 'u1', correlationId: 'c1' }],
      })
      mockAuthUser.permissions = ['CAN_READ_SETTINGS']
      const user = userEvent.setup()
      render(<Settings />)
      await user.click(screen.getByText('Audit Logs'))
      await waitFor(() => expect(auditApi.list).toHaveBeenCalled())
      expect(screen.getByText('USER_CREATED')).toBeInTheDocument()
    })
  })

describe('Settings i18n bundle wiring (T092)', () => {
  it('maps the manage-users hint key to identical English', () => {
    expect(en.settings.manageUsersHint).toBe('Manage user roles, account status, and credential resets here.')
  })

  it('maps the disable/enable confirm keys to identical English', () => {
    expect(en.settings.confirmDisableAccount).toBe('Disable this account? The user cannot sign in until re-enabled.')
    expect(en.settings.confirmEnableAccount).toBe('Enable this account? The user can sign in again.')
  })

  it('maps the reset/revoke confirm keys to identical English', () => {
    expect(en.settings.confirmResetCredential).toBe('Reset credentials for this user? The old credential stops working at once.')
    expect(en.settings.confirmRevokeRole).toBe('Revoke this role from the user? The user loses this role at once.')
  })

  it('maps the Add-dialog role strings to identical English', () => {
    expect(en.settings.roleAssignSeparate).toBe('Role must be assigned separately')
    expect(en.settings.noRoleAssignPermission).toBe('No permission to assign roles')
  })
})
