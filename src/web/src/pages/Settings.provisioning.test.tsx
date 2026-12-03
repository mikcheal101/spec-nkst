import { render, screen, fireEvent, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({
    t: (key: string, options?: Record<string, unknown>) => options ? `${key}:${options.date}` : key,
    i18n: { language: 'en', changeLanguage: vi.fn() },
  }),
  Trans: ({ children }: any) => children,
}))

vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return { ...actual, useNavigate: () => vi.fn(), useParams: () => ({ id: '1' }), useSearchParams: () => [new URLSearchParams(), vi.fn()] }
})

vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({
    user: { username: 'admin', permissions: ['CAN_READ_SETTINGS', 'CAN_UPDATE_SETTINGS', 'CAN_READ_MEMBERS', 'CAN_UPDATE_MEMBERS'], churchId: '1', roles: ['ADMIN'] },
    login: vi.fn(),
    logout: vi.fn(),
    loading: false,
    refreshPermissions: vi.fn(),
    hasPermission: () => true,
  }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))

vi.mock('../shared/utils/swal', () => ({
  showSuccessToast: vi.fn(),
  showErrorToast: vi.fn(),
  showConfirm: vi.fn().mockResolvedValue(true),
}))

const mockProvision = vi.fn()

vi.mock('../hooks/useRoles', () => ({
  useRolesList: () => ({ data: [{ id: 1, name: 'ADMIN', permissions: [] }], isLoading: false, error: null }),
  useUpdateRole: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useDeleteRole: () => ({ mutateAsync: vi.fn(), isPending: false }),
}))
vi.mock('../hooks/useAuth', () => ({
  useUsers: () => ({ data: [{ id: 'u1', username: 'admin', roles: ['ADMIN'], status: 'ACTIVE', permissions: [], churchId: '1' }], isLoading: false, error: null }),
  useRegister: () => ({ mutateAsync: mockProvision, isPending: false }),
  useAssignRole: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useRevokeRole: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useSetUserStatus: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useSetDirectPermissions: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useResetUserCredential: () => ({ mutateAsync: vi.fn(), isPending: false }),
}))
vi.mock('../hooks/useSecurityState', () => ({
  useResetUserCredential: () => ({ mutateAsync: vi.fn(), isPending: false }),
}))
vi.mock('../hooks/useConfig', () => ({
  useConfig: () => ({ data: { churchName: 'Test Church', churchAddress: '1 Main St', defaultCurrency: 'NGN' }, isLoading: false }),
  useUpdateConfig: () => ({ mutate: vi.fn(), mutateAsync: vi.fn(), isPending: false }),
  useSystemConfigurations: () => ({ data: [], isLoading: false, error: null }),
  useUpsertSystemConfiguration: () => ({ mutateAsync: vi.fn(), isPending: false }),
}))

import Settings from './Settings'

beforeEach(() => {
  vi.clearAllMocks()
})

describe('Settings provisioning credential reveal', () => {
  it('shows a provisioned account credential once and never again after dismissal', async () => {
    mockProvision.mockResolvedValue({
      id: 'u2',
      username: 'newadmin',
      roles: ['ADMIN'],
      status: 'ACTIVE',
      permissions: [],
      oneTimePassword: 'Temp!Passw0rd1',
      credentialStatus: 'ISSUED',
      credentialExpiresAt: '2027-01-01T00:00:00Z',
    })

    const user = userEvent.setup()
    render(<Settings />)

    await user.click(screen.getByText('settings.manageUsers'))
    await user.click(screen.getByText('settings.addUser'))
    const usernameInput = document.querySelector('.dialog-form input') as HTMLInputElement
    await user.type(usernameInput, 'newadmin')
    await user.click(screen.getByText('Save'))

    await waitFor(() => expect(mockProvision).toHaveBeenCalledTimes(1))
    expect(await screen.findByText('Temp!Passw0rd1')).toBeInTheDocument()
    expect(screen.getByText('credentials.shownOnce')).toBeInTheDocument()

    fireEvent.click(screen.getByText('credentials.dismiss'))

    expect(screen.queryByText('Temp!Passw0rd1')).not.toBeInTheDocument()
    expect(screen.queryByText('credentials.shownOnce')).not.toBeInTheDocument()

    // Reopening provisioning must never resurrect the one-time plaintext.
    await user.click(screen.getByText('settings.addUser'))
    expect(screen.queryByText('Temp!Passw0rd1')).not.toBeInTheDocument()
    expect(screen.queryByText('credentials.shownOnce')).not.toBeInTheDocument()
  })
})
