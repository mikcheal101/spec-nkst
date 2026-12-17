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

describe('Members form fields and church selection', () => {
  it('hides make admin button in form when no church selected', async () => {
    vi.mocked(usePeopleList).mockReturnValue({
      data: {
        content: [{ ...membersData[0], church: null }],
        totalPages: 1,
        totalElements: 1,
      },
      isLoading: false,
    } as any)
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => { expect(screen.getByText(/John/)).toBeInTheDocument() })
    const editBtn = document.querySelector('[data-tooltip="Edit"]') as HTMLButtonElement
    await user.click(editBtn)
    expect(screen.queryByText('Make Church Admin')).not.toBeInTheDocument()
  })

  it('opens admin from form make admin button', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => { expect(screen.getByText(/John/)).toBeInTheDocument() })
    const editBtn = document.querySelector('[data-tooltip="Edit"]') as HTMLButtonElement
    await user.click(editBtn)
    const makeAdminBtn = screen.getByText('Make Church Admin')
    await user.click(makeAdminBtn)
    expect(screen.getByTestId('confirm-dialog')).toBeInTheDocument()
  })

  it('fills middle name and address fields', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(screen.getByText('members.addMember'))
    const allInputs = document.querySelectorAll('.mf-input')
    const middleNameInput = Array.from(allInputs).find(el => {
      const label = el.closest('.mf-field')?.querySelector('.mf-label')
      return label?.textContent === 'Middle Name'
    })
    if (middleNameInput) await user.type(middleNameInput, 'M')
    const addressInput = Array.from(allInputs).find(el => {
      const label = el.closest('.mf-field')?.querySelector('.mf-label')
      return label?.textContent === 'Address'
    })
    if (addressInput) await user.type(addressInput, '123 Street')
  })

  it('fills email field', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(screen.getByText('members.addMember'))
    const allInputs = document.querySelectorAll('.mf-input')
    const emailInput = Array.from(allInputs).find(el => {
      const label = el.closest('.mf-field')?.querySelector('.mf-label')
      return label?.textContent?.includes('members.email')
    })
    if (emailInput) await user.type(emailInput, 'test@test.com')
  })

  it('changes gender select', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(screen.getByText('members.addMember'))
    const allInputs = document.querySelectorAll('.mf-input')
    const genderSelect = Array.from(allInputs).find(el => el.tagName === 'SELECT') as HTMLSelectElement
    if (genderSelect) await user.selectOptions(genderSelect, 'Male')
  })

  it('changes church selection through the combobox', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(screen.getByText('members.addMember'))
    const combobox = screen.getByRole('combobox', { name: /members\.churchSearch\.label/ })
    await user.click(combobox)
    await user.click(screen.getByRole('option', { name: /Test Church/ }))
    expect(combobox).toHaveValue('Test Church')
  })

  it('clicks specific page number buttons', async () => {
    vi.mocked(usePeopleList).mockReturnValue({
      data: {
        content: membersData,
        totalPages: 3,
        totalElements: 36,
      },
      isLoading: false,
    } as any)
    render(<Members />)
    const page2 = screen.getByText('2')
    fireEvent.click(page2)
    const page3 = screen.getByText('3')
    fireEvent.click(page3)
    fireEvent.click(screen.getByText('1'))
  })

  it('renders admin badge text for admin users in table', async () => {
    render(<Members />)
    await waitFor(() => { expect(screen.getByText(/Jane/)).toBeInTheDocument() })
    const badges = screen.getAllByText('Admin')
    expect(badges.length).toBeGreaterThanOrEqual(1)
  })

  it('shows church combobox with options in form', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(screen.getByText('members.addMember'))
    const combobox = screen.getByRole('combobox', { name: /members\.churchSearch\.label/ })
    expect(combobox).toBeInTheDocument()
    await user.click(combobox)
    expect(within(screen.getByRole('listbox')).getAllByRole('option')).toHaveLength(2)
  })

  it('shows middleName field with default empty value', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(screen.getByText('members.addMember'))
    const allInputs = document.querySelectorAll('.mf-input')
    const middleNameInput = Array.from(allInputs).find(el => {
      const label = el.closest('.mf-field')?.querySelector('.mf-label')
      return label?.textContent === 'Middle Name'
    }) as HTMLInputElement
    expect(middleNameInput).toBeInTheDocument()
    expect(middleNameInput.value).toBe('')
  })

  it('fills email in edit form', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => { expect(screen.getByText(/John/)).toBeInTheDocument() })
    const editBtn = document.querySelector('[data-tooltip="Edit"]') as HTMLButtonElement
    await user.click(editBtn)
    const allInputs = document.querySelectorAll('.mf-input')
    const emailInput = Array.from(allInputs).find(el => {
      const label = el.closest('.mf-field')?.querySelector('.mf-label')
      return label?.textContent?.includes('members.email')
    }) as HTMLInputElement
    expect(emailInput).toBeInTheDocument()
    expect(emailInput.value).toBe('john@test.com')
  })

});
