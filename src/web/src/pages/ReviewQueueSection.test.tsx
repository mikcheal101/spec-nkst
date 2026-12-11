import { render, screen, fireEvent, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { ReviewQueueSection } from './ReviewQueueSection'
import { showErrorToast } from '../shared/utils/swal'

// `t` for the mocked useTranslation, kept on a mutable object so a test can
// swap the translator identity if it needs to force a rerender.
const i18n = vi.hoisted(() => ({ t: (key: string, fallback?: string): string => fallback ?? key }))
vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: i18n.t }) }))
vi.mock('../shared/utils/swal', () => ({ showErrorToast: vi.fn() }))

const fetchMock = vi.fn()

function response(body: unknown, ok = true, status = 200) {
  return { ok, status, json: () => Promise.resolve(body) } as unknown as Response
}

beforeEach(() => {
  vi.clearAllMocks()
  fetchMock.mockReset()
  i18n.t = (key: string, fallback?: string) => fallback ?? key
  vi.stubGlobal('fetch', fetchMock)
})

afterEach(() => {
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
    expect(String(url)).not.toContain('?')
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
      expect(urls.some((u) => u.includes('match_result=MISMATCHED')
        && u.includes('from=2024-01-01T00%3A00%3A00.000Z')
        && u.includes('to=2024-02-01T00%3A00%3A00.000Z'))).toBe(true)
    })
  })

  it('reloads without a query string when Apply is pressed with no filters', async () => {
    fetchMock.mockResolvedValue(response([]))
    const user = userEvent.setup()
    render(<ReviewQueueSection />)
    await screen.findByText('No reconciliations found')

    await user.selectOptions(screen.getByLabelText('Match result'), 'UNMATCHED')
    await user.selectOptions(screen.getByLabelText('Match result'), '')
    await user.click(screen.getByText('Apply'))

    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2))
    expect(String(fetchMock.mock.calls[1][0])).not.toContain('?')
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
