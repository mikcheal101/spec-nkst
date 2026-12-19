import { render, screen, waitFor } from '@testing-library/react'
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

import { churches, defaultListReturn } from './membersCreateFixtures'

const mockCreateAsync = shared.createAsync
const mockRetryAsync = shared.retryAsync
const mockRefetch = shared.refetch
const mockPeopleList = shared.peopleList
const mockUseChurch = shared.useChurch

vi.mock('../../../hooks/usePeople', () => ({
  usePeopleList: shared.peopleList,
  useCreatePerson: () => ({ mutateAsync: shared.createAsync, isPending: shared.createPending.current }),
  useUpdatePerson: () => ({ mutateAsync: shared.updateAsync, isPending: shared.updatePending.current }),
  useDeletePerson: () => ({ mutateAsync: shared.deleteAsync, isPending: shared.deletePending.current }),
  useMakeChurchAdmin: () => ({ mutateAsync: shared.adminAsync, isPending: shared.adminPending.current }),
  useRetryMemberCredential: () => ({ mutateAsync: shared.retryAsync, isPending: shared.retryPending.current }),
}))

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

import { mockMatchMedia, issuedResponse, fillCreateForm, submitForm } from './members-layout-helpers'

beforeEach(() => {
  vi.clearAllMocks()
  mockNavigate.mockClear()
  shared.setSearchParams.mockClear()
  shared.searchParams = new URLSearchParams()
  mockMatchMedia(false)
  shared.auth = null
  shared.scopeProbe.totalElements = 1
  mockUseChurch.mockReturnValue({ data: null, isLoading: false })
  mockPeopleList.mockReturnValue(defaultListReturn(mockRefetch))
  mockCreateAsync.mockReset().mockResolvedValue(undefined)
  mockRetryAsync.mockReset().mockResolvedValue(undefined)
  mockRefetch.mockReset().mockResolvedValue(undefined)
  shared.createPending.current = false
  shared.updatePending.current = false
  shared.deletePending.current = false
  shared.adminPending.current = false
  shared.retryPending.current = false
  document.body.style.overflow = ''
})

describe('creator session preservation on copy and close (US3 SC-010)', () => {
  const creatorAccess = 'creator-access-token'
  const creatorRefresh = 'creator-refresh-token'

  beforeEach(() => {
    localStorage.setItem('accessToken', creatorAccess)
    localStorage.setItem('refreshToken', creatorRefresh)
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText: vi.fn().mockResolvedValue(undefined) },
      configurable: true,
    })
  })

  afterEach(() => {
    localStorage.clear()
  })

  it('keeps the creator tokens through copy and close', async () => {
    mockCreateAsync.mockResolvedValueOnce(issuedResponse())
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    submitForm()
    expect(await screen.findByText('Temp!Passw0rd123')).toBeInTheDocument()
    await user.click(screen.getByText('credentials.copy'))
    expect(await screen.findByText('credentials.copied')).toBeInTheDocument()
    await user.click(screen.getByText('credentials.dismiss'))
    await waitFor(() => expect(screen.queryByText('Temp!Passw0rd123')).not.toBeInTheDocument())
    expect(localStorage.getItem('accessToken')).toBe(creatorAccess)
    expect(localStorage.getItem('refreshToken')).toBe(creatorRefresh)
    expect(mockNavigate).not.toHaveBeenCalledWith('/login')
  })

  it('never writes the new member credential into creator storage', async () => {
    const setItem = vi.spyOn(Storage.prototype, 'setItem')
    mockCreateAsync.mockResolvedValueOnce(issuedResponse())
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    submitForm()
    expect(await screen.findByText('Temp!Passw0rd123')).toBeInTheDocument()
    await user.click(screen.getByText('credentials.copy'))
    expect(await screen.findByText('credentials.copied')).toBeInTheDocument()
    await user.click(screen.getByText('credentials.dismiss'))
    await waitFor(() => expect(screen.queryByText('Temp!Passw0rd123')).not.toBeInTheDocument())
    const writes = setItem.mock.calls.map((call) => String(call[1] ?? ''))
    expect(writes.some((value) => value.includes('Temp!Passw0rd123'))).toBe(false)
    expect(localStorage.getItem('accessToken')).toBe(creatorAccess)
    setItem.mockRestore()
  })

  it('keeps a 12-16px gap between the password and the copy button', async () => {
    mockCreateAsync.mockResolvedValueOnce(issuedResponse())
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)
    submitForm()
    expect(await screen.findByText('Temp!Passw0rd123')).toBeInTheDocument()
    const row = screen.getByTestId('credential-password-row')
    expect(row.className).toMatch(/gap-3|gap-4/)
  })

  it('shows a fallback instruction when the clipboard is unavailable', async () => {
    const user = userEvent.setup()
    Object.defineProperty(navigator, 'clipboard', { value: undefined, configurable: true })
    mockCreateAsync.mockResolvedValueOnce(issuedResponse())
    render(<Members />)
    await fillCreateForm(user)
    submitForm()
    expect(await screen.findByText('Temp!Passw0rd123')).toBeInTheDocument()
    await user.click(screen.getByText('credentials.copy'))
    expect(await screen.findByText('credentials.copyFailed')).toBeInTheDocument()
    expect(screen.getByText('Temp!Passw0rd123')).toBeInTheDocument()
    expect(localStorage.getItem('accessToken')).toBe(creatorAccess)
  })

  it('exposes a snapshot guard that detects creator session change', async () => {
    const { readCreatorSession, isCreatorSessionIntact } = await import('../../../hooks/useAuth')
    const before = readCreatorSession()
    expect(before.accessToken).toBe(creatorAccess)
    expect(before.refreshToken).toBe(creatorRefresh)
    expect(isCreatorSessionIntact(before)).toBe(true)
    localStorage.setItem('accessToken', 'changed')
    expect(isCreatorSessionIntact(before)).toBe(false)
    localStorage.setItem('accessToken', creatorAccess)
    expect(isCreatorSessionIntact(before)).toBe(true)
  })
})
