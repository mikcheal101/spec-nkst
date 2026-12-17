import userEvent from '@testing-library/user-event'

import { render, screen, waitFor, fireEvent } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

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

describe('Members list chrome (paging, URL, permissions)', () => {
  it('restores search, filters, sort and page from the URL', async () => {
    shared.searchParams = new URLSearchParams('q=grace&page=0&position=Deacon&gender=Male&status=Communicant&sort=firstName,asc')
    render(<Members />)
    await waitFor(() => {
      expect(screen.getByPlaceholderText('Search by name, email or phone')).toHaveValue('grace')
    })
    expect(screen.getByDisplayValue('Deacon')).toBeInTheDocument()
    expect(screen.getByDisplayValue('Male')).toBeInTheDocument()
    expect(screen.getByDisplayValue('Communicant')).toBeInTheDocument()
    expect(screen.getByDisplayValue('Name A–Z')).toBeInTheDocument()
  })

  it('writes a new search term back to the URL', async () => {
    render(<Members />)
    fireEvent.change(screen.getByPlaceholderText('Search by name, email or phone'), { target: { value: 'hope' } })
    await waitFor(() => {
      const last = (shared.setSearchParams as any).mock.calls.at(-1)?.[0] as URLSearchParams
      expect(last.get('q')).toBe('hope')
    })
  })

  it('hides the create action without MEMBERS:CREATE', async () => {
    shared.auth = { ...shared.defaultAuth(), hasPermission: () => false }
    render(<Members />)
    await waitFor(() => expect(screen.getByText('members.title')).toBeInTheDocument())
    expect(screen.queryByText('members.addMember')).not.toBeInTheDocument()
  })

  it('navigates to detail on row click, view, edit and delete buttons without navigating', async () => {
    const user = userEvent.setup()
    await renderPopulated()
    await user.click(document.querySelector('tbody tr')!)
    expect(mockNavigate).toHaveBeenCalledWith('/members/1')
    await user.click(document.querySelector('[data-tooltip="View"]')!)
    expect(mockNavigate).toHaveBeenCalledWith('/members/1')
    const calls = mockNavigate.mock.calls.length
    await user.click(document.querySelector('[data-tooltip="Edit"]')!)
    expect(screen.getByText('members.editMember')).toBeInTheDocument()
    expect(mockNavigate.mock.calls.length).toBe(calls)
    await user.click(screen.getByRole('button', { name: /common\.cancel/ }))
    await user.click(document.querySelector('[data-tooltip="Delete"]')!)
    expect(screen.getByText('members.confirmDelete')).toBeInTheDocument()
    expect(mockNavigate.mock.calls.length).toBe(calls)
    await user.click(screen.getByRole('button', { name: /common\.cancel/ }))
  })

  it('renders admin badges and disables the admin button for admins', async () => {
    await renderPopulated()
    expect(screen.getAllByText('Admin').length).toBeGreaterThanOrEqual(1)
    expect(document.querySelector('[data-tooltip="Church admin"]')).toBeDisabled()
    expect(document.querySelector('[data-tooltip="Make admin"]')).toBeInTheDocument()
  })

  it('supports members with missing optional fields', async () => {
    mockPeopleList.mockReturnValue(defaultListReturn([
      { id: 77, firstName: '', lastName: '', middleName: '', emailAddress: null, tel: null, gender: 'Male', baptised: undefined, isBaptised: true, admin: false, church: null, baptismRecord: null },
    ], 1, 1))
    render(<Members />)
    await waitFor(() => expect(document.querySelector('tbody tr')).toBeInTheDocument())
    expect(screen.getAllByText('Communicant').length).toBeGreaterThanOrEqual(1)
    expect(screen.getAllByText('—').length).toBeGreaterThanOrEqual(2)
  })

  it('supports members with neither baptised flag', async () => {
    mockPeopleList.mockReturnValue(defaultListReturn([
      { id: 88, firstName: 'Noel', lastName: 'Bap', middleName: '', emailAddress: '', tel: '111', gender: 'Male', baptised: undefined, isBaptised: undefined, admin: false, church: null, baptismRecord: null },
    ], 1, 1))
    render(<Members />)
    await waitFor(() => expect(screen.getByText('Noel Bap')).toBeInTheDocument())
    expect(screen.getAllByText('Non-communicant').length).toBeGreaterThanOrEqual(1)
  })

  it('hides actions for the signed-in row and keeps them for others', async () => {
    shared.auth = {
      ...shared.defaultAuth(),
      user: { username: 'admin-a', userId: 100, permissions: [], roles: ['CHURCH_ADMIN'] },
      hasPermission: () => true,
    }
    mockPeopleList.mockReturnValue(defaultListReturn([
      { id: 1, userId: '100', firstName: 'Ada', lastName: 'Admin', middleName: '', tel: '1', gender: 'Female', baptised: true, admin: true, church: { id: 1, name: 'A' } },
      { id: 2, userId: '101', firstName: 'Bola', lastName: 'Member', middleName: '', tel: '2', gender: 'Male', baptised: false, admin: false, church: { id: 2, name: 'A1' } },
    ], 1, 2))
    render(<Members />)
    const selfRow = await screen.findByRole('row', { name: /ada admin/i })
    expect(selfRow.querySelectorAll('.btn-icon').length).toBe(1)
    expect(screen.getByRole('row', { name: /bola member/i }).querySelectorAll('.btn-icon').length).toBeGreaterThan(1)
  })

});
