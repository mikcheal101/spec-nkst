import { render, screen, fireEvent, waitFor, act } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return { ...actual, useNavigate: () => vi.fn(), useParams: () => ({ id: '1' }), useSearchParams: () => [new URLSearchParams(), vi.fn()] }
})
vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn() } }))
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({
    user: { username: 'admin', permissions: ['can_read_members'], churchId: '1', roles: ['ADMIN'] },
    login: vi.fn(), logout: vi.fn(), loading: false,
  }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))
vi.mock('../shared/utils/swal', () => ({
  showSuccessToast: vi.fn(),
  showErrorToast: vi.fn(),
}))

const mockRecordAsync = vi.fn().mockResolvedValue(undefined)
const contributions = [
  { id: 'c1', contributorName: 'John Doe', amount: 5000, currency: 'NGN', type: 'tithe', notes: 'Monthly tithe', createdAt: '2024-01-15T10:00:00Z' },
  { id: 'c2', contributorName: 'Jane Smith', amount: 100, currency: 'USD', type: 'offering', notes: '', createdAt: '2024-01-10T10:00:00Z' },
]

vi.mock('../hooks/useContributions', () => ({
  useContributionsList: vi.fn(() => ({ data: contributions, isLoading: false })),
  useRecordContribution: vi.fn(() => ({ mutateAsync: mockRecordAsync, isPending: false })),
  useSubmitContribution: vi.fn(() => ({ mutateAsync: vi.fn(), isPending: false, reset: vi.fn() })),
  useInitiateBankTransfer: vi.fn(() => ({ mutateAsync: vi.fn(), isPending: false, reset: vi.fn(), data: null })),
  useContributionReceipt: vi.fn(() => ({ data: null, isLoading: false, isError: false, error: null, refetch: vi.fn() })),
  codedMessage: (err: unknown) => (err instanceof Error ? err.message : 'Request failed'),
  formatMinor: (minor: number, currency: string) => `${currency} ${minor / 100}`,
  resolveAmountMinor: (r: any) => (typeof r?.amountMinor === 'number' ? r.amountMinor : r?.amount != null ? Math.round(Number(r.amount) * 100) : undefined),
  newIdempotencyKey: () => 'test-key',
  isMismatchHold: () => false,
}))

import Contributions from './Contributions'
import { useContributionsList, useRecordContribution } from '../hooks/useContributions'
import { showSuccessToast, showErrorToast } from '../shared/utils/swal'
import { ApiError } from '../shared/utils/error'

let onlineSpy: ReturnType<typeof vi.spyOn> | undefined
function mockOnline(value: boolean) {
  onlineSpy ??= vi.spyOn(window.navigator, 'onLine', 'get')
  onlineSpy.mockReturnValue(value)
}

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(useContributionsList).mockReturnValue({ data: contributions, isLoading: false } as any)
  vi.mocked(useRecordContribution).mockReturnValue({ mutateAsync: mockRecordAsync, isPending: false } as any)
})
afterEach(() => {
  onlineSpy?.mockRestore(); onlineSpy = undefined
  vi.unstubAllEnvs(); vi.unstubAllGlobals()
})

describe('Contributions', () => {
  it('renders page with title', () => {
    render(<Contributions />)
    expect(screen.getByText('contributions.title')).toBeInTheDocument()
  })

  it('renders contributions data', () => {
    render(<Contributions />)
    expect(screen.getByText('John Doe')).toBeInTheDocument()
    expect(screen.getByText('Jane Smith')).toBeInTheDocument()
  })

  it('opens new contribution form', async () => {
    const user = userEvent.setup()
    render(<Contributions />)
    await user.click(screen.getByText('contributions.newContribution'))
    expect(screen.getByText('contributions.newContribution', { selector: 'h3' })).toBeInTheDocument()
  })

  it('shows validation error when fields empty', async () => {
    const user = userEvent.setup()
    render(<Contributions />)
    await user.click(screen.getByText('contributions.newContribution'))
    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => {
      expect(showErrorToast).toHaveBeenCalled()
    })
  })

  it('submits form with valid data', async () => {
    const user = userEvent.setup()
    render(<Contributions />)
    await user.click(screen.getByText('contributions.newContribution'))
    const nameInput = screen.getAllByDisplayValue('')[0]
    await user.type(nameInput, 'Test Member')
    const amountInput = screen.getByRole('spinbutton')
    await user.type(amountInput, '1000')
    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => {
      expect(mockRecordAsync).toHaveBeenCalledWith(expect.objectContaining({
        contributorName: 'Test Member',
        amountMinor: 100000,
        idempotencyKey: expect.any(String),
      }))
      expect(showSuccessToast).toHaveBeenCalled()
    })
  })

  it('closes form on cancel', async () => {
    const user = userEvent.setup()
    render(<Contributions />)
    await user.click(screen.getByText('contributions.newContribution'))
    await user.click(screen.getByText('common.cancel'))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('closes form on overlay click', async () => {
    const user = userEvent.setup()
    render(<Contributions />)
    await user.click(screen.getByText('contributions.newContribution'))
    fireEvent.click(document.querySelector('.dialog-overlay')!)
    expect(screen.queryByText('contributions.newContribution', { selector: 'h3' })).not.toBeInTheDocument()
  })

  it('changes contribution type', async () => {
    const user = userEvent.setup()
    render(<Contributions />)
    await user.click(screen.getByText('contributions.newContribution'))
    const selects = screen.getAllByRole('combobox')
    const typeSelect = selects[1]
    await user.selectOptions(typeSelect, 'offering')
    expect(typeSelect).toHaveValue('offering')
  })

  it('changes currency', async () => {
    const user = userEvent.setup()
    render(<Contributions />)
    await user.click(screen.getByText('contributions.newContribution'))
    const selects = screen.getAllByRole('combobox')
    const currencySelect = selects[0]
    await user.selectOptions(currencySelect, 'USD')
    expect(currencySelect).toHaveValue('USD')
  })

  it('adds notes', async () => {
    const user = userEvent.setup()
    render(<Contributions />)
    await user.click(screen.getByText('contributions.newContribution'))
    const textarea = document.querySelector('textarea')
    if (textarea) await user.type(textarea, 'Test notes')
    expect(textarea).toHaveValue('Test notes')
  })

  it('handles record error', async () => {
    mockRecordAsync.mockRejectedValueOnce(new Error('Record failed'))
    const user = userEvent.setup()
    render(<Contributions />)
    await user.click(screen.getByText('contributions.newContribution'))
    const nameInput = screen.getAllByDisplayValue('')[0]
    await user.type(nameInput, 'Test')
    const amountInput = screen.getByRole('spinbutton')
    await user.type(amountInput, '100')
    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => {
      expect(showErrorToast).toHaveBeenCalledWith('Record failed')
    })
  })

  it('shows loading state', () => {
    vi.mocked(useContributionsList).mockReturnValue({ data: undefined, isLoading: true } as any)
    render(<Contributions />)
    expect(screen.getByText('common.loading')).toBeInTheDocument()
  })

  it('shows empty state', () => {
    vi.mocked(useContributionsList).mockReturnValue({ data: [], isLoading: false } as any)
    render(<Contributions />)
    expect(screen.getByText('common.noData')).toBeInTheDocument()
  })

  it('shows generic error on non-Error failure', async () => {
    mockRecordAsync.mockRejectedValueOnce('boom')
    const user = userEvent.setup()
    render(<Contributions />)
    await user.click(screen.getByText('contributions.newContribution'))
    await user.type(screen.getAllByDisplayValue('')[0], 'Test')
    await user.type(screen.getByRole('spinbutton'), '100')
    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => {
      expect(showErrorToast).toHaveBeenCalledWith('Record failed')
    })
  })

  it('shows loading text on submit button while pending', () => {
    vi.mocked(useRecordContribution).mockReturnValue({ mutateAsync: mockRecordAsync, isPending: true } as any)
    render(<Contributions />)
    fireEvent.click(screen.getByText('contributions.newContribution'))
    expect(screen.getByText('common.loading')).toBeInTheDocument()
  })

  it('requires a contributor name when only the amount is filled', async () => {
    const user = userEvent.setup()
    render(<Contributions />)
    await user.click(screen.getByText('contributions.newContribution'))
    await user.type(screen.getByRole('spinbutton'), '100')
    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => {
      expect(showErrorToast).toHaveBeenCalledWith('validation.requiredFields')
    })
  })

  it('loads categories from the configured API and passes them to the give dialog', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_API_BASE_URL', 'http://api.test')
    localStorage.setItem('accessToken', 'token-1')
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      status: 200,
      text: async () => JSON.stringify({ data: [{ id: 'cat1', name: 'Tithe', currency: 'NGN', minAmountMinor: 1000 }] }),
    })
    vi.stubGlobal('fetch', fetchMock)
    const { default: FreshContributions } = await import('./Contributions')
    render(<FreshContributions />)
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(1))
    expect(fetchMock.mock.calls[0][1].headers.Authorization).toBe('Bearer token-1')
    fireEvent.click(screen.getByText('contributions.give'))
    await waitFor(() => expect(screen.getByRole('option', { name: 'Tithe (NGN)' })).toBeInTheDocument())
    fireEvent.click(document.querySelector('.dialog-overlay')!)
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('surfaces category failures and retries until categories load', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_API_BASE_URL', 'http://api.test')
    localStorage.setItem('accessToken', 'token-1')
    const { ApiError: FreshApiError } = await import('../shared/utils/error')
    const fetchMock = vi.fn()
      .mockRejectedValueOnce('boom')
      .mockRejectedValueOnce(new FreshApiError('limited', { code: 'RATE_LIMIT' }))
      .mockResolvedValueOnce({ ok: false, status: 503, text: async () => '' })
      .mockResolvedValueOnce({ ok: true, status: 200, text: async () => 'null' })
    vi.stubGlobal('fetch', fetchMock)
    const { default: FreshContributions } = await import('./Contributions')
    render(<FreshContributions />)
    fireEvent.click(screen.getByText('contributions.give'))
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Request failed'))
    fireEvent.click(screen.getByText('common.retry'))
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('RATE_LIMIT: limited'))
    fireEvent.click(screen.getByText('common.retry'))
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Request failed'))
    fireEvent.click(screen.getByText('common.retry'))
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(4))
    expect(screen.getByText('contributions.noCategories')).toBeInTheDocument()
  })

  it('pauses category loading while offline and retries when back online', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_CONTRIBUTION_API_URL', '')
    localStorage.setItem('accessToken', 'token-1')
    mockOnline(false)
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      status: 200,
      text: async () => JSON.stringify([{ id: 'cat2', name: 'Offering', currency: 'USD' }]),
    })
    vi.stubGlobal('fetch', fetchMock)
    const { default: FreshContributions } = await import('./Contributions')
    render(<FreshContributions />)
    expect(screen.getByRole('alert')).toHaveTextContent('contributions.offline')
    expect(fetchMock).not.toHaveBeenCalled()
    fireEvent.click(screen.getByText('contributions.give'))
    expect(screen.getByText(/^OFFLINE:/)).toBeInTheDocument()
    mockOnline(true)
    act(() => { window.dispatchEvent(new Event('online')) })
    expect(screen.queryByText('contributions.offline')).not.toBeInTheDocument()
    fireEvent.click(screen.getByText('common.retry'))
    await waitFor(() => expect(screen.getByRole('option', { name: 'Offering (USD)' })).toBeInTheDocument())
  })

  it('skips category loading when no API base is configured', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_CONTRIBUTION_API_URL', '')
    vi.stubEnv('VITE_API_BASE_URL', '')
    const fetchMock = vi.fn()
    vi.stubGlobal('fetch', fetchMock)
    const { default: FreshContributions } = await import('./Contributions')
    render(<FreshContributions />)
    fireEvent.click(screen.getByText('contributions.give'))
    expect(screen.getByText('contributions.noCategories')).toBeInTheDocument()
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('converts once to integer minor units and rejects dust amounts', async () => {
    const user = userEvent.setup()
    render(<Contributions />)
    await user.click(screen.getByText('contributions.newContribution'))
    await user.type(screen.getAllByDisplayValue('')[0], 'Test Member')
    await user.type(screen.getByRole('spinbutton'), '0.001')
    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => {
      expect(screen.getByRole('alert')).toBeInTheDocument()
    })
    expect(mockRecordAsync).not.toHaveBeenCalled()
  })

  it('rejects trailing-junk amounts that parseFloat would accept', async () => {
    const user = userEvent.setup()
    render(<Contributions />)
    await user.click(screen.getByText('contributions.newContribution'))
    await user.type(screen.getAllByDisplayValue('')[0], 'Test Member')
    fireEvent.change(screen.getByRole('spinbutton'), { target: { value: '100abc' } })
    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => {
      expect(screen.getByRole('alert')).toBeInTheDocument()
    })
    expect(mockRecordAsync).not.toHaveBeenCalled()
  })

  it('reuses one idempotency key per form open across retries', async () => {
    mockRecordAsync.mockRejectedValueOnce(new Error('boom')).mockResolvedValueOnce(undefined)
    const user = userEvent.setup()
    render(<Contributions />)
    await user.click(screen.getByText('contributions.newContribution'))
    await user.type(screen.getAllByDisplayValue('')[0], 'Test')
    await user.type(screen.getByRole('spinbutton'), '100')
    const formEl = document.querySelector('form')!
    fireEvent.submit(formEl)
    await waitFor(() => expect(mockRecordAsync).toHaveBeenCalledTimes(1))
    fireEvent.submit(formEl)
    await waitFor(() => expect(mockRecordAsync).toHaveBeenCalledTimes(2))
    const first = mockRecordAsync.mock.calls[0][0] as Record<string, unknown>
    const second = mockRecordAsync.mock.calls[1][0] as Record<string, unknown>
    expect(first.idempotencyKey).toEqual(expect.any(String))
    expect(second.idempotencyKey).toBe(first.idempotencyKey)
    expect(first.amountMinor).toBe(10000)
    expect(first).not.toHaveProperty('amount')
  })

  it('shows member history errors with retry', async () => {
    const refetch = vi.fn()
    vi.mocked(useContributionsList).mockReturnValue({ data: [], isLoading: false, isError: true, error: new Error('boom'), refetch } as any)
    render(<Contributions />)
    expect(await screen.findByRole('alert')).toHaveTextContent('boom')
    fireEvent.click(screen.getByText('common.retry'))
    expect(refetch).toHaveBeenCalled()
  })

  it('shows access denied for forbidden member history', async () => {
    vi.mocked(useContributionsList).mockReturnValue({ data: [], isLoading: false, isError: true, error: new ApiError('denied', { status: 403 }), refetch: vi.fn() } as any)
    render(<Contributions />)
    expect(await screen.findByRole('alert')).toHaveTextContent('contributions.accessDenied')
  })
})
