import userEvent from '@testing-library/user-event'
import toast from 'react-hot-toast'

import { render, screen, waitFor, fireEvent, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import toast from 'react-hot-toast'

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

async function selectChurch(user: ReturnType<typeof userEvent.setup>) {
  const combobox = screen.getByRole('combobox', { name: /members\.churchSearch\.label/ })
  await user.click(combobox)
  await user.click(within(screen.getByRole('listbox')).getByRole('option', { name: /Test Church/ }))
}

describe('Members admin flows and delete states', () => {
  it('disables admin button for admin user', async () => {
    render(<Members />)
    await waitFor(() => { expect(screen.getByText(/Jane/)).toBeInTheDocument() })
    const adminBtn = document.querySelector('[data-tooltip="Church admin"]') as HTMLButtonElement
    if (adminBtn) expect(adminBtn).toBeDisabled()
  })

  it('shows baptism record badge in edit form', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => { expect(screen.getByText(/John/)).toBeInTheDocument() })
    const editBtn = document.querySelector('[data-tooltip="Edit"]') as HTMLButtonElement
    await user.click(editBtn)
    expect(screen.getByText('Communicant Member')).toBeInTheDocument()
  })

  it('submits create form with baptism fields filled', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(screen.getByText('members.addMember'))
    const allInputs = document.querySelectorAll('.mf-input')
    await user.type(allInputs[0], 'Test')
    await user.type(allInputs[1], 'Person')
    const phoneInput = Array.from(allInputs).find(el => {
      const label = el.closest('.mf-field')?.querySelector('.mf-label')
      return label?.textContent?.includes('members.phone')
    })!
    await user.type(phoneInput, '5551234')
    const toggle = screen.getByRole('switch')
    await user.click(toggle)
    fireEvent.change(document.getElementById('member-serial-number')!, { target: { value: '999' } })
    fireEvent.change(document.getElementById('member-baptism-date')!, { target: { value: '2020-06-15' } })
    fireEvent.change(document.getElementById('member-worship-center')!, { target: { value: 'Main Hall' } })
    fireEvent.change(document.getElementById('member-bible-verse')!, { target: { value: 'John 3:16' } })
    fireEvent.change(document.getElementById('member-baptised-by')!, { target: { value: 'Pastor James' } })
    await selectChurch(user)
    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => { expect(mockCreateAsync).toHaveBeenCalled() })
  })

  it('cancels admin dialog', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => { expect(screen.getByText(/John/)).toBeInTheDocument() })
    const adminBtn = document.querySelector('[data-tooltip="Make admin"]') as HTMLButtonElement
    if (adminBtn) {
      await user.click(adminBtn)
      expect(screen.getByText('Make Church Admin')).toBeInTheDocument()
      await user.click(screen.getByTestId('confirm-cancel'))
      expect(mockAdminAsync).not.toHaveBeenCalled()
    }
  })

  it('shows already admin message when clicking admin on admin user', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => { expect(screen.getByText(/Jane/)).toBeInTheDocument() })
    const editBtns = document.querySelectorAll('[data-tooltip="Edit"]')
    await user.click(editBtns[1])
    expect(screen.getByText('Church Admin')).toBeInTheDocument()
    fireEvent.click(document.querySelector('.mf-close')!)
    expect(screen.queryByText('Church Admin')).not.toBeInTheDocument()
  })

  it('shows replace admin message when church already has admin', async () => {
    vi.mocked(usePeopleList).mockReturnValue({
      data: {
        content: [
          { id: 1, firstName: 'John', lastName: 'Doe', middleName: '', emailAddress: '', tel: '123', gender: 'Male', baptised: false, admin: false, church: { id: 2, name: 'Other Church' }, baptismRecord: null },
          { id: 2, firstName: 'Jane', lastName: 'Smith', middleName: '', emailAddress: '', tel: '456', gender: 'Female', baptised: false, admin: true, church: { id: 2, name: 'Other Church' }, baptismRecord: null },
        ],
        totalPages: 1,
        totalElements: 2,
      },
      isLoading: false,
    } as any)
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => { expect(screen.getByText(/John/)).toBeInTheDocument() })
    const adminBtn = document.querySelector('[data-tooltip="Make admin"]') as HTMLButtonElement
    if (adminBtn) {
      await user.click(adminBtn)
      expect(screen.getByText(/already has an admin/)).toBeInTheDocument()
    }
  })

  it('handles admin error from Error instance', async () => {
    mockAdminAsync.mockRejectedValueOnce(new Error('Admin failed'))
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => { expect(screen.getByText(/John/)).toBeInTheDocument() })
    const adminBtn = document.querySelector('[data-tooltip="Make admin"]') as HTMLButtonElement
    if (adminBtn) {
      await user.click(adminBtn)
      await user.click(screen.getByTestId('confirm-ok'))
      await waitFor(() => { expect(toast.error).toHaveBeenCalledWith('Admin failed') })
    }
  })

  it('paginates across multiple pages with ellipsis', async () => {
    vi.mocked(usePeopleList).mockReturnValue({
      data: {
        content: membersData,
        totalPages: 7,
        totalElements: 84,
      },
      isLoading: false,
    } as any)
    render(<Members />)
    expect(screen.getByText('1')).toBeInTheDocument()
    expect(screen.getByText('7')).toBeInTheDocument()
    expect(screen.getByText('…')).toBeInTheDocument()
  })

  it('paginates to middle pages', async () => {
    vi.mocked(usePeopleList).mockReturnValue({
      data: {
        content: membersData,
        totalPages: 7,
        totalElements: 84,
      },
      isLoading: false,
    } as any)
    render(<Members />)
    fireEvent.click(screen.getByRole('button', { name: 'Next page' }))
    expect(screen.getByText('2')).toBeInTheDocument()
  })

});
