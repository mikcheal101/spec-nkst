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
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return {
    ...actual,
    useNavigate: () => mockNavigate,
    useParams: () => ({ id: '1' }),
    useSearchParams: () => [new URLSearchParams(), vi.fn()],
  }
})

vi.mock('react-hot-toast', () => ({
  default: { success: vi.fn(), error: vi.fn(), dismiss: vi.fn() },
}))

const mockAuth = {
  user: { username: 'admin', churchId: '1', roles: ['ADMIN'] },
  login: vi.fn(),
  logout: vi.fn(),
  loading: false,
  refreshPermissions: vi.fn(),
  hasPermission: (req: any) => {
    const reqs = Array.isArray(req) ? req : [req]
    const perms = [
      'MEMBERS:READ', 'MEMBERS:UPDATE', 'MEMBERS:CREATE', 'MEMBERS:DELETE',
      'CHURCHES:READ', 'CHURCHES:UPDATE', 'CHURCH:READ', 'CHURCH:UPDATE',
      'PASTORS:READ', 'ELDERS:READ', 'DEACONS:READ', 'SETTINGS:READ',
    ]
    return reqs.every((r: string) => perms.includes(String(r).toUpperCase()))
  },
}
vi.mock('../context/AuthContext', () => ({
  useAuth: () => mockAuth,
  AuthProvider: ({ children }: any) => <>{children}</>,
}))

const membersData = [
  {
    id: 1, firstName: 'John', lastName: 'Doe', middleName: 'M',
    emailAddress: 'john@test.com', tel: '1234567', gender: 'Male',
    address: '123 St', baptised: true, admin: false,
    church: { id: 1, name: 'Test Church' },
    baptismRecord: { serialNumber: 101 },
  },
]

const mockCreateAsync = vi.fn()
const mockUpdateAsync = vi.fn().mockResolvedValue(undefined)
const mockDeleteAsync = vi.fn().mockResolvedValue(undefined)
const mockAdminAsync = vi.fn().mockResolvedValue(undefined)
const mockRetryAsync = vi.fn()
const mockRefetch = vi.fn().mockResolvedValue(undefined)

vi.mock('../hooks/usePeople', () => ({
  usePeopleList: vi.fn(() => ({
    data: { content: membersData, totalPages: 2, totalElements: 24 },
    isLoading: false,
    refetch: mockRefetch,
  })),
  useCreatePerson: () => ({ mutateAsync: mockCreateAsync, isPending: false }),
  useUpdatePerson: () => ({ mutateAsync: mockUpdateAsync, isPending: false }),
  useDeletePerson: () => ({ mutateAsync: mockDeleteAsync, isPending: false }),
  useMakeChurchAdmin: () => ({ mutateAsync: mockAdminAsync, isPending: false }),
  useRetryMemberCredential: () => ({ mutateAsync: mockRetryAsync, isPending: false }),
}))

vi.mock('../hooks/useChurches', () => ({
  useChurches: () => ({ data: { totalElements: 1 } }),
  useChurchSearch: vi.fn(() => ({
    churches: [{ id: 1, name: 'Test Church', address: '1 Test Way' }],
    totalElements: 1,
    isLoading: false,
    isError: false,
    error: null,
    hasNextPage: false,
    isFetchingNextPage: false,
    fetchNextPage: vi.fn(),
    refetch: vi.fn(),
  })),
  useChurch: vi.fn(() => ({ data: null, isLoading: false })),
  useAllChurches: vi.fn(() => ({
    data: { content: [{ id: 1, name: 'Test Church' }] },
  })),
}))

vi.mock('../shared/components/ConfirmDialog', () => ({
  default: () => null,
}))

vi.mock('../services/api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../services/api')>()
  return {
    ...actual,
    peopleApi: { ...actual.peopleApi, list: vi.fn() },
  }
})

import Members from './Members'
import { ApiError } from '../shared/utils/error'
import { peopleApi } from '../services/api'

function issuedResponse(overrides: Record<string, unknown> = {}) {
  return {
    id: 99,
    firstName: 'New',
    lastName: 'Member',
    tel: '08012345678',
    gender: 'MALE',
    emailAddress: 'new@example.com',
    isBaptised: false,
    church: { id: 1, name: 'Test Church' },
    userId: 5,
    credentialStatus: 'ISSUED',
    credential: {
      username: 'new.member',
      temporaryPassword: 'Temp!Passw0rd123',
      expiresAt: '2027-01-01T00:00:00Z',
    },
    ...overrides,
  }
}

async function fillCreateForm(user: ReturnType<typeof userEvent.setup>, fields: { firstName?: string; lastName?: string; phone?: string } = {}) {
  await user.click(screen.getByText('members.addMember'))
  const { firstName = 'Test', lastName = 'Person', phone = '08012345678' } = fields
  const inputs = Array.from(document.querySelectorAll('.mf-input')) as HTMLElement[]
  const byLabel = (needle: string) =>
    inputs.find((el) => el.closest('.mf-field')?.querySelector('.mf-label')?.textContent?.includes(needle))
  const first = byLabel('members.firstName')
  const last = byLabel('members.lastName')
  const tel = byLabel('members.phone')
  if (first && firstName) await user.type(first, firstName)
  if (last && lastName) await user.type(last, lastName)
  if (tel && phone) await user.type(tel, phone)
  const combobox = screen.getByRole('combobox', { name: /members\.churchSearch\.label/ })
  await user.click(combobox)
  await user.click(within(screen.getByRole('listbox')).getByRole('option', { name: /Test Church/ }))
}

function form() {
  return document.querySelector('form') as HTMLFormElement
}

beforeEach(() => {
  vi.clearAllMocks()
  mockCreateAsync.mockReset()
  mockRetryAsync.mockReset()
  mockRefetch.mockClear()
})

describe('Members creation outcomes', () => {
  it('shows exactly one success notification naming the member and credential status', async () => {
    mockCreateAsync.mockResolvedValueOnce(issuedResponse())
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)

    fireEvent.submit(form())

    await waitFor(() => expect(mockCreateAsync).toHaveBeenCalledTimes(1))
    await waitFor(() => expect(toast.success).toHaveBeenCalledTimes(1))
    const message = vi.mocked(toast.success).mock.calls[0][0] as string
    expect(message).toContain('members.outcome.successIssued')
    expect(message).toContain('New Member')
    expect(toast.error).not.toHaveBeenCalled()

    // The credential is revealed exactly once, and the dialog closes on dismiss.
    expect(await screen.findByText('Temp!Passw0rd123')).toBeInTheDocument()
    await user.click(screen.getByText('credentials.dismiss'))
    await waitFor(() => expect(screen.queryByText('Temp!Passw0rd123')).not.toBeInTheDocument())

    // The members query is refreshed without a manual reload.
    expect(mockRefetch).toHaveBeenCalled()
  })

  it('renders a validation summary, field messages, focuses the first invalid field, and sends nothing', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(screen.getByText('members.addMember'))
    const email = Array.from(document.querySelectorAll('.mf-input')).find(
      (el) => el.closest('.mf-field')?.querySelector('.mf-label')?.textContent?.includes('members.email'),
    ) as HTMLInputElement
    await user.type(email, 'keep@example.com')

    fireEvent.submit(form())

    expect(await screen.findByText('members.outcome.validationSummary')).toBeInTheDocument()
    expect(screen.getByText('members.outcome.firstNameRequired')).toBeInTheDocument()
    expect(screen.getByText('members.outcome.lastNameRequired')).toBeInTheDocument()
    expect(screen.getByText('members.outcome.phoneRequired')).toBeInTheDocument()
    expect(document.activeElement?.className).toContain('mf-input')
    expect(mockCreateAsync).not.toHaveBeenCalled()
    expect(toast.success).not.toHaveBeenCalled()
    // Values are preserved.
    expect(email.value).toBe('keep@example.com')
  })

  it('shows an actionable phone conflict without a success notification and keeps the input', async () => {
    mockCreateAsync.mockRejectedValueOnce(
      new ApiError('A member with this canonical phone number already exists', {
        status: 409,
        code: 'MEMBER_PHONE_CONFLICT',
      }),
    )
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user, { phone: '08012345678' })

    fireEvent.submit(form())

    await waitFor(() => expect(toast.error).toHaveBeenCalledTimes(1))
    const message = vi.mocked(toast.error).mock.calls[0][0] as string
    expect(message).toContain('members.outcome.phoneConflict')
    expect(toast.success).not.toHaveBeenCalled()
    expect(screen.getByText('members.addMember', { selector: 'h3' })).toBeInTheDocument()
    const tel = Array.from(document.querySelectorAll('.mf-input')).find(
      (el) => el.closest('.mf-field')?.querySelector('.mf-label')?.textContent?.includes('members.phone'),
    ) as HTMLInputElement
    expect(tel.value).toBe('08012345678')
  })

  it('treats a pending credential as saved but not sign-in ready and offers retry', async () => {
    mockCreateAsync.mockResolvedValueOnce(issuedResponse({
      credentialStatus: 'PENDING',
      credential: null,
      userId: null,
    }))
    mockRetryAsync.mockResolvedValueOnce({ memberId: 99, credentialStatus: 'ISSUED', userId: 5 })
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)

    fireEvent.submit(form())

    const outcome = await screen.findByRole('status', { name: /members\.outcome\.saved/i })
    expect(within(outcome).getByText(/members\.outcome\.credentialPending/)).toBeInTheDocument()
    expect(within(outcome).getByText('members.outcome.notSignInReady')).toBeInTheDocument()
    expect(toast.success).not.toHaveBeenCalled()
    expect(screen.queryByText('credentials.title')).not.toBeInTheDocument()

    await user.click(within(outcome).getByRole('button', { name: 'members.outcome.retryCredential' }))
    await waitFor(() => expect(mockRetryAsync).toHaveBeenCalledWith(99))
    expect(toast.success).not.toHaveBeenCalled()
  })

  it('treats a failed credential as saved but not sign-in ready and offers retry', async () => {
    mockCreateAsync.mockResolvedValueOnce(issuedResponse({
      credentialStatus: 'FAILED',
      credential: null,
      userId: null,
      credentialError: { code: 'CREDENTIAL_PROVISIONING_FAILED', message: 'Provisioning failed' },
    }))
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)

    fireEvent.submit(form())

    const outcome = await screen.findByRole('status', { name: /members\.outcome\.saved/i })
    expect(within(outcome).getByText(/members\.outcome\.credentialFailed/)).toBeInTheDocument()
    expect(within(outcome).getByText('members.outcome.notSignInReady')).toBeInTheDocument()
    expect(within(outcome).getByRole('button', { name: 'members.outcome.retryCredential' })).toBeInTheDocument()
    expect(toast.success).not.toHaveBeenCalled()
    expect(screen.queryByText('credentials.title')).not.toBeInTheDocument()
  })

  it('suppresses repeated submits so a double click creates one member', async () => {
    let resolveCreate: (value: unknown) => void = () => {}
    const pending = new Promise((resolve) => { resolveCreate = resolve })
    mockCreateAsync.mockReturnValueOnce(pending)
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)

    fireEvent.submit(form())
    fireEvent.submit(form())
    fireEvent.submit(form())

    await waitFor(() => expect(mockCreateAsync).toHaveBeenCalledTimes(1))
    await act(async () => {
      resolveCreate(issuedResponse())
      await pending
    })
    expect(mockCreateAsync).toHaveBeenCalledTimes(1)
  })

  it('explains when the new member is hidden by the active filters and offers a one-click reveal', async () => {
    mockCreateAsync.mockResolvedValueOnce(issuedResponse())
    const user = userEvent.setup()
    render(<Members />)
    const search = screen.getByPlaceholderText('Search by name, email or phone')
    await user.type(search, 'zzz-no-match')
    await fillCreateForm(user)

    fireEvent.submit(form())

    const notice = await screen.findByRole('status', { name: /members\.outcome\.hidden/i })
    expect(within(notice).getByText(/members\.outcome\.hiddenByFilters/)).toBeInTheDocument()
    await user.click(within(notice).getByRole('button', { name: /members\.outcome\.revealMember/ }))
    await waitFor(() => expect(search).toHaveValue(''))
  })

  it('reconciles a timed-out create by finding the already-saved member instead of reporting a failure', async () => {
    mockCreateAsync.mockRejectedValueOnce(new ApiError('Network error. Please check your connection.'))
    vi.mocked(peopleApi.list).mockResolvedValueOnce({
      data: {
        content: [{ ...membersData[0], id: 99, firstName: 'New', lastName: 'Member', tel: '08012345678' }],
        totalPages: 1, totalElements: 1, number: 0, size: 5, last: true, first: true, empty: false,
      },
    })
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)

    fireEvent.submit(form())

    const outcome = await screen.findByRole('status', { name: /members\.outcome\.saved/i })
    expect(within(outcome).getByText(/members\.outcome\.credentialPending/)).toBeInTheDocument()
    expect(toast.success).not.toHaveBeenCalled()
    expect(mockCreateAsync).toHaveBeenCalledTimes(1)
  })

  it('looks the member up before a retry after a timed-out create', async () => {
    mockCreateAsync.mockRejectedValueOnce(new ApiError('Network error. Please check your connection.'))
    vi.mocked(peopleApi.list)
      .mockResolvedValueOnce({
        data: { content: [], totalPages: 0, totalElements: 0, number: 0, size: 5, last: true, first: true, empty: true },
      })
      .mockResolvedValueOnce({
        data: {
          content: [{ ...membersData[0], id: 99, firstName: 'New', lastName: 'Member', tel: '08012345678' }],
          totalPages: 1, totalElements: 1, number: 0, size: 5, last: true, first: true, empty: false,
        },
      })
    const user = userEvent.setup()
    render(<Members />)
    await fillCreateForm(user)

    fireEvent.submit(form())
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('members.outcome.timedOut'))

    fireEvent.submit(form())

    const outcome = await screen.findByRole('status', { name: /members\.outcome\.saved/i })
    expect(within(outcome).getByText(/members\.outcome\.credentialPending/)).toBeInTheDocument()
    // The retry was reconciled by lookup, so no second create request was sent.
    expect(mockCreateAsync).toHaveBeenCalledTimes(1)
  })
})
