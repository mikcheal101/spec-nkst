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
import { mockMatchMedia, FOCUSABLE, addButton } from './members-layout-helpers'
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

describe('Members dialog shell and focus (modal, keys)', () => {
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

});
