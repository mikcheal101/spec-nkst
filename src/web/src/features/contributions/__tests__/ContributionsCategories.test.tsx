import { render, screen, fireEvent, waitFor, act } from '@testing-library/react'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return { ...actual, useNavigate: () => vi.fn(), useParams: () => ({ id: '1' }), useSearchParams: () => [new URLSearchParams(), vi.fn()] }
})
vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn() } }))
vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => ({
    user: { username: 'admin', permissions: ['can_read_members'], churchId: '1', roles: ['ADMIN'] },
    login: vi.fn(), logout: vi.fn(), loading: false,
  }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))
vi.mock('../../../shared/utils/swal', () => ({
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

import { useContributionsList, useRecordContribution } from '../hooks/useContributions'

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

describe('Contributions categories', () => {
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
    const { default: FreshContributions } = await import('../components/Contributions')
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
    const { ApiError: FreshApiError } = await import('../../../shared/utils/error')
    const fetchMock = vi.fn()
      .mockRejectedValueOnce('boom')
      .mockRejectedValueOnce(new FreshApiError('limited', { code: 'RATE_LIMIT' }))
      .mockResolvedValueOnce({ ok: false, status: 503, text: async () => '' })
      .mockResolvedValueOnce({ ok: true, status: 200, text: async () => 'null' })
    vi.stubGlobal('fetch', fetchMock)
    const { default: FreshContributions } = await import('../components/Contributions')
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
    const { default: FreshContributions } = await import('../components/Contributions')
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

  it('loads categories from same-origin relative URLs when no API base is configured', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_CONTRIBUTION_API_URL', '')
    vi.stubEnv('VITE_API_BASE_URL', '')
    localStorage.setItem('accessToken', 'token-1')
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      status: 200,
      text: async () => JSON.stringify([{ id: 'cat2', name: 'Offering', currency: 'USD' }]),
    })
    vi.stubGlobal('fetch', fetchMock)
    const { default: FreshContributions } = await import('../components/Contributions')
    render(<FreshContributions />)
    fireEvent.click(screen.getByText('contributions.give'))
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(1))
    expect(String(fetchMock.mock.calls[0][0])).toBe('/api/v1/contributions/categories')
    expect(await screen.findByRole('option', { name: 'Offering (USD)' })).toBeInTheDocument()
  })

})
