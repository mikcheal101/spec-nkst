import { render, screen, waitFor, fireEvent, within, act } from '@testing-library/react'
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

vi.mock('../context/AuthContext', () => ({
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

vi.mock('../hooks/usePeople', () => ({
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

vi.mock('../hooks/useChurches', () => ({
  useChurches: () => ({ data: shared.scopeProbe }),
  useChurchSearch: vi.fn(() => ({
    churches, totalElements: churches.length, isLoading: false, isError: false, error: null,
    hasNextPage: false, isFetchingNextPage: false, fetchNextPage: vi.fn(), refetch: vi.fn(),
  })),
  useChurch: shared.useChurch,
  useAllChurches: vi.fn(() => ({ data: { content: churches } })),
}))

vi.mock('../services/api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../services/api')>()
  return { ...actual, peopleApi: { ...actual.peopleApi, list: vi.fn() } }
})

import Members from './Members'
import { usePeopleList } from '../hooks/usePeople'
import { ApiError } from '../shared/utils/error'
import { peopleApi } from '../services/api'

const mockPeopleListApi = vi.mocked(peopleApi.list)

function mockMatchMedia(matches: boolean) {
  Object.defineProperty(window, 'matchMedia', {
    writable: true,
    configurable: true,
    value: vi.fn().mockImplementation((query: string) => ({
      matches,
      media: query,
      onchange: null,
      addListener: vi.fn(),
      removeListener: vi.fn(),
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      dispatchEvent: vi.fn(),
    })),
  })
}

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

async function renderPopulated() {
  render(<Members />)
  await waitFor(() => { expect(screen.getByText(/John/)).toBeInTheDocument() })
}

function issuedResponse(overrides: Record<string, unknown> = {}) {
  return {
    id: 99, firstName: 'New', lastName: 'Member', tel: '08012345678', gender: 'MALE',
    emailAddress: 'new@example.com', isBaptised: false, church: { id: 1, name: 'Test Church' },
    userId: 5, credentialStatus: 'ISSUED',
    credential: { username: 'new.member', temporaryPassword: 'Temp!Passw0rd123', expiresAt: '2027-01-01T00:00:00Z' },
    ...overrides,
  }
}

function fieldInput(labelKey: string): HTMLInputElement {
  const input = Array.from(document.querySelectorAll<HTMLInputElement>('.mf-input')).find((el) =>
    el.closest('.mf-field')?.querySelector('.mf-label')?.textContent?.includes(labelKey))
  if (!input) throw new Error(`Input not found for ${labelKey}`)
  return input
}

async function selectChurch(user: ReturnType<typeof userEvent.setup>, name = /Test Church/) {
  const combobox = screen.getByRole('combobox', { name: /members\.churchSearch\.label/ })
  await user.click(combobox)
  await user.click(within(screen.getByRole('listbox')).getByRole('option', { name }))
}

async function fillCreateForm(user: ReturnType<typeof userEvent.setup>, fields: { firstName?: string; lastName?: string; phone?: string } = {}) {
  await user.click(screen.getByText('members.addMember'))
  const { firstName = 'Test', lastName = 'Person', phone = '08012345678' } = fields
  if (firstName) await user.type(fieldInput('members.firstName'), firstName)
  if (lastName) await user.type(fieldInput('members.lastName'), lastName)
  if (phone) await user.type(fieldInput('members.phone'), phone)
  await selectChurch(user)
}

function submitForm() {
  fireEvent.submit(document.querySelector('form')!)
}

const FOCUSABLE =
  'button:not([disabled]), a[href], input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'

function addButton() {
  return screen.getByRole('button', { name: /members\.addMember/ })
}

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

  it('aligns the active pagination button to the accent token (T014)', async () => {
    await renderPopulated()
    const active = document.querySelector('.pagination .btn-primary') as HTMLElement
    expect(active).toBeInTheDocument()
    expect(active.className).toMatch(/bg-accent/)
    expect(active.className).toMatch(/text-on-accent/)
  })
})

describe('Members list chrome', () => {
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

describe('Members add/edit form', () => {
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

  it('handles edit failures with Error and non-Error causes', async () => {
    mockUpdateAsync.mockRejectedValueOnce(new Error('Update failed'))
    const user = userEvent.setup()
    await renderPopulated()
    await user.click(document.querySelector('[data-tooltip="Edit"]')!)
    submitForm()
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('Update failed'))
    mockUpdateAsync.mockRejectedValueOnce('str err')
    submitForm()
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('Operation failed'))
  })

  it('shows the save spinner while mutations are pending', async () => {
    createPending.current = true
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    expect(screen.getByText('Saving...')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: /Saving/ })).toBeDisabled()
    createPending.current = false
  })

  it('shows the save spinner while an update is pending', async () => {
    updatePending.current = true
    const user = userEvent.setup()
    await renderPopulated()
    await user.click(document.querySelector('[data-tooltip="Edit"]')!)
    expect(screen.getByText('Saving...')).toBeInTheDocument()
    updatePending.current = false
  })

  it('fills personal, contact and gender fields', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    const inputs = Array.from(document.querySelectorAll('.mf-input')) as HTMLElement[]
    const byLabel = (needle: string) => inputs.find((el) => el.closest('.mf-field')?.querySelector('.mf-label')?.textContent === needle)
    await user.type(byLabel('Middle Name')!, 'M')
    await user.type(byLabel('Address')!, '123 Street')
    await user.type(inputs.find((el) => el.closest('.mf-field')?.querySelector('.mf-label')?.textContent?.includes('members.email'))!, 'test@test.com')
    const genderSelect = inputs.find((el) => el.tagName === 'SELECT') as HTMLSelectElement
    await user.selectOptions(genderSelect, 'Male')
    expect(fieldInput('members.firstName')).toHaveValue('')
  })

  it('selects a church through the combobox and clears the selection', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    const combobox = screen.getByRole('combobox', { name: /members\.churchSearch\.label/ })
    await user.click(combobox)
    await user.click(screen.getByRole('option', { name: /Test Church/ }))
    expect(combobox).toHaveValue('Test Church')
    await user.click(screen.getByRole('button', { name: /members\.churchSearch\.clear/ }))
    expect(combobox).toHaveValue('')
  })

  it('resolves a saved church by id outside the search results', async () => {
    mockPeopleList.mockReturnValue(defaultListReturn([{
      id: 7, firstName: 'Remote', lastName: 'Member', tel: '08099999999', gender: 'Female',
      isBaptised: false, church: { id: 99, name: 'Remote Church' },
    }], 1, 1))
    mockUseChurch.mockReturnValue({ data: { id: 99, name: 'Remote Church', address: 'Remote Way' }, isLoading: false })
    render(<Members />)
    await waitFor(() => expect(document.querySelector('[data-tooltip="Edit"]')).toBeInTheDocument())
    fireEvent.click(document.querySelector('[data-tooltip="Edit"]')!)
    await waitFor(() => expect(mockUseChurch).toHaveBeenCalledWith(99))
    expect(screen.getByLabelText('members.churchSearch.selected: Remote Church')).toBeInTheDocument()
  })

  it('ignores a fetched church that does not match the form', async () => {
    mockPeopleList.mockReturnValue(defaultListReturn([{
      id: 7, firstName: 'Remote', lastName: 'Member', tel: '08099999999', gender: 'Female',
      isBaptised: false, church: { id: 99, name: 'Remote Church' },
    }], 1, 1))
    mockUseChurch.mockReturnValue({ data: { id: 100, name: 'Other Church', address: 'Elsewhere' }, isLoading: false })
    render(<Members />)
    await waitFor(() => expect(document.querySelector('[data-tooltip="Edit"]')).toBeInTheDocument())
    fireEvent.click(document.querySelector('[data-tooltip="Edit"]')!)
    await waitFor(() => expect(mockUseChurch).toHaveBeenCalledWith(99))
    expect(screen.queryByLabelText('members.churchSearch.selected: Other Church')).not.toBeInTheDocument()
  })

  it('toggles baptism details on and off', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    const toggle = screen.getByRole('checkbox')
    expect(toggle).not.toBeChecked()
    await user.click(toggle)
    expect(toggle).toBeChecked()
    expect(screen.getByText('Communicant Member')).toBeInTheDocument()
    expect(screen.getByText('Serial Number')).toBeInTheDocument()
    await user.click(toggle)
    expect(screen.queryByText('Serial Number')).not.toBeInTheDocument()
  })

  it('fills every baptism detail field', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    await user.click(screen.getByRole('checkbox'))
    const allInputs = Array.from(document.querySelectorAll('.mf-input')) as HTMLElement[]
    const byText = (needle: string) => allInputs.find((el) => el.closest('.mf-field')?.querySelector('.mf-label')?.textContent?.includes(needle)) as HTMLInputElement
    fireEvent.change(document.querySelector('input[type="number"]')!, { target: { value: '999' } })
    fireEvent.change(byText('Date of Baptism'), { target: { value: '2020-06-15' } })
    fireEvent.change(byText('Worship Center'), { target: { value: 'Main Hall' } })
    fireEvent.change(byText('Bible Verse'), { target: { value: 'John 3:16' } })
    fireEvent.change(byText('Baptised By'), { target: { value: 'Pastor James' } })
    fireEvent.change(document.querySelector('textarea')!, { target: { value: 'Good standing' } })
  })

  it('shows the make-admin action inside the edit form', async () => {
    const user = userEvent.setup()
    await renderPopulated()
    await user.click(document.querySelector('[data-tooltip="Edit"]')!)
    expect(screen.getByText('Make Church Admin')).toBeInTheDocument()
    await user.click(screen.getByText('Make Church Admin'))
    expect(screen.getByText(/Are you sure you want to make/)).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: /common\.cancel/ }))
  })

  it('shows the admin badge inside the edit form for admins', async () => {
    const user = userEvent.setup()
    await renderPopulated()
    const editButtons = document.querySelectorAll('[data-tooltip="Edit"]')
    await user.click(editButtons[1])
    expect(screen.getByText('Church Admin')).toBeInTheDocument()
  })
})

describe('Members creation validation and outcomes', () => {
  it('rejects an empty form with summary, messages, focus and no request', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    submitForm()
    expect(await screen.findByText('members.outcome.validationSummary')).toBeInTheDocument()
    expect(screen.getByText('members.outcome.firstNameRequired')).toBeInTheDocument()
    expect(screen.getByText('members.outcome.lastNameRequired')).toBeInTheDocument()
    expect(screen.getByText('members.outcome.phoneRequired')).toBeInTheDocument()
    expect(mockCreateAsync).not.toHaveBeenCalled()
    expect(document.activeElement?.className).toContain('mf-input')
  })

  it('blocks submission without a church and preserves the other values', async () => {
    render(<Members />)
    fireEvent.click(addButton())
    fireEvent.change(fieldInput('members.firstName'), { target: { value: 'Ada' } })
    fireEvent.change(fieldInput('members.lastName'), { target: { value: 'Lovelace' } })
    fireEvent.change(fieldInput('members.phone'), { target: { value: '08012345678' } })
    submitForm()
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('members.churchRequired'))
    expect(mockCreateAsync).not.toHaveBeenCalled()
    expect(fieldInput('members.firstName')).toHaveValue('Ada')
    expect(screen.getByRole('combobox', { name: /members\.churchSearch\.label/ })).toHaveFocus()
  })

  it('submits the selected church id once a church is chosen', async () => {
    mockCreateAsync.mockResolvedValueOnce(issuedResponse({ credentialStatus: 'PENDING', credential: null, userId: null }))
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    submitForm()
    await waitFor(() => expect(mockCreateAsync).toHaveBeenCalledTimes(1))
    expect(mockCreateAsync).toHaveBeenCalledWith(expect.objectContaining({ churchId: 1 }))
  })

  it('clears a field error and the summary when the user types', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    submitForm()
    await screen.findByText('members.outcome.validationSummary')
    expect(screen.getByText('members.outcome.firstNameRequired')).toBeInTheDocument()
    await user.type(fieldInput('members.firstName'), 'Ada')
    expect(screen.queryByText('members.outcome.firstNameRequired')).not.toBeInTheDocument()
    expect(screen.queryByText('members.outcome.validationSummary')).not.toBeInTheDocument()
    // Typing in a field without an error keeps the remaining errors.
    await user.type(fieldInput('members.email'), 'keep@example.com')
    expect(fieldInput('members.email')).toHaveValue('keep@example.com')
    expect(mockCreateAsync).not.toHaveBeenCalled()
  })

  it('creates a member with baptism payload', async () => {
    mockCreateAsync.mockResolvedValueOnce(issuedResponse({ credentialStatus: 'PENDING', credential: null, userId: null }))
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    await user.type(fieldInput('members.firstName'), 'Test')
    await user.type(fieldInput('members.lastName'), 'Person')
    await user.type(fieldInput('members.phone'), '5551234')
    await user.click(screen.getByRole('checkbox'))
    fireEvent.change(document.querySelector('input[type="number"]')!, { target: { value: '999' } })
    await selectChurch(user)
    submitForm()
    await waitFor(() => expect(mockCreateAsync).toHaveBeenCalled())
    expect(mockCreateAsync).toHaveBeenCalledWith(expect.objectContaining({ serialNumber: 999 }))
  })

  it('creates a baptised member without a serial number', async () => {
    mockCreateAsync.mockResolvedValueOnce(issuedResponse({ credentialStatus: 'PENDING', credential: null, userId: null }))
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    await user.type(fieldInput('members.firstName'), 'Test')
    await user.type(fieldInput('members.lastName'), 'Person')
    await user.type(fieldInput('members.phone'), '5551234')
    await user.click(screen.getByRole('checkbox'))
    await selectChurch(user)
    submitForm()
    await waitFor(() => expect(mockCreateAsync).toHaveBeenCalled())
    expect(mockCreateAsync).toHaveBeenCalledWith(expect.objectContaining({ serialNumber: null, dateOfBaptism: null }))
  })

  it('issues credentials with one success notification and a dismissible reveal', async () => {
    mockCreateAsync.mockResolvedValueOnce(issuedResponse())
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    submitForm()
    await waitFor(() => expect(mockCreateAsync).toHaveBeenCalledTimes(1))
    await waitFor(() => expect(toast.success).toHaveBeenCalledTimes(1))
    expect((vi.mocked(toast.success).mock.calls[0][0] as string)).toContain('members.outcome.successIssued')
    expect(await screen.findByText('Temp!Passw0rd123')).toBeInTheDocument()
    await user.click(screen.getByText('credentials.dismiss'))
    await waitFor(() => expect(screen.queryByText('Temp!Passw0rd123')).not.toBeInTheDocument())
    expect(mockRefetch).toHaveBeenCalled()
  })

  it('treats an issued status without credentials as a quiet save', async () => {
    mockCreateAsync.mockResolvedValueOnce(issuedResponse({ credential: null }))
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    submitForm()
    await waitFor(() => expect(mockCreateAsync).toHaveBeenCalledTimes(1))
    expect(toast.success).not.toHaveBeenCalled()
    expect(screen.queryByText('Temp!Passw0rd123')).not.toBeInTheDocument()
  })

  it('treats pending credentials as saved with a retry offer', async () => {
    mockCreateAsync.mockResolvedValueOnce(issuedResponse({ credentialStatus: 'PENDING', credential: null, userId: null }))
    mockRetryAsync.mockResolvedValueOnce({ memberId: 99, credentialStatus: 'ISSUED', userId: 5 })
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    submitForm()
    const outcome = await screen.findByRole('status', { name: /members\.outcome\.saved/i })
    expect(within(outcome).getByText(/members\.outcome\.credentialPending/)).toBeInTheDocument()
    expect(within(outcome).getByText('members.outcome.notSignInReady')).toBeInTheDocument()
    await user.click(within(outcome).getByRole('button', { name: 'members.outcome.retryCredential' }))
    await waitFor(() => expect(mockRetryAsync).toHaveBeenCalledWith(99))
    // A successful retry flips the member to ISSUED, which dismisses the pending banner.
    await waitFor(() => expect(screen.queryByRole('status', { name: /members\.outcome\.saved/i })).not.toBeInTheDocument())
    expect(toast.success).not.toHaveBeenCalled()
  })

  it('renders retry feedback for failed and pending retries', async () => {
    mockCreateAsync.mockResolvedValueOnce(issuedResponse({ credentialStatus: 'FAILED', credential: null, userId: null, credentialError: { code: 'X', message: 'x' } }))
    mockRetryAsync.mockResolvedValueOnce({ memberId: 99, credentialStatus: 'FAILED', userId: null })
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    submitForm()
    const outcome = await screen.findByRole('status', { name: /members\.outcome\.saved/i })
    expect(within(outcome).getByText(/members\.outcome\.credentialFailed/)).toBeInTheDocument()
    await user.click(within(outcome).getByRole('button', { name: 'members.outcome.retryCredential' }))
    expect(await within(outcome).findByText(/members\.outcome\.retryFailed/)).toBeInTheDocument()

    mockCreateAsync.mockResolvedValueOnce(issuedResponse({ credentialStatus: 'FAILED', credential: null, userId: null }))
    mockRetryAsync.mockResolvedValueOnce({ memberId: 99, credentialStatus: 'PENDING', userId: null })
    await user.click(addButton())
    await user.type(fieldInput('members.firstName'), 'Again')
    await user.type(fieldInput('members.lastName'), 'Person')
    await user.type(fieldInput('members.phone'), '08099999999')
    await selectChurch(user)
    submitForm()
    const outcome2 = await screen.findByRole('status', { name: /members\.outcome\.saved/i })
    await user.click(within(outcome2).getByRole('button', { name: 'members.outcome.retryCredential' }))
    expect(await within(outcome2).findByText(/members\.outcome\.retryPending/)).toBeInTheDocument()
  })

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

  it('recovers timed-out members hidden by active filters', async () => {
    mockCreateAsync.mockRejectedValueOnce(new ApiError('Network error. Please check your connection.'))
    mockPeopleListApi.mockResolvedValueOnce({
      data: {
        content: [{ ...membersData[0], id: 99, firstName: '', lastName: '', tel: '08012345678' }],
        totalPages: 1, totalElements: 1, number: 0, size: 5, last: true, first: true, empty: false,
      },
    })
    const user = userEvent.setup()
    render(<Members />)
    await user.type(screen.getByPlaceholderText('Search by name, email or phone'), 'zzz')
    await user.click(addButton())
    await user.type(fieldInput('members.firstName'), 'Test')
    await user.type(fieldInput('members.lastName'), 'Person')
    await user.type(fieldInput('members.phone'), '08012345678')
    await selectChurch(user)
    submitForm()
    await screen.findByRole('status', { name: /members\.outcome\.saved/i })
    expect(await screen.findByRole('status', { name: /members\.outcome\.hidden/i })).toBeInTheDocument()
  })

  it('creates after a retry when the lookup still finds no member', async () => {
    mockCreateAsync.mockRejectedValueOnce(new ApiError('Network error. Please check your connection.'))
    mockPeopleListApi
      .mockResolvedValueOnce({ data: { content: [], totalPages: 0, totalElements: 0, number: 0, size: 5, last: true, first: true, empty: true } })
      .mockResolvedValueOnce({ data: { content: [], totalPages: 0, totalElements: 0, number: 0, size: 5, last: true, first: true, empty: true } })
    mockCreateAsync.mockResolvedValueOnce(issuedResponse({ credentialStatus: 'PENDING', credential: null, userId: null }))
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    await user.type(fieldInput('members.firstName'), 'Test')
    await user.type(fieldInput('members.lastName'), 'Person')
    await user.type(fieldInput('members.phone'), '08012345678')
    await selectChurch(user)
    submitForm()
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('members.outcome.timedOut'))
    submitForm()
    await screen.findByRole('status', { name: /members\.outcome\.saved/i })
    // No member was found by lookup, so the retry sent a second create request.
    expect(mockCreateAsync).toHaveBeenCalledTimes(2)
  })

  it('looks the member up before a retry after a timed-out create', async () => {
    mockCreateAsync.mockRejectedValueOnce(new ApiError('Network error. Please check your connection.'))
    mockPeopleListApi
      .mockResolvedValueOnce({ data: { content: [], totalPages: 0, totalElements: 0, number: 0, size: 5, last: true, first: true, empty: true } })
      .mockResolvedValueOnce({
        data: {
          content: [{ ...membersData[0], id: 99, firstName: 'New', lastName: 'Member', tel: '08012345678' }],
          totalPages: 1, totalElements: 1, number: 0, size: 5, last: true, first: true, empty: false,
        },
      })
    mockCreateAsync.mockResolvedValueOnce(issuedResponse({ credentialStatus: 'PENDING', credential: null, userId: null }))
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    submitForm()
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('members.outcome.timedOut'))
    submitForm()
    const outcome = await screen.findByRole('status', { name: /members\.outcome\.saved/i })
    expect(within(outcome).getByText(/members\.outcome\.credentialPending/)).toBeInTheDocument()
    // The retry was reconciled by lookup, so no second create request was sent.
    expect(mockCreateAsync).toHaveBeenCalledTimes(1)
  })

  it('times out on a non-digit phone without calling the lookup', async () => {
    mockCreateAsync.mockRejectedValueOnce({ message: 'request timeout exceeded' })
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    await user.type(fieldInput('members.firstName'), 'Test')
    await user.type(fieldInput('members.lastName'), 'Person')
    await user.type(fieldInput('members.phone'), '---')
    await selectChurch(user)
    submitForm()
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('members.outcome.timedOut'))
    expect(mockPeopleListApi).not.toHaveBeenCalled()
  })

  it('times out when the lookup finds no member and reports the timeout', async () => {
    mockCreateAsync.mockRejectedValueOnce({ message: 'request timeout exceeded' })
    mockPeopleListApi.mockResolvedValueOnce({ error: { message: 'lookup failed' } })
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    await user.type(fieldInput('members.firstName'), 'Test')
    await user.type(fieldInput('members.lastName'), 'Person')
    await user.type(fieldInput('members.phone'), '08012345678')
    await selectChurch(user)
    submitForm()
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('members.outcome.timedOut'))
    expect(mockPeopleListApi).toHaveBeenCalled()
  })

  it('treats a lookup rejection as a timeout without a match', async () => {
    mockCreateAsync.mockRejectedValueOnce(new ApiError('Network error, timed out.'))
    mockPeopleListApi.mockRejectedValueOnce(new Error('lookup exploded'))
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    submitForm()
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('members.outcome.timedOut'))
  })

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

describe('Members dialog shell and focus', () => {
  let scrollSpy: ReturnType<typeof vi.fn>
  let originalScrollIntoView: typeof HTMLElement.prototype.scrollIntoView | undefined

  beforeEach(() => {
    originalScrollIntoView = HTMLElement.prototype.scrollIntoView
    scrollSpy = vi.fn()
    HTMLElement.prototype.scrollIntoView = scrollSpy as unknown as typeof HTMLElement.prototype.scrollIntoView
  })

  afterEach(() => {
    if (originalScrollIntoView) {
      HTMLElement.prototype.scrollIntoView = originalScrollIntoView
    } else {
      delete (HTMLElement.prototype as Partial<HTMLElement>).scrollIntoView
    }
  })

  it('renders a labelled modal with header, body and footer', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    const dialog = screen.getByRole('dialog')
    expect(dialog).toHaveAttribute('aria-modal', 'true')
    expect(document.getElementById(dialog.getAttribute('aria-labelledby')!)).toHaveTextContent('members.addMember')
    expect(dialog.querySelector('.mf-header')).toBeInTheDocument()
    expect(dialog.querySelectorAll('.mf-body')).toHaveLength(1)
    expect(dialog.querySelector('.mf-footer')).toBeInTheDocument()
  })

  it('locks body scrolling while open and restores it on close or unmount', async () => {
    const user = userEvent.setup()
    document.body.style.overflow = 'scroll'
    const { unmount } = render(<Members />)
    await user.click(addButton())
    expect(document.body.style.overflow).toBe('hidden')
    await user.click(screen.getByRole('button', { name: /common\.cancel/ }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(document.body.style.overflow).toBe('scroll')
    await user.click(addButton())
    expect(document.body.style.overflow).toBe('hidden')
    unmount()
    expect(document.body.style.overflow).toBe('scroll')
  })

  it('focuses the first field on open and returns focus to the trigger on close', async () => {
    const user = userEvent.setup()
    render(<Members />)
    const trigger = addButton()
    await user.click(trigger)
    await waitFor(() => expect(document.activeElement).toBe(document.getElementById('member-first-name')))
    await user.click(screen.getByRole('button', { name: /common\.cancel/ }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(document.activeElement).toBe(trigger)
  })

  it('cycles Tab and Shift+Tab within the dialog and pulls escaped focus back', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    const dialog = screen.getByRole('dialog')
    const focusables = Array.from(dialog.querySelectorAll<HTMLElement>(FOCUSABLE))
    const first = focusables[0]
    const last = focusables[focusables.length - 1]

    first.focus()
    fireEvent.keyDown(document, { key: 'Tab', shiftKey: true })
    expect(document.activeElement).toBe(last)

    last.focus()
    fireEvent.keyDown(document, { key: 'Tab' })
    expect(document.activeElement).toBe(first)

    focusables[2].focus()
    fireEvent.keyDown(document, { key: 'Tab' })
    expect(document.activeElement).toBe(focusables[3])

    focusables[3].focus()
    fireEvent.keyDown(document, { key: 'Tab', shiftKey: true })
    expect(document.activeElement).toBe(focusables[2])

    fireEvent.keyDown(document, { key: 'Enter' })
    expect(document.activeElement).toBe(focusables[2])

    addButton().focus()
    await waitFor(() => expect(dialog.contains(document.activeElement)).toBe(true))
  })

  it('ignores keydown when the dialog has no focusable elements', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    const dialog = screen.getByRole('dialog')
    dialog.innerHTML = ''
    fireEvent.keyDown(document, { key: 'Tab' })
    expect(dialog.querySelectorAll(FOCUSABLE)).toHaveLength(0)
  })

  it('scrolls focused fields into view after validation growth', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    const firstName = document.getElementById('member-first-name') as HTMLInputElement
    firstName.focus()
    expect(scrollSpy).toHaveBeenCalledWith({ block: 'nearest' })
    scrollSpy.mockClear()
    submitForm()
    await waitFor(() => expect(screen.getByText('members.outcome.validationSummary')).toBeInTheDocument())
    expect(scrollSpy).toHaveBeenCalledWith({ block: 'nearest' })
  })

  it('closes a clean form without a discard prompt', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    await user.click(screen.getByRole('button', { name: /common\.cancel/ }))
    expect(screen.queryByText('members.discardTitle')).not.toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('asks before discarding on Escape and keeps data when declined', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    const dialog = screen.getByRole('dialog')
    await user.type(document.getElementById('member-first-name') as HTMLInputElement, 'Ada')
    fireEvent.keyDown(document, { key: 'Escape' })
    expect(await screen.findByText('members.discardTitle')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: /members\.discardCancel/ }))
    expect(screen.queryByText('members.discardTitle')).not.toBeInTheDocument()
    expect(dialog).toBeInTheDocument()
    expect((document.getElementById('member-first-name') as HTMLInputElement).value).toBe('Ada')
    fireEvent.keyDown(document, { key: 'Escape' })
    await user.click(await screen.findByRole('button', { name: /members\.discardConfirm/ }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })

  it('asks before discarding on overlay and close button', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    await user.type(document.getElementById('member-first-name') as HTMLInputElement, 'Grace')
    fireEvent.click(document.querySelector('.mf-overlay')!)
    expect(await screen.findByText('members.discardTitle')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: /members\.discardCancel/ }))
    expect(screen.getByRole('dialog')).toBeInTheDocument()
    await user.click(document.querySelector('.mf-close') as HTMLElement)
    expect(await screen.findByText('members.discardTitle')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: /members\.discardConfirm/ }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })

  it('asks before discarding via the footer cancel button on a dirty form', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    await user.type(document.getElementById('member-first-name') as HTMLInputElement, 'Dirty')
    await user.click(document.querySelector('.mf-btn-cancel') as HTMLElement)
    expect(await screen.findByText('members.discardTitle')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: /members\.discardConfirm/ }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })
})
