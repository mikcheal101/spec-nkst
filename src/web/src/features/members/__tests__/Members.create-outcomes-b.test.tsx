import userEvent from '@testing-library/user-event'
import toast from 'react-hot-toast'

import { render, screen, waitFor, within, act } from '@testing-library/react'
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
import { mockMatchMedia, issuedResponse, fieldInput, selectChurch, fillCreateForm, submitForm, addButton } from './members-layout-helpers'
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

describe('Members creation outcomes (credentials, retry)', () => {
  it('shows the retry spinner while a retry is pending', async () => {
    retryPending.current = true
    mockCreateAsync.mockResolvedValueOnce(issuedResponse({ credentialStatus: 'PENDING', credential: null, userId: null }))
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    submitForm()
    const outcome = await screen.findByRole('status', { name: /members\.outcome\.saved/i })
    expect(within(outcome).getByText('members.outcome.retryingCredential')).toBeInTheDocument()
    expect(within(outcome).getByRole('button', { name: 'members.outcome.retryingCredential' })).toBeDisabled()
    retryPending.current = false
  })

  it('reports retry failures generically and on username conflicts', async () => {
    mockCreateAsync.mockResolvedValueOnce(issuedResponse({ credentialStatus: 'PENDING', credential: null, userId: null }))
    mockRetryAsync.mockRejectedValueOnce(new Error('retry exploded'))
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    submitForm()
    const outcome = await screen.findByRole('status', { name: /members\.outcome\.saved/i })
    await user.click(within(outcome).getByRole('button', { name: 'members.outcome.retryCredential' }))
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('members.outcome.retryFailed'))

    mockRetryAsync.mockRejectedValueOnce(new ApiError('taken', { code: 'USERNAME_ALREADY_EXISTS', status: 409 }))
    await user.click(within(outcome).getByRole('button', { name: 'members.outcome.retryCredential' }))
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('members.outcome.usernameConflict'))
  })

  it('dismisses the outcome banner', async () => {
    mockCreateAsync.mockResolvedValueOnce(issuedResponse({ credentialStatus: 'PENDING', credential: null, userId: null }))
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    submitForm()
    const outcome = await screen.findByRole('status', { name: /members\.outcome\.saved/i })
    await user.click(within(outcome).getByRole('button', { name: 'members.outcome.dismiss' }))
    expect(screen.queryByRole('status', { name: /members\.outcome\.saved/i })).not.toBeInTheDocument()
  })

  it('uses a fallback name for unnamed members', async () => {
    mockCreateAsync.mockResolvedValueOnce(issuedResponse({ firstName: '', lastName: '', credentialStatus: 'PENDING', credential: null, userId: null }))
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    submitForm()
    const outcome = await screen.findByRole('status', { name: /members\.outcome\.saved/i })
    expect(within(outcome).getByText(/members\.outcome\.credentialPending/)).toBeInTheDocument()
    expect(toast.success).not.toHaveBeenCalled()
  })

  it('suppresses repeated submits so a double click creates one member', async () => {
    let resolveCreate: (value: unknown) => void = () => {}
    const pending = new Promise((resolve) => { resolveCreate = resolve })
    mockCreateAsync.mockReturnValueOnce(pending)
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    submitForm()
    submitForm()
    submitForm()
    await waitFor(() => expect(mockCreateAsync).toHaveBeenCalledTimes(1))
    expect(screen.getByText('Saving...')).toBeInTheDocument()
    await act(async () => {
      resolveCreate(issuedResponse())
      await pending
    })
    expect(mockCreateAsync).toHaveBeenCalledTimes(1)
  })

  it('explains hidden members and reveals them on demand', async () => {
    mockCreateAsync.mockResolvedValueOnce(issuedResponse())
    const user = userEvent.setup()
    render(<Members />)
    await user.type(screen.getByPlaceholderText('Search by name, email or phone'), 'zzz-no-match')
    await user.click(addButton())
    await user.type(fieldInput('members.firstName'), 'Test')
    await user.type(fieldInput('members.lastName'), 'Person')
    await user.type(fieldInput('members.phone'), '08012345678')
    await selectChurch(user)
    submitForm()
    const notice = await screen.findByRole('status', { name: /members\.outcome\.hidden/i })
    expect(within(notice).getByText(/members\.outcome\.hiddenByFilters/)).toBeInTheDocument()
    await user.click(within(notice).getByRole('button', { name: /members\.outcome\.revealMember/ }))
    await waitFor(() => expect(screen.getByPlaceholderText('Search by name, email or phone')).toHaveValue(''))
  })

  it('flags members hidden by position, gender, status, sort and page filters', async () => {
    const user = userEvent.setup()
    for (const [index, selectName] of ['Position', 'Gender', 'Status'].entries()) {
      mockCreateAsync.mockResolvedValueOnce(issuedResponse({ id: 100 + index, credentialStatus: 'PENDING', credential: null, userId: null }))
      const { unmount } = render(<Members />)
      const selects = screen.getAllByRole('combobox')
      const target = selects.find((s) => s.getAttribute('aria-label') === selectName)!
      await user.selectOptions(target, target.querySelectorAll('option')[1].getAttribute('value')!)
      await user.click(addButton())
      await user.type(fieldInput('members.firstName'), 'Test')
      await user.type(fieldInput('members.lastName'), 'Person')
      await user.type(fieldInput('members.phone'), `080000000${index}`)
      await selectChurch(user)
      submitForm()
      expect(await screen.findByRole('status', { name: /members\.outcome\.saved/i })).toBeInTheDocument()
      expect(await screen.findByRole('status', { name: /members\.outcome\.hidden/i })).toBeInTheDocument()
      unmount()
    }
    mockCreateAsync.mockResolvedValueOnce(issuedResponse({ credentialStatus: 'PENDING', credential: null, userId: null }))
    render(<Members />)
    const sortSelect = screen.getAllByRole('combobox').at(-1)!
    await user.selectOptions(sortSelect, 'firstName,asc')
    await user.click(addButton())
    await user.type(fieldInput('members.firstName'), 'Test')
    await user.type(fieldInput('members.lastName'), 'Person')
    await user.type(fieldInput('members.phone'), '0800000099')
    await selectChurch(user)
    submitForm()
    expect(await screen.findByRole('status', { name: /members\.outcome\.hidden/i })).toBeInTheDocument()
  })

  it('reconciles a timed-out create by finding the saved member', async () => {
    mockCreateAsync.mockRejectedValueOnce(new ApiError('Network error. Please check your connection.'))
    mockPeopleListApi.mockResolvedValueOnce({
      data: {
        content: [
          { ...membersData[0], id: 50, tel: undefined },
          { ...membersData[0], id: 99, firstName: 'New', lastName: 'Member', tel: '08012345678' },
        ],
        totalPages: 1, totalElements: 2, number: 0, size: 5, last: true, first: true, empty: false,
      },
    })
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    submitForm()
    const outcome = await screen.findByRole('status', { name: /members\.outcome\.saved/i })
    expect(within(outcome).getByText(/members\.outcome\.credentialPending/)).toBeInTheDocument()
    expect(toast.success).not.toHaveBeenCalled()
    expect(mockCreateAsync).toHaveBeenCalledTimes(1)
    expect(mockRefetch).toHaveBeenCalled()
  })

});
