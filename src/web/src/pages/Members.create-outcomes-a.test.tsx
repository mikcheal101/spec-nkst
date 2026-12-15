import userEvent from '@testing-library/user-event'
import toast from 'react-hot-toast'

import { render, screen, waitFor, fireEvent, within } from '@testing-library/react'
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
import { peopleApi } from '../services/api'

const mockPeopleListApi = vi.mocked(peopleApi.list)
import { mockMatchMedia, issuedResponse, fieldInput, selectChurch, fillCreateForm, submitForm, addButton } from './Members.layout-helpers'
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

describe('Members creation validation and outcomes (submit)', () => {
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
    await user.click(screen.getByRole('switch'))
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
    await user.click(screen.getByRole('switch'))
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

});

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
    const { readCreatorSession, isCreatorSessionIntact } = await import('../hooks/useAuth')
    const before = readCreatorSession()
    expect(before.accessToken).toBe(creatorAccess)
    expect(before.refreshToken).toBe(creatorRefresh)
    expect(isCreatorSessionIntact(before)).toBe(true)
    localStorage.setItem('accessToken', 'changed')
    expect(isCreatorSessionIntact(before)).toBe(false)
    localStorage.setItem('accessToken', creatorAccess)
    expect(isCreatorSessionIntact(before)).toBe(true)
  })
});
