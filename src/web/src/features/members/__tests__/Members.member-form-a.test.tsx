import userEvent from '@testing-library/user-event'
import toast from 'react-hot-toast'

import { render, screen, waitFor, fireEvent } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import toast from 'react-hot-toast'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({
    t: (key: string, opts?: Record<string, unknown>) =>
      opts && Object.keys(opts).length
        ? `${key}:${Object.entries(opts).map(([k, v]) => `${k}=${String(v)}`).join(',')}`
        : key,
    i18n: { language: 'en', changeLanguage: vi.fn() },
  }),
  Trans: ({ children }: any) => children,
}))

const mockNavigate = vi.fn()
const shared = vi.hoisted(() => ({
  searchParams: new URLSearchParams(),
  setSearchParams: vi.fn(),
  auth: null as any,
  defaultAuth: () => ({
    user: { username: 'admin', permissions: [], churchId: '1', roles: ['ADMIN'] } as any,
    login: vi.fn(), logout: vi.fn(), loading: false, refreshPermissions: vi.fn(),
    hasPermission: () => true,
  }),
  createAsync: vi.fn(),
  updateAsync: vi.fn(),
  deleteAsync: vi.fn(),
  adminAsync: vi.fn(),
  retryAsync: vi.fn(),
  refetch: vi.fn(),
  peopleList: vi.fn(),
  useChurch: vi.fn(),
  peopleListApi: vi.fn(),
  createPending: { current: false },
  updatePending: { current: false },
  deletePending: { current: false },
  adminPending: { current: false },
  retryPending: { current: false },
  scopeProbe: { totalElements: 1 },
}))
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return { ...actual, useNavigate: () => mockNavigate, useParams: () => ({ id: '1' }), useSearchParams: () => [shared.searchParams, shared.setSearchParams] }
})
vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn(), dismiss: vi.fn() } }))

vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => shared.auth ?? shared.defaultAuth(),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))

const membersData = [
  { id: 1, firstName: 'John', lastName: 'Doe', middleName: 'M', emailAddress: 'john@test.com', tel: '1234567', gender: 'Male', address: '123 St', baptised: true, admin: false, church: { id: 1, name: 'Test Church' }, baptismRecord: { serialNumber: 101, dateOfBaptism: '2015-06-20', worshipCenter: 'Main Hall', baptizedBy: 'Pastor James', bibleVerse: 'John 3:16', remark: 'First baptism' } },
  { id: 2, firstName: 'Jane', lastName: 'Smith', middleName: '', emailAddress: 'jane@test.com', tel: '9876543', gender: 'Female', address: '456 Ave', baptised: false, admin: true, church: { id: 2, name: 'Other Church' }, baptismRecord: null },
]

const mockCreateAsync = shared.createAsync
const mockUpdateAsync = shared.updateAsync
const mockDeleteAsync = shared.deleteAsync
const mockAdminAsync = shared.adminAsync
const mockRetryAsync = shared.retryAsync
const mockRefetch = shared.refetch
const mockPeopleList = shared.peopleList
const mockUseChurch = shared.useChurch
const createPending = shared.createPending
const updatePending = shared.updatePending
const deletePending = shared.deletePending
const adminPending = shared.adminPending
const retryPending = shared.retryPending
const scopeProbe = shared.scopeProbe

vi.mock('../../../hooks/usePeople', () => ({
  usePeopleList: shared.peopleList,
  useCreatePerson: () => ({ mutateAsync: shared.createAsync, isPending: shared.createPending.current }),
  useUpdatePerson: () => ({ mutateAsync: shared.updateAsync, isPending: shared.updatePending.current }),
  useDeletePerson: () => ({ mutateAsync: shared.deleteAsync, isPending: shared.deletePending.current }),
  useMakeChurchAdmin: () => ({ mutateAsync: shared.adminAsync, isPending: shared.adminPending.current }),
  useRetryMemberCredential: () => ({ mutateAsync: shared.retryAsync, isPending: shared.retryPending.current }),
}))

const churches = [
  { id: 1, name: 'Test Church', address: '1 Test Way' },
  { id: 2, name: 'Other Church', address: '2 Other Way' },
]

vi.mock('../../../hooks/useChurches', () => ({
  useChurches: () => ({ data: shared.scopeProbe }),
  useChurchSearch: vi.fn(() => ({
    churches, totalElements: churches.length, isLoading: false, isError: false, error: null,
    hasNextPage: false, isFetchingNextPage: false, fetchNextPage: vi.fn(), refetch: vi.fn(),
  })),
  useChurch: shared.useChurch,
  useAllChurches: vi.fn(() => ({ data: { content: churches } })),
}))

vi.mock('../../../services/api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../../services/api')>()
  return { ...actual, peopleApi: { ...actual.peopleApi, list: vi.fn() } }
})

import Members from '../components/MembersPage'
import { ApiError } from '../../../shared/utils/error'
import { peopleApi } from '../../../services/api'

const mockPeopleListApi = vi.mocked(peopleApi.list)
import { mockMatchMedia, renderPopulated, fieldInput, submitForm, addButton } from './members-layout-helpers'
function defaultListReturn(content: any = membersData, totalPages = 2, totalElements = 24) {
  return { data: { content, totalPages, totalElements }, isLoading: false, refetch: mockRefetch } as any
}

beforeEach(() => {
  vi.clearAllMocks()
  mockNavigate.mockClear()
  shared.setSearchParams.mockClear()
  shared.searchParams = new URLSearchParams()
  mockMatchMedia(false)
  shared.auth = null
  scopeProbe.totalElements = 1
  mockUseChurch.mockReturnValue({ data: null, isLoading: false })
  mockPeopleList.mockReturnValue(defaultListReturn())
  mockCreateAsync.mockReset().mockResolvedValue(undefined)
  mockUpdateAsync.mockReset().mockResolvedValue(undefined)
  mockDeleteAsync.mockReset().mockResolvedValue(undefined)
  mockAdminAsync.mockReset().mockResolvedValue(undefined)
  mockRetryAsync.mockReset().mockResolvedValue(undefined)
  mockRefetch.mockReset().mockResolvedValue(undefined)
  mockPeopleListApi.mockReset()
  createPending.current = false
  updatePending.current = false
  deletePending.current = false
  adminPending.current = false
  retryPending.current = false
  document.body.style.overflow = ''
  if (!('scrollIntoView' in HTMLElement.prototype)) {
    // jsdom default: no scrollIntoView; leave as is
  }
})

describe('Members add/edit form (open, save, guards)', () => {
  it('opens the create form and closes it via cancel', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    expect(screen.getByText('members.addMember', { selector: 'h3' })).toBeInTheDocument()
    expect(screen.getByText('Non-Communicant Member')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: /common\.cancel/ }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })

  it('opens the edit form with member data and baptism badge', async () => {
    const user = userEvent.setup()
    await renderPopulated()
    await user.click(document.querySelector('[data-tooltip="Edit"]')!)
    expect(screen.getByText('members.editMember')).toBeInTheDocument()
    expect(screen.getByText('Communicant Member')).toBeInTheDocument()
    expect(fieldInput('members.firstName')).toHaveValue('John')
    expect(fieldInput('members.email')).toHaveValue('john@test.com')
  })

  it('reports a clear error when a form field label is missing', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    expect(screen.getByText('members.addMember', { selector: 'h3' })).toBeInTheDocument()
    expect(() => fieldInput('no.such.label')).toThrow('Input not found for no.such.label')
  })

  it('opens the edit form for a member without a middle name', async () => {
    const user = userEvent.setup()
    await renderPopulated()
    const editButtons = document.querySelectorAll('[data-tooltip="Edit"]')
    await user.click(editButtons[1])
    expect(screen.getByText('members.editMember')).toBeInTheDocument()
  })

  it('opens the edit form for a member without contact details', async () => {
    mockPeopleList.mockReturnValue(defaultListReturn([
      { id: 9, firstName: 'No', lastName: 'Contact', middleName: '', emailAddress: '', tel: '', gender: 'Male', address: '', baptised: false, admin: false, church: null, baptismRecord: null },
    ], 1, 1))
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => expect(screen.getByText('No Contact')).toBeInTheDocument())
    await user.click(document.querySelector('[data-tooltip="Edit"]')!)
    expect(screen.getByText('members.editMember')).toBeInTheDocument()
    expect(fieldInput('members.email')).toHaveValue('')
    expect(fieldInput('members.phone')).toHaveValue('')
  })

  it('edits a member without a baptism record', async () => {
    mockPeopleList.mockReturnValue(defaultListReturn([
      { ...membersData[0], church: null, baptismRecord: null, baptised: false },
    ], 1, 1))
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => expect(screen.getByText(/John/)).toBeInTheDocument())
    await user.click(document.querySelector('[data-tooltip="Edit"]')!)
    expect(screen.getByText('members.editMember')).toBeInTheDocument()
    expect(screen.queryByText('Make Church Admin')).not.toBeInTheDocument()
  })

  it('submits the edit form successfully', async () => {
    const user = userEvent.setup()
    await renderPopulated()
    await user.click(document.querySelector('[data-tooltip="Edit"]')!)
    submitForm()
    await waitFor(() => expect(mockUpdateAsync).toHaveBeenCalled())
    expect(toast.success).toHaveBeenCalledWith('members.updateSuccess')
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })

  it('blocks an edit without a church and focuses the selector', async () => {
    mockPeopleList.mockReturnValue(defaultListReturn([
      { ...membersData[0], church: null, baptismRecord: null },
    ], 1, 1))
    render(<Members />)
    await waitFor(() => expect(screen.getByText(/John/)).toBeInTheDocument())
    fireEvent.click(document.querySelector('[data-tooltip="Edit"]')!)
    submitForm()
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('members.churchRequired'))
    expect(mockUpdateAsync).not.toHaveBeenCalled()
    expect(screen.getByRole('combobox', { name: /members\.churchSearch\.label/ })).toHaveFocus()
  })

  it('maps an edit church-required rejection to the selector', async () => {
    mockUpdateAsync.mockRejectedValueOnce(new ApiError('MEMBER_CHURCH_REQUIRED', { code: 'MEMBER_CHURCH_REQUIRED', status: 400 }))
    const user = userEvent.setup()
    await renderPopulated()
    await user.click(document.querySelector('[data-tooltip="Edit"]')!)
    submitForm()
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('members.churchRequired'))
    expect(toast.error).not.toHaveBeenCalled()
  })

  it('maps an edit inactive-church rejection to the selector', async () => {
    mockUpdateAsync.mockRejectedValueOnce(new ApiError('The selected church is not active', { code: 'MEMBER_CHURCH_INACTIVE', status: 400 }))
    const user = userEvent.setup()
    await renderPopulated()
    await user.click(document.querySelector('[data-tooltip="Edit"]')!)
    submitForm()
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('members.churchInactive'))
    expect(toast.error).not.toHaveBeenCalled()
  })

});
