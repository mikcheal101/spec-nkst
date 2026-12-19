import { render, screen, fireEvent, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { RecordsSection, TotalsSection } from '../components/ContributionsAdminSections'
import { dayBoundISO } from '../logic/contributionsAdmin'
import { showErrorToast } from '../../../shared/utils/swal'

vi.mock('../logic/contributionsAdmin', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../logic/contributionsAdmin')>()
  return { ...actual, dayBoundISO: vi.fn(actual.dayBoundISO) }
})

// `t` for the mocked useTranslation, kept on a mutable object so a test can
// swap the translator identity if it needs to force a rerender.
const i18n = vi.hoisted(() => ({ t: (key: string, fallback?: string): string => fallback ?? key }))
vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: i18n.t }) }))
vi.mock('../../../shared/utils/swal', () => ({ showErrorToast: vi.fn() }))

const fetchMock = vi.fn()

function response(body: unknown, ok = true, status = 200) {
  return { ok, status, json: () => Promise.resolve(body) } as unknown as Response
}

beforeEach(() => {
  vi.clearAllMocks()
  fetchMock.mockReset()
  localStorage.setItem('accessToken', 'tok')
  i18n.t = (key: string, fallback?: string) => fallback ?? key
  vi.stubGlobal('fetch', fetchMock)
})

afterEach(() => {
  localStorage.clear()
  vi.unstubAllGlobals()
})

const recordRows = [
  { id: 'r1', amountMinor: 10000, currency: 'NGN', status: 'settled', categoryId: 1, createdAt: '2024-01-15T10:00:00Z' },
  { id: 'r2' },
  { id: 'r4', amountMinor: 500 },
]

describe('RecordsSection', () => {
  it('loads records, sends the token, and renders rows', async () => {
    localStorage.setItem('accessToken', 'tok')
    fetchMock.mockResolvedValueOnce(response({ data: recordRows }))
    render(<RecordsSection />)

    expect(screen.getByText('common.loading')).toBeInTheDocument()
    expect(await screen.findByText('r1')).toBeInTheDocument()
    expect(screen.getByText('NGN 100.00')).toBeInTheDocument()

    const [url, init] = fetchMock.mock.calls[0]
    expect(String(url)).toContain('/api/v1/admin/contributions')
    expect((init.headers as Record<string, string>).Authorization).toBe('Bearer tok')
  })

  // Regression: `load` used to read `f` through a default parameter while being
  // memoized on [t], so Apply sent the filters captured on the first render
  // (empty) instead of the typed ones.
  it('builds the query string from the current filters when Apply is pressed', async () => {
    fetchMock.mockResolvedValue(response({ data: [] }))
    const user = userEvent.setup()
    render(<RecordsSection />)
    await screen.findByText('No records found')

    await user.type(screen.getByLabelText('Category'), '50')
    await user.selectOptions(screen.getByLabelText('Status'), 'settled')
    fireEvent.change(screen.getByLabelText('From'), { target: { value: '2024-01-01' } })
    fireEvent.change(screen.getByLabelText('To'), { target: { value: '2024-02-01' } })
    await user.click(screen.getByText('Apply'))

    await waitFor(() => {
      const urls = fetchMock.mock.calls.map(([u]) => String(u))
      const fromISO = new Date(2024, 0, 1).toISOString()
      const toISO = new Date(2024, 1, 1, 23, 59, 59, 999).toISOString()
      expect(urls.some((u) => u.includes('category_id=50')
        && u.includes('status=settled')
        && u.includes(`from=${encodeURIComponent(fromISO)}`)
        && u.includes(`to=${encodeURIComponent(toISO)}`)
        && u.includes('page=0')
        && u.includes('size=20'))).toBe(true)
    })
  })

  it('submits the form and clears the filters, reloading with paging only', async () => {
    fetchMock.mockResolvedValue(response([]))
    const user = userEvent.setup()
    render(<RecordsSection />)
    await screen.findByText('No records found')

    await user.click(screen.getByText('Apply'))
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2))

    await user.type(screen.getByLabelText('Category'), '9')
    await user.click(screen.getByText('Clear'))

    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(3))
    const cleared = String(fetchMock.mock.calls[2][0])
    expect(cleared).toContain('/api/v1/admin/contributions')
    expect(cleared).toContain('page=0')
    expect(cleared).not.toContain('category_id')
    expect(screen.getByLabelText('Category')).toHaveValue('')
  })

  it('short-circuits without a token instead of calling bare', async () => {
    localStorage.removeItem('accessToken')
    render(<RecordsSection />)
    expect(await screen.findByRole('alert')).toHaveTextContent('Sign in required')
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('caps unbounded lists with a pager instead of handing them to the table', async () => {
    fetchMock.mockResolvedValue(response({ data: Array.from({ length: 25 }, (_, i) => ({ id: `r${i}` })) }))
    const user = userEvent.setup()
    render(<RecordsSection />)
    expect(await screen.findByText('r0')).toBeInTheDocument()
    expect(screen.queryByText('r24')).not.toBeInTheDocument()
    expect(screen.getByText('Showing 1–20 of 25')).toBeInTheDocument()
    await user.click(screen.getByText('Next'))
    expect(await screen.findByText('r24')).toBeInTheDocument()
    expect(screen.queryByText('r0')).not.toBeInTheDocument()
    expect(screen.getByText('Showing 21–25 of 25')).toBeInTheDocument()
  })

  it('shows a field error for invalid dates without fetching', async () => {
    fetchMock.mockResolvedValue(response({ data: [] }))
    const user = userEvent.setup()
    render(<RecordsSection />)
    await screen.findByText('No records found')

    vi.mocked(dayBoundISO).mockReturnValueOnce({ iso: null, error: 'Invalid date: bad' })
    fireEvent.change(screen.getByLabelText('From'), { target: { value: '2024-01-01' } })
    await user.click(screen.getByText('Apply'))

    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid date')
    expect(fetchMock).toHaveBeenCalledTimes(1)
    expect(screen.getByLabelText('From')).toHaveAttribute('aria-invalid', 'true')
  })

  it('shows access denied on 403 without toasting', async () => {
    fetchMock.mockResolvedValueOnce(response({ message: 'Forbidden' }, false, 403))
    render(<RecordsSection />)
    expect(await screen.findByRole('alert')).toHaveTextContent('Access denied. Records require a church admin role.')
    expect(showErrorToast).not.toHaveBeenCalled()
  })

  it('shows the API error, toasts it, and retries successfully', async () => {
    fetchMock.mockResolvedValueOnce(response({ error: 'Server down' }, false, 500))
    const user = userEvent.setup()
    render(<RecordsSection />)

    expect(await screen.findByRole('alert')).toHaveTextContent('Server down')
    expect(showErrorToast).toHaveBeenCalledWith('Server down')

    fetchMock.mockResolvedValueOnce(response({ data: [{ id: 'again' }] }))
    await user.click(screen.getByText('Retry'))
    expect(await screen.findByText('again')).toBeInTheDocument()
  })

  it('falls back to the HTTP status when the body has no message', async () => {
    fetchMock.mockResolvedValueOnce(response({}, false, 500))
    render(<RecordsSection />)
    expect(await screen.findByText(/Request failed \(500\)/)).toBeInTheDocument()
    expect(showErrorToast).toHaveBeenCalledWith('Request failed (500)')
  })

  it('handles network failures with the generic error', async () => {
    fetchMock.mockRejectedValueOnce(new Error('offline'))
    render(<RecordsSection />)
    expect(await screen.findByText(/common\.error/)).toBeInTheDocument()
    expect(showErrorToast).toHaveBeenCalledWith('common.error')
  })

  it('handles unparseable bodies and non-array payloads as empty', async () => {
    fetchMock.mockResolvedValueOnce({ ok: true, status: 200, json: () => Promise.reject(new Error('bad json')) })
    render(<RecordsSection />)
    expect(await screen.findByText('No records found')).toBeInTheDocument()
  })
})

describe('TotalsSection', () => {
  it('renders per-currency totals', async () => {
    fetchMock.mockResolvedValueOnce(response({ data: { NGN: 10000, USD: 250 } }))
    render(<TotalsSection />)
    expect(await screen.findByText('NGN 100.00')).toBeInTheDocument()
    expect(screen.getByText('USD 2.50')).toBeInTheDocument()
  })

  it('refreshes totals on demand', async () => {
    fetchMock.mockResolvedValue(response({ data: { NGN: 10000 } }))
    const user = userEvent.setup()
    render(<TotalsSection />)
    await screen.findByText('NGN 100.00')
    await user.click(screen.getByText('Refresh'))
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2))
  })

  it('shows access denied on 403', async () => {
    fetchMock.mockResolvedValueOnce(response({ message: 'Forbidden' }, false, 403))
    render(<TotalsSection />)
    expect(await screen.findByRole('alert')).toHaveTextContent('Access denied. Totals require a church admin role.')
  })

  it('shows the API error and retries successfully', async () => {
    fetchMock.mockResolvedValueOnce(response({ message: 'Nope' }, false, 500))
    const user = userEvent.setup()
    render(<TotalsSection />)

    expect(await screen.findByRole('alert')).toHaveTextContent('Nope')
    expect(showErrorToast).toHaveBeenCalledWith('Nope')

    fetchMock.mockResolvedValueOnce(response({ data: { NGN: 500 } }))
    await user.click(screen.getByText('Retry'))
    expect(await screen.findByText('NGN 5.00')).toBeInTheDocument()
  })

  it('handles null totals and network failures', async () => {
    fetchMock.mockResolvedValueOnce(response(null))
    const { unmount } = render(<TotalsSection />)
    expect(await screen.findByText('No settled totals yet')).toBeInTheDocument()
    unmount()

    fetchMock.mockRejectedValueOnce(new Error('offline'))
    render(<TotalsSection />)
    expect(await screen.findByText(/common\.error/)).toBeInTheDocument()
  })
})
