import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import toast from 'react-hot-toast'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))

const mockNavigate = vi.fn()
const mockLocation = { pathname: '/members/1' }
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return { ...actual, useNavigate: () => mockNavigate, useParams: () => ({ id: '1' }), useLocation: () => mockLocation, useSearchParams: () => [new URLSearchParams(), vi.fn()] }
})
vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn() } }))
vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => ({
    user: { username: 'admin', permissions: ['can_read_members', 'can_update_members', 'can_create_members', 'can_delete_members', 'can_read_church', 'can_update_church', 'can_read_pastor', 'can_read_elders', 'can_read_deacons', 'can_update_deacons', 'can_delete_deacons', 'can_read_settings'], churchId: '1', roles: ['ADMIN'] },
    login: vi.fn(), logout: vi.fn(), loading: false,
    hasPermission: () => true,
  }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))

vi.mock('../../../hooks/usePeople', () => ({
  usePerson: vi.fn(),
  useDeacon: vi.fn(),
  useElder: vi.fn(),
  useUpdatePerson: vi.fn(),
  useUpdateDeacon: vi.fn(),
  useUpdateElder: vi.fn(),
  useDeletePerson: vi.fn(),
  useDeleteDeacon: vi.fn(),
  useDeleteElder: vi.fn(),
  useMakeChurchAdmin: vi.fn(),
  useMemberDirectory: vi.fn(() => ({ data: undefined, isLoading: false, isError: false })),
  useAccountDirectory: vi.fn(() => ({ data: undefined, isLoading: false, isError: false })),
}))
vi.mock('../../../hooks/useChurches', () => ({
  useAllChurches: vi.fn(() => ({
    data: { content: [{ id: 1, name: 'Grace Church' }] },
  })),
}))

import PersonDetail from '../components/PersonDetail'
import { mockMutateAsync, resetPersonDetailMocks } from './personDetailHarness'

beforeEach(() => {
  vi.clearAllMocks()
  mockNavigate.mockClear()
  mockLocation.pathname = '/members/1'
  resetPersonDetailMocks()
})

describe('PersonDetail delete flow', () => {
  it('opens delete confirm dialog', async () => {
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Delete'))
    expect(screen.getByText('Delete this member?')).toBeInTheDocument()
  })

  it('confirms delete and navigates', async () => {
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Delete'))
    const confirmBtn = screen.getByText('common.confirm')
    await user.click(confirmBtn)
    await waitFor(() => expect(mockMutateAsync).toHaveBeenCalled())
  })

  it('handles delete error', async () => {
    mockMutateAsync.mockRejectedValueOnce(new Error('Delete failed'))
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Delete'))
    const confirmBtn = screen.getByText('common.confirm')
    await user.click(confirmBtn)
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('Delete failed'))
  })

  it('handles delete non-Error', async () => {
    mockMutateAsync.mockRejectedValueOnce('str err')
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Delete'))
    const confirmBtn = screen.getByText('common.confirm')
    await user.click(confirmBtn)
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('Failed to delete member'))
  })

  it('cancels delete', async () => {
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Delete'))
    const cancelBtn = screen.getByText('common.cancel')
    await user.click(cancelBtn)
    expect(mockMutateAsync).not.toHaveBeenCalled()
  })
})
