import { render, screen, fireEvent, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { ReviewQueueSection } from '../components/ReviewQueueSection'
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

const reconRows = [
  { id: 'rec1', contributionId: 'c1', gatewayReference: 'GW-1', gatewayEventId: 'evt-1', matchResult: 'MISMATCHED', createdAt: '2024-01-15T10:00:00Z', updatedAt: '2024-01-16T10:00:00Z' },
  { id: 'rec2', contributionId: 'c2', gatewayReference: 'GW-2', matchResult: 'UNMATCHED' },
]

describe('ReviewQueueSection', () => {
  it('loads on mount, sends the token, and renders rows', async () => {
    localStorage.setItem('accessToken', 'tok')
    fetchMock.mockResolvedValueOnce(response(reconRows))
    render(<ReviewQueueSection />)

    expect(screen.getByText('common.loading')).toBeInTheDocument()
    expect(await screen.findByText('GW-1')).toBeInTheDocument()
    expect(screen.getByText('c1')).toBeInTheDocument()
    expect(screen.getAllByText('MISMATCHED').length).toBeGreaterThan(0)
    expect(screen.getByText(new Date('2024-01-15T10:00:00Z').toLocaleString())).toBeInTheDocument()
    expect(screen.getByText(new Date('2024-01-16T10:00:00Z').toLocaleString())).toBeInTheDocument()

    const [url, init] = fetchMock.mock.calls[0]
    expect(String(url)).toContain('/api/v1/admin/reconciliations')
    expect(String(url)).toContain('page=0')
    expect(String(url)).toContain('size=20')
    expect((init.headers as Record<string, string>).Authorization).toBe('Bearer tok')
  })

  it('builds the query string from the current filters when Apply is pressed', async () => {
    fetchMock.mockResolvedValue(response([]))
    const user = userEvent.setup()
    render(<ReviewQueueSection />)
    await screen.findByText('No reconciliations found')

    await user.selectOptions(screen.getByLabelText('Match result'), 'MISMATCHED')
    fireEvent.change(screen.getByLabelText('From'), { target: { value: '2024-01-01' } })
    fireEvent.change(screen.getByLabelText('To'), { target: { value: '2024-02-01' } })
    await user.click(screen.getByText('Apply'))

    await waitFor(() => {
      const urls = fetchMock.mock.calls.map(([u]) => String(u))
      const fromISO = new Date(2024, 0, 1).toISOString()
      const toISO = new Date(2024, 1, 1, 23, 59, 59, 999).toISOString()
      expect(urls.some((u) => u.includes('match_result=MISMATCHED')
        && u.includes(`from=${encodeURIComponent(fromISO)}`)
        && u.includes(`to=${encodeURIComponent(toISO)}`)
        && u.includes('page=0')
        && u.includes('size=20'))).toBe(true)
    })
  })

  it('reloads with paging only when Apply is pressed with no filters', async () => {
    fetchMock.mockResolvedValue(response([]))
    const user = userEvent.setup()
    render(<ReviewQueueSection />)
    await screen.findByText('No reconciliations found')

    await user.selectOptions(screen.getByLabelText('Match result'), 'UNMATCHED')
    await user.selectOptions(screen.getByLabelText('Match result'), '')
    await user.click(screen.getByText('Apply'))

    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2))
    const reloaded = String(fetchMock.mock.calls[1][0])
    expect(reloaded).toContain('page=0')
    expect(reloaded).not.toContain('match_result')
  })

  it('caps unbounded lists with a pager instead of handing them to the table', async () => {
    fetchMock.mockResolvedValue(response(Array.from({ length: 22 }, (_, i) => ({ id: `rec${i}`, gatewayReference: `GW-${i}` }))))
    const user = userEvent.setup()
    render(<ReviewQueueSection />)
    expect(await screen.findByText('GW-0')).toBeInTheDocument()
    expect(screen.queryByText('GW-21')).not.toBeInTheDocument()
    expect(screen.getByText('Showing 1–20 of 22')).toBeInTheDocument()
    await user.click(screen.getByText('Next'))
    expect(await screen.findByText('GW-21')).toBeInTheDocument()
    expect(screen.getByText('Showing 21–22 of 22')).toBeInTheDocument()
  })

  it('shows a field error for invalid dates without fetching', async () => {
    fetchMock.mockResolvedValue(response([]))
    const user = userEvent.setup()
    render(<ReviewQueueSection />)
    await screen.findByText('No reconciliations found')

    vi.mocked(dayBoundISO).mockReturnValueOnce({ iso: null, error: 'Invalid date: bad' })
    fireEvent.change(screen.getByLabelText('From'), { target: { value: '2024-01-01' } })
    await user.click(screen.getByText('Apply'))

    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid date')
    expect(fetchMock).toHaveBeenCalledTimes(1)
  })

  it('shows access denied on 403 without toasting', async () => {
    fetchMock.mockResolvedValueOnce(response({ message: 'Forbidden' }, false, 403))
    render(<ReviewQueueSection />)
    expect(await screen.findByRole('alert')).toHaveTextContent('Access denied. Reconciliation review requires a church admin role.')
    expect(showErrorToast).not.toHaveBeenCalled()
  })

  it('shows the API error, toasts it, and retries successfully', async () => {
    fetchMock.mockResolvedValueOnce(response({ error: 'Server down' }, false, 500))
    const user = userEvent.setup()
    render(<ReviewQueueSection />)

    expect(await screen.findByRole('alert')).toHaveTextContent('Server down')
    expect(showErrorToast).toHaveBeenCalledWith('Server down')

    fetchMock.mockResolvedValueOnce(response([{ id: 'again', gatewayReference: 'GW-AGAIN' }]))
    await user.click(screen.getByText('Retry'))
    expect(await screen.findByText('GW-AGAIN')).toBeInTheDocument()
  })

  it('handles network failures with the generic error', async () => {
    fetchMock.mockRejectedValueOnce(new Error('offline'))
    render(<ReviewQueueSection />)
    expect(await screen.findByText(/common\.error/)).toBeInTheDocument()
    expect(showErrorToast).toHaveBeenCalledWith('common.error')
  })

  it('treats a non-array payload as empty', async () => {
    fetchMock.mockResolvedValueOnce(response({ data: { unexpected: true } }))
    render(<ReviewQueueSection />)
    expect(await screen.findByText('No reconciliations found')).toBeInTheDocument()
  })
})
