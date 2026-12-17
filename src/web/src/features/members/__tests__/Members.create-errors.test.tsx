import userEvent from '@testing-library/user-event'
import toast from 'react-hot-toast'

import { render, screen, waitFor } from '@testing-library/react'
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
import { mockMatchMedia, issuedResponse, fieldInput, fillCreateForm, submitForm } from './members-layout-helpers'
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

describe('Members create failure mapping', () => {
  it('reports unexpected failures for non-timeout, non-error rejections', async () => {
    mockCreateAsync.mockRejectedValueOnce({})
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    submitForm()
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('members.outcome.unexpected'))

    mockCreateAsync.mockRejectedValueOnce({ status: 500, message: 'timeout while saving' } as any)
    submitForm()
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('members.outcome.unexpected'))

    mockCreateAsync.mockRejectedValueOnce(null)
    submitForm()
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('members.outcome.unexpected'))
  })

  it('reports an actionable phone conflict without a success notification', async () => {
    mockCreateAsync.mockRejectedValueOnce(new ApiError('conflict', { status: 409, code: 'MEMBER_PHONE_CONFLICT' }))
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    submitForm()
    await waitFor(() => expect(toast.error).toHaveBeenCalledTimes(1))
    expect(vi.mocked(toast.error).mock.calls[0][0]).toContain('members.outcome.phoneConflict')
    expect(toast.success).not.toHaveBeenCalled()
    expect(fieldInput('members.phone')).toHaveValue('08012345678')
  })

  it('reports username, security-state and provisioning failures', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    mockCreateAsync.mockRejectedValueOnce(new ApiError('taken', { code: 'USERNAME_ALREADY_EXISTS', status: 409 }))
    submitForm()
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('members.outcome.usernameConflict'))

    mockCreateAsync.mockRejectedValueOnce(new ApiError('state', { code: 'AUTH_SECURITY_STATE_REQUIRED', status: 400 }))
    submitForm()
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('members.outcome.securityStateRequired'))

    mockCreateAsync.mockRejectedValueOnce(new ApiError('prov', { code: 'CREDENTIAL_PROVISIONING_FAILED', status: 500 }))
    submitForm()
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('members.outcome.credentialProvisioningFailed'))
  })

  it('reports authorization and unexpected create failures', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    mockCreateAsync.mockRejectedValueOnce(new ApiError('Forbidden', { status: 403 }))
    submitForm()
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('members.outcome.notAuthorized'))

    mockCreateAsync.mockRejectedValueOnce(new Error('Create failed'))
    submitForm()
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('members.outcome.unexpected'))

    mockCreateAsync.mockRejectedValueOnce('string err')
    submitForm()
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('members.outcome.unexpected'))
  })

  it('maps server church rejections on create without raw causes', async () => {
    mockCreateAsync.mockRejectedValueOnce(new ApiError('MEMBER_CHURCH_REQUIRED', { code: 'MEMBER_CHURCH_REQUIRED', status: 400 }))
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    submitForm()
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('members.churchRequired'))
    expect(toast.error).not.toHaveBeenCalled()

    mockCreateAsync.mockRejectedValueOnce(new ApiError('The selected church is not active', { code: 'MEMBER_CHURCH_INACTIVE', status: 400 }))
    submitForm()
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('members.churchInactive'))
    expect(toast.error).not.toHaveBeenCalled()
  })

  it('submits without a cached refetch function', async () => {
    mockPeopleList.mockReturnValue({ data: { content: membersData, totalPages: 2, totalElements: 24 }, isLoading: false } as any)
    mockCreateAsync.mockResolvedValueOnce(issuedResponse({ credentialStatus: 'PENDING', credential: null, userId: null }))
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    submitForm()
    await screen.findByRole('status', { name: /members\.outcome\.saved/i })
  })

  it('leaves blank create fields untouched when no values are given', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user, { firstName: '', lastName: '', phone: '' })
    expect(screen.getByText('members.addMember', { selector: 'h3' })).toBeInTheDocument()
    expect(fieldInput('members.firstName')).toHaveValue('')
    expect(fieldInput('members.lastName')).toHaveValue('')
    expect(fieldInput('members.phone')).toHaveValue('')
  })
})

