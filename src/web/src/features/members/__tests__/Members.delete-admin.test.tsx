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
import { peopleApi } from '../../../services/api'

const mockPeopleListApi = vi.mocked(peopleApi.list)
import { mockMatchMedia, renderPopulated } from './members-layout-helpers'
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

describe('Members delete and admin flows', () => {
  it('deletes a member through the confirm dialog', async () => {
    const user = userEvent.setup()
    await renderPopulated()
    await user.click(document.querySelector('[data-tooltip="Delete"]')!)
    expect(screen.getByText('members.confirmDelete')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'common.confirm' }))
    await waitFor(() => expect(mockDeleteAsync).toHaveBeenCalledWith(1))
    expect(toast.success).toHaveBeenCalledWith('members.deleteSuccess')
    await waitFor(() => expect(screen.queryByText('members.confirmDelete')).not.toBeInTheDocument())
  })

  it('cancels the delete dialog', async () => {
    const user = userEvent.setup()
    await renderPopulated()
    await user.click(document.querySelector('[data-tooltip="Delete"]')!)
    await user.click(screen.getByRole('button', { name: /common\.cancel/ }))
    expect(mockDeleteAsync).not.toHaveBeenCalled()
  })

  it('reports delete failures with Error and fallback messages', async () => {
    mockDeleteAsync.mockRejectedValueOnce(new Error('gone'))
    const user = userEvent.setup()
    await renderPopulated()
    await user.click(document.querySelector('[data-tooltip="Delete"]')!)
    await user.click(screen.getByRole('button', { name: 'common.confirm' }))
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('gone'))

    mockDeleteAsync.mockRejectedValueOnce('str err')
    await user.click(screen.getByRole('button', { name: 'common.confirm' }))
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('Delete failed'))
  })

  it('disables the delete confirm while deletion is pending', async () => {
    deletePending.current = true
    const user = userEvent.setup()
    await renderPopulated()
    await user.click(document.querySelector('[data-tooltip="Delete"]')!)
    expect(screen.getByRole('button', { name: /common\.confirm/ })).toBeDisabled()
    deletePending.current = false
  })

  it('makes a member admin through the confirm dialog', async () => {
    const user = userEvent.setup()
    await renderPopulated()
    await user.click(document.querySelector('[data-tooltip="Make admin"]')!)
    expect(screen.getByText('Make Church Admin')).toBeInTheDocument()
    expect(screen.getByText(/Are you sure you want to make/)).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Make Admin' }))
    await waitFor(() => expect(mockAdminAsync).toHaveBeenCalledWith(1))
    expect(toast.success).toHaveBeenCalledWith('John Doe is now church admin')
  })

  it('cancels the admin dialog', async () => {
    const user = userEvent.setup()
    await renderPopulated()
    await user.click(document.querySelector('[data-tooltip="Make admin"]')!)
    await user.click(screen.getByRole('button', { name: /common\.cancel/ }))
    expect(mockAdminAsync).not.toHaveBeenCalled()
  })

  it('reports admin failures with Error and fallback messages', async () => {
    mockAdminAsync.mockRejectedValueOnce(new Error('Admin failed'))
    const user = userEvent.setup()
    await renderPopulated()
    await user.click(document.querySelector('[data-tooltip="Make admin"]')!)
    await user.click(screen.getByRole('button', { name: 'Make Admin' }))
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('Admin failed'))

    mockAdminAsync.mockRejectedValueOnce('str err')
    await user.click(screen.getByRole('button', { name: 'Make Admin' }))
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('Failed'))
  })

  it('disables admin actions while a promotion is pending', async () => {
    const user = userEvent.setup()
    const { rerender } = render(<Members />)
    await waitFor(() => expect(screen.getByText(/John/)).toBeInTheDocument())
    await user.click(document.querySelector('[data-tooltip="Make admin"]')!)
    expect(await screen.findByText('Make Church Admin')).toBeInTheDocument()
    const confirm = screen.getByRole('button', { name: 'Make Admin' })
    expect(confirm).not.toBeDisabled()
    adminPending.current = true
    rerender(<Members />)
    expect(screen.getByRole('button', { name: /Make Admin/ })).toBeDisabled()
    adminPending.current = false
  })

  it('warns when the church already has an admin', async () => {
    mockPeopleList.mockReturnValue(defaultListReturn([
      { id: 1, firstName: 'John', lastName: 'Doe', middleName: '', emailAddress: '', tel: '123', gender: 'Male', baptised: false, admin: false, church: { id: 2, name: 'Other Church' }, baptismRecord: null },
      { id: 2, firstName: 'Jane', lastName: 'Smith', middleName: '', emailAddress: '', tel: '456', gender: 'Female', baptised: false, admin: true, church: { id: 2, name: 'Other Church' }, baptismRecord: null },
    ], 1, 2))
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => expect(screen.getByText(/John/)).toBeInTheDocument())
    await user.click(document.querySelector('[data-tooltip="Make admin"]')!)
    expect(screen.getByText(/already has an admin/)).toBeInTheDocument()
  })

  it('describes the already-admin row when it becomes the dialog target', async () => {
    // A truthy non-boolean admin flag keeps the row shield enabled while still
    // selecting the already-admin message branch in the confirm dialog.
    mockPeopleList.mockReturnValue(defaultListReturn([
      { ...membersData[1], admin: 1 as unknown as boolean },
    ], 1, 1))
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => expect(screen.getByText(/Jane/)).toBeInTheDocument())
    await user.click(document.querySelector('[data-tooltip="Make admin"]')!)
    expect(await screen.findByText(/is already the admin of/)).toBeInTheDocument()
  })

  it('opens the admin dialog from the edit form', async () => {
    const user = userEvent.setup()
    await renderPopulated()
    await user.click(document.querySelector('[data-tooltip="Edit"]')!)
    await user.click(screen.getByText('Make Church Admin'))
    expect(screen.getByText(/Are you sure you want to make/)).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: /common\.cancel/ }))
  })
})

