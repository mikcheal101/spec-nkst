import { screen, within } from '@testing-library/react'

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

describe('Members layout (US4)', () => {
  it('exposes the filter/action toolbar as a structured landmark with filter and sort groups', async () => {
    await renderPopulated()
    const toolbar = screen.getByRole('toolbar', { name: /member filters and actions/i })
    expect(toolbar).toHaveClass('members-toolbar')

    const filters = toolbar.querySelector('.members-filter-group') as HTMLElement
    expect(filters).toBeInTheDocument()
    expect(within(filters as HTMLElement).getByPlaceholderText('Search by name, email or phone')).toBeInTheDocument()
    expect(within(filters as HTMLElement).getByRole('combobox', { name: 'Position' })).toBeInTheDocument()
    expect(within(filters as HTMLElement).getByRole('combobox', { name: 'Gender' })).toBeInTheDocument()
    expect(within(filters as HTMLElement).getByRole('combobox', { name: 'Status' })).toBeInTheDocument()

    const sort = toolbar.querySelector('.members-sort-group') as HTMLElement
    expect(sort).toBeInTheDocument()
    expect(within(sort as HTMLElement).getByRole('combobox', { name: 'Sort' })).toBeInTheDocument()
  })

  it('gives table rows generous padding', async () => {
    await renderPopulated()
    const cells = Array.from(document.querySelectorAll('tbody td'))
    expect(cells.length).toBeGreaterThan(0)
    for (const cell of cells) {
      expect(cell.className).toMatch(/py-4/)
    }
  })

  it('renders the primary name typographically distinct from secondary metadata', async () => {
    await renderPopulated()
    const name = document.querySelector('.members-name')
    const meta = document.querySelector('.members-meta')
    expect(name).toBeInTheDocument()
    expect(meta).toBeInTheDocument()
    expect(name!.className).toMatch(/font-semibold/)
    expect(name!.className).toMatch(/text-\[15px\]/)
    expect(meta!.className).toMatch(/text-ink-muted/)
    expect(meta!.className).toMatch(/text-xs/)
  })

  it('wraps the table in a full-width card with scoped, balanced columns', async () => {
    await renderPopulated()
    expect(document.querySelector('.members-table-card')).toBeInTheDocument()
    const headers = Array.from(document.querySelectorAll('thead th'))
    expect(headers).toHaveLength(5)
    for (const th of headers) {
      expect(th.getAttribute('scope')).toBe('col')
      expect(th.className).toMatch(/members-col/)
    }
  })

  it('renders the table on tablet/desktop viewports', async () => {
    await renderPopulated()
    const tableWrap = document.querySelector('.members-table-wrap')
    expect(tableWrap).toBeInTheDocument()
    expect(document.querySelector('.members-cards')).not.toBeInTheDocument()
    expect(tableWrap!.querySelectorAll('tbody tr')).toHaveLength(2)
  })

  it('renders stacked cards instead of the table below 600px', async () => {
    mockMatchMedia(true)
    await renderPopulated()
    const cards = document.querySelector('.members-cards')
    expect(cards).toBeInTheDocument()
    expect(cards!.querySelectorAll('.members-card')).toHaveLength(2)
    expect(document.querySelector('.members-table-wrap')).not.toBeInTheDocument()
    // Cards keep the same name hierarchy as the table rows.
    expect(cards!.querySelector('.members-name')).toBeInTheDocument()
    expect(cards!.querySelector('.members-meta')).toBeInTheDocument()
  })

  it('gives stacked-card row actions accessible touch targets', async () => {
    mockMatchMedia(true)
    await renderPopulated()
    const actions = Array.from(document.querySelectorAll('.members-card .btn-icon'))
    expect(actions.length).toBeGreaterThan(0)
    for (const btn of actions) {
      expect(btn.className).toMatch(/min-h-\[44px\]/)
      expect(btn.className).toMatch(/min-w-\[44px\]/)
    }
  })

  it('shows the active page button in the accent color', async () => {
    await renderPopulated()
    const active = document.querySelector('.pagination .btn-primary') as HTMLElement
    expect(active).toBeInTheDocument()
    expect(active.className).toMatch(/bg-accent/)
    expect(active.className).toMatch(/text-on-accent/)
  })
})

