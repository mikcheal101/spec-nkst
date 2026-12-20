import userEvent from '@testing-library/user-event'

import { render, screen, waitFor, act } from '@testing-library/react'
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

describe('Members narrow cards and viewport', () => {
  it('hides edit and delete buttons without those permissions', async () => {
    shared.auth = { ...shared.defaultAuth(), hasPermission: () => false }
    await renderPopulated()
    expect(document.querySelector('[data-tooltip="Edit"]')).not.toBeInTheDocument()
    expect(document.querySelector('[data-tooltip="Delete"]')).not.toBeInTheDocument()
    expect(document.querySelector('[data-tooltip="View"]')).toBeInTheDocument()
  })

  it('renders narrow cards with missing contact details and self rows', async () => {
    mockMatchMedia(true)
    shared.auth = {
      ...shared.defaultAuth(),
      user: { username: 'admin-a', userId: 100, permissions: [], roles: ['CHURCH_ADMIN'] },
      hasPermission: () => true,
    }
    mockPeopleList.mockReturnValue(defaultListReturn([
      { id: 1, userId: '100', firstName: '', lastName: '', middleName: '', emailAddress: null, tel: '', gender: 'Female', baptised: false, admin: false, church: null, baptismRecord: null },
      { id: 2, userId: '101', firstName: 'Bola', lastName: 'Member', middleName: '', emailAddress: 'b@t.com', tel: '2', gender: 'Male', baptised: true, admin: false, church: { id: 2, name: 'A1' }, baptismRecord: null },
    ], 1, 2))
    render(<Members />)
    const cards = await screen.findByText('Bola Member')
    expect(cards).toBeInTheDocument()
    expect(screen.getAllByText('—').length).toBeGreaterThanOrEqual(2)
    await userEvent.setup().click(screen.getAllByLabelText('View')[0])
    expect(mockNavigate).toHaveBeenCalled()
  })

  it('colours the narrow make-admin button by existing-admin state', async () => {
    mockMatchMedia(true)
    mockPeopleList.mockReturnValue(defaultListReturn([
      { id: 1, firstName: 'Normal', lastName: 'One', middleName: '', emailAddress: '', tel: '111', gender: 'Male', baptised: false, admin: false, church: { id: 5, name: 'Shared Church' }, baptismRecord: null },
      { id: 2, firstName: 'Solo', lastName: 'Two', middleName: '', emailAddress: '', tel: '222', gender: 'Male', baptised: false, admin: false, church: { id: 6, name: 'Lonely Church' }, baptismRecord: null },
      { id: 3, firstName: 'Admin', lastName: 'Three', middleName: '', emailAddress: '', tel: '333', gender: 'Male', baptised: false, admin: true, church: { id: 5, name: 'Shared Church' }, baptismRecord: null },
    ], 1, 3))
    render(<Members />)
    await waitFor(() => expect(screen.getByText('Normal One')).toBeInTheDocument())
    const buttons = Array.from(document.querySelectorAll('[data-tooltip="Make admin"]')) as HTMLElement[]
    expect(buttons.length).toBe(2)
    expect(buttons[0].style.color).toBeTruthy()
    expect(buttons[1].style.color).toBeTruthy()
  })

  it('responds to viewport changes and cleans up the listener', async () => {
    const added = new Map<string, EventListener>()
    const removed: Array<[string, EventListener]> = []
    let matches = false
    Object.defineProperty(window, 'matchMedia', {
      writable: true, configurable: true,
      value: vi.fn().mockImplementation((query: string) => ({
        get matches() { return matches },
        media: query, onchange: null,
        addListener: vi.fn(), removeListener: vi.fn(),
        addEventListener: vi.fn((_: string, cb: EventListener) => { added.set(query, cb) }),
        removeEventListener: vi.fn((_: string, cb: EventListener) => { removed.push([query, cb]) }),
        dispatchEvent: vi.fn(),
      })),
    })
    const { unmount } = render(<Members />)
    await waitFor(() => expect(screen.getByText(/John/)).toBeInTheDocument())
    expect(document.querySelector('.members-table-wrap')).toBeInTheDocument()
    matches = true
    act(() => { added.get('(max-width: 599px)')?.({} as Event) })
    await waitFor(() => expect(document.querySelector('.members-cards')).toBeInTheDocument())
    unmount()
    expect(removed.length).toBeGreaterThan(0)
    mockMatchMedia(false)
  })

  it('renders the table when matchMedia is unavailable', async () => {
    Object.defineProperty(window, 'matchMedia', { writable: true, configurable: true, value: undefined })
    render(<Members />)
    await waitFor(() => expect(screen.getByText(/John/)).toBeInTheDocument())
    expect(document.querySelector('.members-table-wrap')).toBeInTheDocument()
    mockMatchMedia(false)
  })
})

