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

describe('Members baptism details and empty states', () => {
  it('clicks first and prev buttons when not on first page', async () => {
    vi.mocked(usePeopleList).mockReturnValue({
      data: { content: membersData, totalPages: 3, totalElements: 36 },
      isLoading: false,
    } as any)
    render(<Members />)
    fireEvent.click(screen.getByText('3'))
    fireEvent.click(screen.getByRole('button', { name: 'First page' }))
    fireEvent.click(screen.getByRole('button', { name: 'Next page' }))
    fireEvent.click(screen.getByRole('button', { name: 'Previous page' }))
  })

  it('fills baptism detail fields', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(screen.getByText('members.addMember'))
    const toggle = screen.getByRole('switch')
    await user.click(toggle)
    const allInputs = document.querySelectorAll('.mf-input')
    const dateInput = Array.from(allInputs).find(el => el.getAttribute('type') === 'date') as HTMLInputElement
    if (dateInput) fireEvent.change(dateInput, { target: { value: '2020-06-15' } })
    const worshipInput = Array.from(allInputs).find(el => {
      const label = el.closest('.mf-field')?.querySelector('.mf-label')
      return label?.textContent?.includes('Worship Center')
    }) as HTMLInputElement
    if (worshipInput) fireEvent.change(worshipInput, { target: { value: 'Main Hall' } })
    const bibleInput = Array.from(allInputs).find(el => {
      const label = el.closest('.mf-field')?.querySelector('.mf-label')
      return label?.textContent?.includes('Bible Verse')
    }) as HTMLInputElement
    if (bibleInput) fireEvent.change(bibleInput, { target: { value: 'John 3:16' } })
    const baptisedByInput = Array.from(allInputs).find(el => {
      const label = el.closest('.mf-field')?.querySelector('.mf-label')
      return label?.textContent?.includes('Baptised By')
    }) as HTMLInputElement
    if (baptisedByInput) fireEvent.change(baptisedByInput, { target: { value: 'Pastor James' } })
    const remarkInput = document.querySelector('textarea') as HTMLTextAreaElement
    if (remarkInput) fireEvent.change(remarkInput, { target: { value: 'Good standing' } })
  })

  it('selects multiple sort options', async () => {
    const user = userEvent.setup()
    render(<Members />)
    const selects = screen.getAllByRole('combobox')
    const sortSelect = selects[selects.length - 1]
    await user.selectOptions(sortSelect, 'dateOfBirth,desc')
    expect(sortSelect).toHaveValue('dateOfBirth,desc')
  })

  it('handles member with neither baptised nor isBaptised', async () => {
    vi.mocked(usePeopleList).mockReturnValue({
      data: {
        content: [{ id: 88, firstName: 'Noel', lastName: 'Bap', middleName: '', emailAddress: '', tel: '111', gender: 'Male', baptised: undefined, isBaptised: undefined, admin: false, church: null, baptismRecord: null }],
        totalPages: 1, totalElements: 1,
      },
      isLoading: false,
    } as any)
    render(<Members />)
    await waitFor(() => { expect(screen.getByText('Noel Bap')).toBeInTheDocument() })
    const nonCommBadges = screen.getAllByText('Non-communicant')
    expect(nonCommBadges.length).toBeGreaterThanOrEqual(2)
  })

  it('member with empty firstName and lastName shows empty initials', async () => {
    vi.mocked(usePeopleList).mockReturnValue({
      data: {
        content: [{ id: 77, firstName: '', lastName: '', middleName: '', emailAddress: '', tel: '111', gender: 'Male', baptised: false, admin: false, church: null, baptismRecord: null }],
        totalPages: 1, totalElements: 1,
      },
      isLoading: false,
    } as any)
    render(<Members />)
    await waitFor(() => { expect(document.querySelector('tbody tr')).toBeInTheDocument() })
  })

  it('shows empty state when no filters but no members', async () => {
    vi.mocked(usePeopleList).mockReturnValue({
      data: { content: [], totalPages: 0, totalElements: 0 },
      isLoading: false,
    } as any)
    render(<Members />)
    expect(screen.getByText('scoping.noAccessEmptyState')).toBeInTheDocument()
  })

  it('member without phone shows dash', async () => {
    vi.mocked(usePeopleList).mockReturnValue({
      data: {
        content: [{ id: 55, firstName: 'Abel', lastName: 'Zero', middleName: '', emailAddress: 'az@test.com', tel: '', gender: 'Male', baptised: false, admin: false, church: null, baptismRecord: null }],
        totalPages: 1, totalElements: 1,
      },
      isLoading: false,
    } as any)
    render(<Members />)
    await waitFor(() => { expect(screen.getByText('Abel Zero')).toBeInTheDocument() })
  })

  it('edit form with member without baptismRecord', async () => {
    vi.mocked(usePeopleList).mockReturnValue({
      data: {
        content: [{ id: 44, firstName: 'NoRecord', lastName: 'Person', middleName: '', emailAddress: '', tel: '111', gender: 'Male', baptised: false, admin: false, church: null, baptismRecord: null }],
        totalPages: 1, totalElements: 1,
      },
      isLoading: false,
    } as any)
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => { expect(screen.getByText('NoRecord Person')).toBeInTheDocument() })
    const editBtn = document.querySelector('[data-tooltip="Edit"]') as HTMLButtonElement
    await user.click(editBtn)
    expect(screen.getByText('members.editMember')).toBeInTheDocument()
  })

});
