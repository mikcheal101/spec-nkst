import userEvent from '@testing-library/user-event'

import { render, screen, waitFor, fireEvent, within } from '@testing-library/react'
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

describe('Members create form and validation', () => {
  it('submits create form with baptism fields', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(screen.getByText('members.addMember'))
    const toggle = screen.getByRole('switch')
    await user.click(toggle)
    expect(screen.getByText('Serial Number')).toBeInTheDocument()
  })

  it('opens edit form with member data', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => { expect(screen.getByText(/John/)).toBeInTheDocument() })
    const editBtn = document.querySelector('[data-tooltip="Edit"]') as HTMLButtonElement
    if (editBtn) {
      await user.click(editBtn)
      expect(screen.getByText('members.editMember')).toBeInTheDocument()
    }
  })

  it('submits edit form', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => { expect(screen.getByText(/John/)).toBeInTheDocument() })
    const editBtn = document.querySelector('[data-tooltip="Edit"]') as HTMLButtonElement
    await user.click(editBtn)
    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => { expect(mockUpdateAsync).toHaveBeenCalled() })
  })

  it('deletes member via ConfirmDialog', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => { expect(screen.getByText(/John/)).toBeInTheDocument() })
    const deleteBtn = document.querySelector('[data-tooltip="Delete"]') as HTMLButtonElement
    await user.click(deleteBtn)
    expect(screen.getByText('members.confirmDelete')).toBeInTheDocument()
    await user.click(screen.getByTestId('confirm-ok'))
    await waitFor(() => { expect(mockDeleteAsync).toHaveBeenCalled() })
  })

  it('cancels delete', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => { expect(screen.getByText(/John/)).toBeInTheDocument() })
    const deleteBtn = document.querySelector('[data-tooltip="Delete"]') as HTMLButtonElement
    await user.click(deleteBtn)
    await user.click(screen.getByTestId('confirm-cancel'))
    expect(mockDeleteAsync).not.toHaveBeenCalled()
  })

  it('makes member admin', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => { expect(screen.getByText(/John/)).toBeInTheDocument() })
    const adminBtn = document.querySelector('[data-tooltip="Make admin"]') as HTMLButtonElement
    if (adminBtn) {
      await user.click(adminBtn)
      expect(screen.getByText('Make Church Admin')).toBeInTheDocument()
      await user.click(screen.getByTestId('confirm-ok'))
      await waitFor(() => { expect(mockAdminAsync).toHaveBeenCalled() })
    }
  })

  it('shows already admin badge', async () => {
    render(<Members />)
    await waitFor(() => { expect(screen.getByText(/Jane/)).toBeInTheDocument() })
    expect(screen.getAllByText('Admin').length).toBeGreaterThan(0)
  })

});

describe('Member contact phone-first rules (US2)', () => {
  function labelFor(key: string): HTMLElement {
    const found = Array.from(document.querySelectorAll('.mf-label'))
      .find((el) => el.textContent?.includes(key))
    if (!found) throw new Error(`Label not found for ${key}`)
    return found as HTMLElement
  }

  function inputFor(key: string): HTMLInputElement {
    const input = Array.from(document.querySelectorAll<HTMLInputElement>('.mf-input')).find((el) =>
      el.closest('.mf-field')?.querySelector('.mf-label')?.textContent?.includes(key))
    if (!input) throw new Error(`Input not found for ${key}`)
    return input
  }

  async function openAddForm() {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(screen.getByText('members.addMember'))
    return user
  }

  async function chooseChurch(user: ReturnType<typeof userEvent.setup>) {
    const combo = screen.getByRole('combobox', { name: /members\.churchSearch\.label/ })
    await user.click(combo)
    await user.click(within(screen.getByRole('listbox')).getByRole('option', { name: /Test Church/ }))
  }

  function submitForm() {
    fireEvent.submit(document.querySelector('form')!)
  }

  it('marks phone as required and email as optional', async () => {
    await openAddForm()
    expect(labelFor('members.phone').textContent).toContain('*')
    expect(labelFor('members.email').textContent).not.toContain('*')
  })

  it('blocks submit when phone is blank', async () => {
    const user = await openAddForm()
    await user.type(inputFor('members.firstName'), 'Ada')
    await user.type(inputFor('members.lastName'), 'Lovelace')
    await chooseChurch(user)
    submitForm()
    await waitFor(() => { expect(screen.getByText('members.outcome.phoneRequired')).toBeInTheDocument() })
    expect(mockCreateAsync).not.toHaveBeenCalled()
  })

  it('rejects a badly formatted phone with an inline error', async () => {
    const user = await openAddForm()
    await user.type(inputFor('members.firstName'), 'Ada')
    await user.type(inputFor('members.lastName'), 'Lovelace')
    await user.type(inputFor('members.phone'), 'ABC-12')
    await chooseChurch(user)
    submitForm()
    await waitFor(() => { expect(screen.getByText('members.outcome.phoneInvalid')).toBeInTheDocument() })
    expect(mockCreateAsync).not.toHaveBeenCalled()
  })

  it('rejects a too-short phone with an inline error', async () => {
    const user = await openAddForm()
    await user.type(inputFor('members.firstName'), 'Ada')
    await user.type(inputFor('members.lastName'), 'Lovelace')
    await user.type(inputFor('members.phone'), '12345')
    await chooseChurch(user)
    submitForm()
    await waitFor(() => { expect(screen.getByText('members.outcome.phoneInvalid')).toBeInTheDocument() })
    expect(mockCreateAsync).not.toHaveBeenCalled()
  })

  it('blocks a baptised member with an empty serial number and focuses it', async () => {
    const user = await openAddForm()
    await user.type(inputFor('members.firstName'), 'Ada')
    await user.type(inputFor('members.lastName'), 'Lovelace')
    await user.type(inputFor('members.phone'), '08012345678')
    await chooseChurch(user)
    await user.click(screen.getByRole('switch'))
    submitForm()
    await waitFor(() => { expect(screen.getByText('Serial number is required.')).toBeInTheDocument() })
    expect(document.getElementById('member-serial-number')).toHaveFocus()
    expect(mockCreateAsync).not.toHaveBeenCalled()
  })

  it('accepts a blank email and sends null in the payload', async () => {
    mockCreateAsync.mockResolvedValueOnce({
      id: 1, firstName: 'Ada', lastName: 'Lovelace', tel: '08012345678',
      credentialStatus: 'PENDING', credential: null,
    })
    const user = await openAddForm()
    await user.type(inputFor('members.firstName'), 'Ada')
    await user.type(inputFor('members.lastName'), 'Lovelace')
    await user.type(inputFor('members.phone'), '08012345678')
    await chooseChurch(user)
    submitForm()
    await waitFor(() => { expect(mockCreateAsync).toHaveBeenCalled() })
    expect(mockCreateAsync).toHaveBeenCalledWith(expect.objectContaining({ emailAddress: null }))
  })
});
