import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { showErrorToast } from '../shared/utils/swal'
import en from '../shared/i18n/en.json'

vi.mock('react-i18next', async () => {
  const bundle = ((await import('../shared/i18n/en.json')) as { default: Record<string, unknown> }).default
  const lookup = (key: string, opts?: Record<string, unknown>): string => {
    const value = key.split('.').reduce<unknown>((current, part) => {
      if (current && typeof current === 'object' && part in (current as Record<string, unknown>)) {
        return (current as Record<string, unknown>)[part]
      }
      return undefined
    }, bundle)
    if (typeof value !== 'string') return key
    if (!opts) return value
    return Object.entries(opts).reduce(
      (text, [name, param]) => text.split(`{{${name}}}`).join(String(param)),
      value,
    )
  }
  return {
    useTranslation: () => ({ t: lookup, i18n: { language: 'en', changeLanguage: () => {} } }),
    Trans: ({ children }: { children?: unknown }) => children,
  }
})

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
      const legacy: Record<string, string> = {
        CAN_READ_USERS: 'USERS:READ', CAN_UPDATE_USERS: 'USERS:UPDATE', CAN_MANAGE_USERS: 'USERS:UPDATE', CAN_VIEW_USERS: 'USERS:VIEW',
        CAN_READ_ROLES: 'ROLES:READ', CAN_UPDATE_ROLES: 'ROLES:UPDATE', CAN_DELETE_ROLES: 'ROLES:DELETE', CAN_VIEW_ROLES: 'ROLES:VIEW',
        CAN_READ_SETTINGS: 'SETTINGS:READ', CAN_UPDATE_SETTINGS: 'SETTINGS:UPDATE', CAN_VIEW_SETTINGS: 'SETTINGS:VIEW', CAN_MANAGE_SETTINGS: 'SETTINGS:UPDATE',
        CAN_READ_CONFIG: 'CONFIG:READ', CAN_UPDATE_CONFIG: 'CONFIG:UPDATE', CAN_MANAGE_CONFIG: 'CONFIG:UPDATE',
      }
      const canon = new Set(perms.map((p) => legacy[p] || p))
      if (perms.includes('CAN_UPDATE_SETTINGS')) { ['SETTINGS:READ', 'SETTINGS:VIEW', 'SETTINGS:UPDATE', 'CONFIG:READ', 'CONFIG:UPDATE'].forEach((x) => canon.add(x)) }
      if (perms.includes('CAN_UPDATE_USERS')) { ['USERS:READ', 'USERS:VIEW', 'USERS:UPDATE'].forEach((x) => canon.add(x)) }
      if (perms.includes('CAN_READ_ROLES')) { ['ROLES:READ'].forEach((x) => canon.add(x)) }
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

async function openUsersPanel() {
  const user = userEvent.setup()
  render(<Settings />)
  await user.click(screen.getByText(en.settings.manageUsers))
  return user
}

describe('Settings i18n copy hints', () => {
  it('renders the manage-users hint from the en bundle, not a literal', async () => {
    await openUsersPanel()
    expect(screen.getByText(en.settings.manageUsersHint)).toBeInTheDocument()
  })

  it('confirms disable with the en bundle text', async () => {
    const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(false)
    try {
      const user = await openUsersPanel()
      await user.click(screen.getByText('Disable'))
      expect(confirmSpy).toHaveBeenCalledWith(en.settings.confirmDisableAccount)
    } finally {
      confirmSpy.mockRestore()
    }
  })

  it('confirms enable with the en bundle text', async () => {
    vi.mocked(useUsers).mockReturnValue({ data: [{ id: 'u1', username: 'admin', roles: ['ADMIN'], status: 'INACTIVE', permissions: [], churchId: '1' }], isLoading: false, error: null } as any)
    const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(false)
    try {
      const user = userEvent.setup()
      render(<Settings />)
      await user.click(screen.getByText(en.settings.manageUsers))
      await user.click(screen.getByText('Enable'))
      expect(confirmSpy).toHaveBeenCalledWith(en.settings.confirmEnableAccount)
    } finally {
      confirmSpy.mockRestore()
    }
  })
})

describe('Settings i18n copy confirms', () => {
  it('confirms credential reset with the en bundle text', async () => {
    const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(false)
    try {
      const user = await openUsersPanel()
      await user.click(screen.getByText('Reset Credential'))
      expect(confirmSpy).toHaveBeenCalledWith(en.settings.confirmResetCredential)
    } finally {
      confirmSpy.mockRestore()
    }
  })

  it('confirms role revoke with the en bundle text', async () => {
    const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(false)
    try {
      const user = await openUsersPanel()
      await user.click(screen.getByRole('button', { name: 'Revoke ADMIN' }))
      expect(confirmSpy).toHaveBeenCalledWith(en.settings.confirmRevokeRole)
    } finally {
      confirmSpy.mockRestore()
    }
  })

  it('explains a separately-assigned role with the en bundle text', async () => {
    mockAuthUser.permissions = ['MEMBERS:READ', 'CAN_UPDATE_USERS']
    const registerMutate = vi.fn().mockResolvedValue({ id: 'new-id', username: 'newuser' })
    vi.mocked(useRegister).mockReturnValue({ mutateAsync: registerMutate, isPending: false } as any)
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText(en.settings.manageUsers))
    await user.click(screen.getByText(en.settings.addUser))
    const usernameInput = document.querySelector('#settings-new-username') as HTMLInputElement
    await user.type(usernameInput, 'newuser')
    await user.click(screen.getByText('Save'))
    await waitFor(() => expect(showErrorToast).toHaveBeenCalledWith(en.settings.roleAssignSeparate))
  })
})

describe('Settings i18n copy role picker', () => {
  it('labels the gated role picker with the en bundle text', async () => {
    mockAuthUser.permissions = ['MEMBERS:READ', 'CAN_UPDATE_USERS']
    const user = userEvent.setup()
    render(<Settings />)
    await user.click(screen.getByText(en.settings.manageUsers))
    await user.click(screen.getByText(en.settings.addUser))
    expect(document.querySelector('#settings-new-role')).toHaveAttribute('title', en.settings.noRoleAssignPermission)
  })
})
