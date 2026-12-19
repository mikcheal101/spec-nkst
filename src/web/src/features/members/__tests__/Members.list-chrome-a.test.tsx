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
import { usePeopleList } from '../../../hooks/usePeople'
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

describe('Members list chrome (loading, empty, search)', () => {
  it('shows a loading skeleton while the list loads', async () => {
    mockPeopleList.mockReturnValue({ data: undefined, isLoading: true } as any)
    render(<Members />)
    expect(document.querySelector('.skeleton-table')).toBeInTheDocument()
  })

  it('shows the no-access empty state when the scope has no churches', async () => {
    scopeProbe.totalElements = 0
    mockPeopleList.mockReturnValue(defaultListReturn([], 0, 0))
    render(<Members />)
    await waitFor(() => expect(screen.getByText('scoping.noAccessEmptyState')).toBeInTheDocument())
  })

  it('shows a neutral empty state when the scope has churches but no members', async () => {
    mockPeopleList.mockReturnValue(defaultListReturn([], 0, 0))
    render(<Members />)
    await waitFor(() => expect(screen.getByText('No members found')).toBeInTheDocument())
    expect(screen.queryByText('scoping.noAccessEmptyState')).not.toBeInTheDocument()
  })

  it('shows a filtered empty state when client filters exclude everyone', async () => {
    mockPeopleList.mockReturnValue(defaultListReturn([
      { ...membersData[0], gender: 'Male', baptised: true },
    ], 1, 1))
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => expect(screen.getByText(/John/)).toBeInTheDocument())
    const selects = screen.getAllByRole('combobox')
    await user.selectOptions(selects[1], 'Female')
    await waitFor(() => expect(screen.getByText('No members match your filters')).toBeInTheDocument())
  })

  it('shows a filtered empty state for non-communicant status', async () => {
    mockPeopleList.mockReturnValue(defaultListReturn([
      { ...membersData[0], gender: 'Male', baptised: true },
    ], 1, 1))
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => expect(screen.getByText(/John/)).toBeInTheDocument())
    const selects = screen.getAllByRole('combobox')
    await user.selectOptions(selects[2], 'Non-communicant')
    await waitFor(() => expect(screen.getByText('No members match your filters')).toBeInTheDocument())
  })

  it('searches and clears the search', async () => {
    const user = userEvent.setup()
    await renderPopulated()
    const searchInput = screen.getByPlaceholderText('Search by name, email or phone')
    await user.type(searchInput, 'John')
    expect(searchInput).toHaveValue('John')
    const clearBtn = screen.getByLabelText('Clear search')
    await user.click(clearBtn)
    expect(searchInput).toHaveValue('')
  })

  it('filters by position, gender, status and sort, then clears all', async () => {
    const user = userEvent.setup()
    await renderPopulated()
    const selects = screen.getAllByRole('combobox')
    await user.selectOptions(selects[0], 'Pastor')
    expect(selects[0]).toHaveValue('Pastor')
    await user.selectOptions(selects[1], 'Male')
    expect(selects[1]).toHaveValue('Male')
    await user.selectOptions(selects[2], 'Communicant')
    expect(usePeopleList).toHaveBeenLastCalledWith(expect.objectContaining({ baptised: 'true' }))
    await user.selectOptions(selects[2], 'Non-communicant')
    expect(usePeopleList).toHaveBeenLastCalledWith(expect.objectContaining({ baptised: 'false' }))
    const sortSelect = selects[selects.length - 1]
    await user.selectOptions(sortSelect, 'firstName,asc')
    expect(sortSelect).toHaveValue('firstName,asc')
    await user.selectOptions(sortSelect, 'dateOfBirth,desc')
    expect(sortSelect).toHaveValue('dateOfBirth,desc')
    await user.click(screen.getByText('Clear'))
    expect(selects[0]).toHaveValue('')
    expect(selects[1]).toHaveValue('')
  })

  it('highlights the select control when a value is chosen and on focus/blur', async () => {
    const user = userEvent.setup()
    await renderPopulated()
    const sortSelect = screen.getAllByRole('combobox').at(-1)!
    fireEvent.focus(sortSelect)
    fireEvent.blur(sortSelect)
    await user.selectOptions(sortSelect, 'firstName,desc')
    expect(sortSelect).toHaveValue('firstName,desc')
  })

  it('shows the record count and paginates through pages', async () => {
    await renderPopulated()
    expect(screen.getByText(/of 24/)).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Next page' }))
    fireEvent.click(screen.getByText('2'))
    fireEvent.click(screen.getByRole('button', { name: 'Previous page' }))
    fireEvent.click(screen.getByRole('button', { name: 'First page' }))
    fireEvent.click(screen.getByRole('button', { name: 'Last page' }))
  })

  it('disables pagination on a single page', async () => {
    mockPeopleList.mockReturnValue(defaultListReturn(membersData, 1, 2))
    render(<Members />)
    await waitFor(() => expect(screen.getByText(/John/)).toBeInTheDocument())
    expect(screen.getByRole('button', { name: 'Next page' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Last page' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Previous page' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'First page' })).toBeDisabled()
  })

  it('renders an ellipsis across many pages', async () => {
    mockPeopleList.mockReturnValue(defaultListReturn(membersData, 7, 84))
    render(<Members />)
    expect(await screen.findByText('7')).toBeInTheDocument()
    expect(screen.getByText('…')).toBeInTheDocument()
    fireEvent.click(screen.getByText('2'))
    fireEvent.click(screen.getByText('3'))
    fireEvent.click(screen.getByText('1'))
  })

  it('clamps an out-of-range page from the URL to the last page', async () => {
    shared.searchParams = new URLSearchParams('page=5')
    render(<Members />)
    await waitFor(() => expect(screen.getByText(/John/)).toBeInTheDocument())
    const active = document.querySelector('.pagination .btn-primary') as HTMLElement
    expect(active.textContent).toBe('2')
  })

  it('treats invalid page values as the first page', async () => {
    shared.searchParams = new URLSearchParams('page=abc')
    const { unmount } = render(<Members />)
    await waitFor(() => expect(screen.getByText(/John/)).toBeInTheDocument())
    expect(document.querySelector('.pagination .btn-primary')?.textContent).toBe('1')
    unmount()
    shared.searchParams = new URLSearchParams('page=-2')
    render(<Members />)
    await waitFor(() => expect(screen.getByText(/John/)).toBeInTheDocument())
    expect(document.querySelector('.pagination .btn-primary')?.textContent).toBe('1')
  })

});
