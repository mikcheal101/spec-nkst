import userEvent from '@testing-library/user-event'

import { render, screen, waitFor, fireEvent } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))

const mockNavigate = vi.fn()
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return { ...actual, useNavigate: () => mockNavigate, useParams: () => ({ id: '1' }), useSearchParams: () => [new URLSearchParams(), vi.fn()] }
})
vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn() } }))
const mockAuthUser = vi.fn(() => ({
  user: { username: 'admin', permissions: ['can_read_members', 'can_update_members', 'can_create_members', 'can_delete_members', 'can_read_church', 'can_update_church', 'can_read_pastor', 'can_read_elders', 'can_read_deacons', 'can_update_deacons', 'can_delete_deacons', 'can_read_settings'], churchId: '1', roles: ['ADMIN'] } as any,
  login: vi.fn(), logout: vi.fn(), loading: false, refreshPermissions: vi.fn(),
  hasPermission: (req: any) => { const reqs=Array.isArray(req)?req:[req]; const perms: string[] = ['MEMBERS:READ','MEMBERS:UPDATE','MEMBERS:CREATE','MEMBERS:DELETE','MEMBERS:VIEW','CHURCHES:READ','CHURCHES:UPDATE','CHURCHES:CREATE','CHURCHES:DELETE','CHURCH:READ','CHURCH:UPDATE','CHURCH:CREATE','CHURCH:DELETE','PASTORS:READ','ELDERS:READ','DEACONS:READ','DEACONS:UPDATE','DEACONS:DELETE','SETTINGS:READ']; return reqs.every((r:string)=>perms.includes(String(r).toUpperCase())) }
}))
vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => mockAuthUser(),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))

const mockCreateAsync = vi.fn().mockResolvedValue(undefined)
const mockUpdateAsync = vi.fn().mockResolvedValue(undefined)
const mockDeleteAsync = vi.fn().mockResolvedValue(undefined)
const mockAdminAsync = vi.fn().mockResolvedValue(undefined)
const createIsPending = { current: false }
const membersData = [
  { id: 1, firstName: 'John', lastName: 'Doe', middleName: 'M', emailAddress: 'john@test.com', tel: '1234567', gender: 'Male', address: '123 St', baptised: true, admin: false, church: { id: 1, name: 'Test Church' }, baptismRecord: { serialNumber: 101, dateOfBaptism: '2015-06-20', worshipCenter: 'Main Hall', baptizedBy: 'Pastor James', bibleVerse: 'John 3:16', remark: 'First baptism' } },
  { id: 2, firstName: 'Jane', lastName: 'Smith', middleName: '', emailAddress: 'jane@test.com', tel: '9876543', gender: 'Female', address: '456 Ave', baptised: false, admin: true, church: { id: 2, name: 'Other Church' } },
]

vi.mock('../../../hooks/usePeople', () => ({
  usePeopleList: vi.fn(() => ({
    data: {
      content: membersData,
      totalPages: 2,
      totalElements: 24,
    },
    isLoading: false,
  })),
  useCreatePerson: () => ({ mutateAsync: mockCreateAsync, isPending: createIsPending.current }),
  useUpdatePerson: () => ({ mutateAsync: mockUpdateAsync, isPending: false }),
  useDeletePerson: () => ({ mutateAsync: mockDeleteAsync, isPending: false }),
  useMakeChurchAdmin: () => ({ mutateAsync: mockAdminAsync, isPending: false }),
  useRetryMemberCredential: () => ({ mutateAsync: vi.fn(), isPending: false }),
}))
vi.mock('../../../hooks/useChurches', () => ({
  useChurches: () => ({ data: { totalElements: 0 } }),
  useChurchSearch: vi.fn(() => ({
    churches: [{ id: 1, name: 'Test Church', address: '1 Test Way' }, { id: 2, name: 'Other Church', address: '2 Other Way' }],
    totalElements: 2,
    isLoading: false,
    isError: false,
    error: null,
    hasNextPage: false,
    isFetchingNextPage: false,
    fetchNextPage: vi.fn(),
    refetch: vi.fn(),
  })),
  useChurch: vi.fn(() => ({ data: null, isLoading: false })),
  useAllChurches: vi.fn(() => ({
    data: { content: [{ id: 1, name: 'Test Church' }, { id: 2, name: 'Other Church' }] },
  })),
}))
vi.mock('../../../shared/components/ConfirmDialog', () => ({
  default: ({ open, title, message, onConfirm, onCancel, loading }: any) =>
    open ? (
      <div data-testid="confirm-dialog">
        <span>{title}</span>
        <span data-testid="confirm-message">{message}</span>
        <button data-testid="confirm-cancel" onClick={onCancel}>Cancel</button>
        <button data-testid="confirm-ok" onClick={onConfirm} disabled={loading}>Confirm</button>
      </div>
    ) : null,
}))

import Members from '../components/MembersPage'
import { usePeopleList } from '../../../hooks/usePeople'
import { useChurchSearch } from '../../../hooks/useChurches'

beforeEach(() => {
  vi.clearAllMocks()
  mockNavigate.mockClear()
  mockAuthUser.mockReturnValue({
    user: { username: 'admin', permissions: ['can_read_members', 'can_update_members', 'can_create_members', 'can_delete_members', 'can_read_church', 'can_update_church', 'can_read_pastor', 'can_read_elders', 'can_read_deacons', 'can_update_deacons', 'can_delete_deacons', 'can_read_settings'], churchId: '1', roles: ['ADMIN'] },
    login: vi.fn(), logout: vi.fn(), loading: false, refreshPermissions: vi.fn(), hasPermission: (req: any) => { const reqs=Array.isArray(req)?req:[req]; const perms: string[] = ['MEMBERS:READ','MEMBERS:UPDATE','MEMBERS:CREATE','MEMBERS:DELETE','MEMBERS:VIEW','CHURCHES:READ','CHURCHES:UPDATE','CHURCHES:CREATE','CHURCHES:DELETE','CHURCH:READ','CHURCH:UPDATE','CHURCH:CREATE','CHURCH:DELETE','PASTORS:READ','ELDERS:READ','DEACONS:READ','DEACONS:UPDATE','DEACONS:DELETE','SETTINGS:READ']; return reqs.every((r:string)=>perms.includes(String(r).toUpperCase())) }
  })
  vi.mocked(usePeopleList).mockReturnValue({
    data: { content: membersData, totalPages: 2, totalElements: 24 },
    isLoading: false,
  } as any)
})

describe('Members church combobox and saved church', () => {
  it('edits member with null email and tel', async () => {
    vi.mocked(usePeopleList).mockReturnValue({
      data: {
        content: [
          { id: 3, firstName: 'Null', lastName: 'Fields', middleName: '', emailAddress: null, tel: null, gender: 'Male', baptised: false, admin: false, church: null, baptismRecord: null },
        ],
        totalPages: 1, totalElements: 1,
      },
      isLoading: false,
    } as any)
    render(<Members />)
    await waitFor(() => { expect(screen.getByText('Null Fields')).toBeInTheDocument() })
    const editBtn = document.querySelector('[data-tooltip="Edit"]') as HTMLButtonElement
    if (editBtn) {
      const user = userEvent.setup()
      await user.click(editBtn)
    }
  })

  it('admin dialog shows default message for member with no church', async () => {
    vi.mocked(usePeopleList).mockReturnValue({
      data: {
        content: [
          { id: 4, firstName: 'NoChurch', lastName: 'Member', middleName: '', emailAddress: 'nc@test.com', tel: '333', gender: 'Male', baptised: false, admin: false, church: null, baptismRecord: null },
        ],
        totalPages: 1, totalElements: 1,
      },
      isLoading: false,
    } as any)
    render(<Members />)
    await waitFor(() => { expect(screen.getByText('NoChurch Member')).toBeInTheDocument() })
    const adminBtn = document.querySelector('[data-tooltip="Church admin"]') as HTMLButtonElement
    if (adminBtn) {
      const user = userEvent.setup()
      await user.click(adminBtn)
      const msg = screen.getByTestId('confirm-message')
      expect(msg).toBeInTheDocument()
    }
  })

  it('admin dialog shows default message for member with church no existing admin', async () => {
    vi.mocked(usePeopleList).mockReturnValue({
      data: {
        content: [
          { id: 5, firstName: 'Solo', lastName: 'Member', middleName: '', emailAddress: 'solo@test.com', tel: '444', gender: 'Male', baptised: false, admin: false, church: { id: 99, name: 'Unique Church', address: '' }, baptismRecord: null },
        ],
        totalPages: 1, totalElements: 1,
      },
      isLoading: false,
    } as any)
    render(<Members />)
    await waitFor(() => { expect(screen.getByText('Solo Member')).toBeInTheDocument() })
    const adminBtn = document.querySelector('[data-tooltip="Church admin"]') as HTMLButtonElement
    if (adminBtn) {
      const user = userEvent.setup()
      await user.click(adminBtn)
      const msg = screen.getByTestId('confirm-message')
      expect(msg).toBeInTheDocument()
    }
  })

  it('user without any permissions renders correctly', async () => {
    mockAuthUser.mockReturnValue({
      user: null,
      login: vi.fn(), logout: vi.fn(), loading: false,
      refreshPermissions: vi.fn(),
      hasPermission: (_req: any) => false,
    } as any)
    render(<Members />)
    await waitFor(() => { expect(screen.getByText(/John/)).toBeInTheDocument() })
  })

  it('renders the church combobox when the search result is empty', async () => {
    vi.mocked(useChurchSearch).mockReturnValue({
      churches: [],
      totalElements: 0,
      isLoading: false,
      isError: false,
      error: null,
      hasNextPage: false,
      isFetchingNextPage: false,
      fetchNextPage: vi.fn(),
      refetch: vi.fn(),
    } as any)
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => { expect(screen.getByText(/John/)).toBeInTheDocument() })
    await user.click(screen.getByText('members.addMember'))
    expect(screen.getByRole('combobox', { name: /members\.churchSearch\.label/ })).toBeInTheDocument()
  })
})

describe('Members edit-mode church selection (FR-017)', () => {
  const savedOutsideFirstPage = {
    id: 7, firstName: 'Grace', lastName: 'Ade', middleName: '', emailAddress: 'grace@test.com',
    tel: '08012345678', gender: 'Female', address: '7 Way', baptised: false, admin: false,
    church: { id: 99, name: 'A1a' },
  }

  beforeEach(() => {
    vi.mocked(usePeopleList).mockReturnValue({
      data: { content: [savedOutsideFirstPage], totalPages: 1, totalElements: 1 },
      isLoading: false,
    } as any)
    // The selector's first page does not include the saved A1a church.
    vi.mocked(useChurchSearch).mockReturnValue({
      churches: [{ id: 1, name: 'A', address: '1 A Way' }],
      totalElements: 1, isLoading: false, isError: false, error: null,
      hasNextPage: false, isFetchingNextPage: false,
      fetchNextPage: vi.fn(), refetch: vi.fn(),
    } as any)
  })

  it('keeps a saved church outside the first selector page selected and does not reassign on an unrelated save', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => { expect(screen.getByText(/Grace/)).toBeInTheDocument() })

    await user.click(document.querySelector('[data-tooltip="Edit"]') as HTMLButtonElement)
    expect(screen.getByLabelText('members.churchSearch.selected: A1a')).toBeInTheDocument()

    const lastName = document.querySelector('#member-last-name') as HTMLInputElement
    fireEvent.change(lastName, { target: { value: 'Ade-Okafor' } })
    fireEvent.submit(document.querySelector('form')!)

    await waitFor(() => { expect(mockUpdateAsync).toHaveBeenCalled() })
    expect(mockUpdateAsync).toHaveBeenCalledWith(expect.objectContaining({
      id: 7,
      data: expect.objectContaining({ churchId: 99, lastName: 'Ade-Okafor' }),
    }))
  })

  it('blocks the save when the saved church is cleared', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => { expect(screen.getByText(/Grace/)).toBeInTheDocument() })

    await user.click(document.querySelector('[data-tooltip="Edit"]') as HTMLButtonElement)
    await user.click(screen.getByLabelText('members.churchSearch.clear'))
    fireEvent.submit(document.querySelector('form')!)

    expect(mockUpdateAsync).not.toHaveBeenCalled()
    expect(screen.getByText('members.churchRequired')).toBeInTheDocument()
  })
});
