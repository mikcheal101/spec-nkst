import { render, screen, fireEvent, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { AuditTrailSection } from './AuditTrailSection'
import { requestTrailPage } from '../api/auditTrailApi'
import { showErrorToast } from '../../../shared/utils/swal'

vi.mock('../api/auditTrailApi', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../api/auditTrailApi')>()
  return { ...actual, requestTrailPage: vi.fn(actual.requestTrailPage) }
})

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

const events = [
  { id: 'e1', actorId: 'u1', action: 'UPDATE', entityType: 'CATEGORY', entityId: 'c1', reasonCode: 'R1', occurredAt: '2024-01-15T10:00:00Z' },
  { id: 'e2' },
]

describe('AuditTrailSection load', () => {
  it('loads the audit trail on mount, sends the token, and renders events', async () => {
    localStorage.setItem('accessToken', 'tok')
    fetchMock.mockResolvedValueOnce(response(events))
    render(<AuditTrailSection />)

    expect(screen.getByText('common.loading')).toBeInTheDocument()
    expect(await screen.findByText('e1')).toBeInTheDocument()
    expect(screen.getByText('u1')).toBeInTheDocument()
    expect(screen.getByText('UPDATE')).toBeInTheDocument()
    expect(screen.getByText('c1')).toBeInTheDocument()
    expect(screen.getByText('R1')).toBeInTheDocument()
    // Second event has no fields at all: the date render falls back to an empty cell.
    expect(screen.getByText('e2')).toBeInTheDocument()

    const [url, init] = fetchMock.mock.calls[0]
    expect(String(url)).toContain('/api/v1/admin/audit-events')
    expect((init.headers as Record<string, string>).Authorization).toBe('Bearer tok')
  })
})

describe('AuditTrailSection filters apply', () => {
  it('reloads with the query string built from the current filters when Apply is pressed', async () => {
    fetchMock.mockResolvedValue(response([]))
    const user = userEvent.setup()
    render(<AuditTrailSection />)
    await screen.findByText('No audit events found')

    await user.selectOptions(screen.getByLabelText('Entity type'), 'CONTRIBUTION')
    await user.type(screen.getByLabelText('Action'), 'CREATE')
    fireEvent.change(screen.getByLabelText('From'), { target: { value: '2024-01-01' } })
    fireEvent.change(screen.getByLabelText('To'), { target: { value: '2024-02-01' } })
    await user.click(screen.getByText('Apply'))

    await waitFor(() => {
      const urls = fetchMock.mock.calls.map(([u]) => String(u))
      const fromISO = new Date(2024, 0, 1).toISOString()
      const toISO = new Date(2024, 1, 1, 23, 59, 59, 999).toISOString()
      expect(urls.some((u) => u.includes('entity_type=CONTRIBUTION')
        && u.includes('action=CREATE')
        && u.includes(`from=${encodeURIComponent(fromISO)}`)
        && u.includes(`to=${encodeURIComponent(toISO)}`)
        && !u.includes('page=')
        && !u.includes('size='))).toBe(true)
    })
  })
})

describe('AuditTrailSection filters clear', () => {
  it('clears the filters and reloads with paging only', async () => {
    fetchMock.mockResolvedValue(response([]))
    const user = userEvent.setup()
    render(<AuditTrailSection />)
    await screen.findByText('No audit events found')

    await user.type(screen.getByLabelText('Action'), 'DELETE')
    await user.click(screen.getByText('Clear'))

    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2))
    const cleared = String(fetchMock.mock.calls[1][0])
    expect(cleared).toContain('/api/v1/admin/audit-events')
    expect(cleared).not.toContain('page=')
    expect(cleared).not.toContain('action=')
    expect(screen.getByLabelText('Action')).toHaveValue('')
  })
})

describe('AuditTrailSection pager and dates', () => {
  it('caps unbounded lists with a pager instead of handing them to the table', async () => {
    fetchMock.mockResolvedValue(response(Array.from({ length: 21 }, (_, i) => ({ id: `e${i}` }))))
    const user = userEvent.setup()
    render(<AuditTrailSection />)
    expect(await screen.findByText('e0')).toBeInTheDocument()
    expect(screen.queryByText('e20')).not.toBeInTheDocument()
    expect(screen.getByText('Showing 1–20 of 21')).toBeInTheDocument()
    await user.click(screen.getByText('Next'))
    expect(await screen.findByText('e20')).toBeInTheDocument()
    expect(screen.getByText('Showing 21–21 of 21')).toBeInTheDocument()
  })

  it('shows a field error for invalid dates without fetching', async () => {
    fetchMock.mockResolvedValue(response([]))
    const user = userEvent.setup()
    render(<AuditTrailSection />)
    await screen.findByText('No audit events found')

    vi.mocked(requestTrailPage).mockResolvedValueOnce({ rows: [], error: null, denied: false, dateError: 'Invalid date: bad' })
    fireEvent.change(screen.getByLabelText('To'), { target: { value: '2024-02-01' } })
    await user.click(screen.getByText('Apply'))

    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid date')
    expect(fetchMock).toHaveBeenCalledTimes(1)
  })
})

describe('AuditTrailSection denial and errors', () => {
  it('shows access denied on 403 without toasting', async () => {
    fetchMock.mockResolvedValueOnce(response({ message: 'Forbidden' }, false, 403))
    render(<AuditTrailSection />)
    expect(await screen.findByRole('alert')).toHaveTextContent('Access denied. Audit trail requires a church admin role.')
    expect(showErrorToast).not.toHaveBeenCalled()
  })

  it('shows the API error, toasts it, and retries successfully', async () => {
    fetchMock.mockResolvedValueOnce(response({ error: 'Server down' }, false, 500))
    const user = userEvent.setup()
    render(<AuditTrailSection />)

    expect(await screen.findByRole('alert')).toHaveTextContent('Server down')
    expect(showErrorToast).toHaveBeenCalledWith('Server down')

    fetchMock.mockResolvedValueOnce(response([{ id: 'again' }]))
    await user.click(screen.getByText('Retry'))
    expect(await screen.findByText('again')).toBeInTheDocument()
  })

  it('handles network failures with the generic error', async () => {
    fetchMock.mockRejectedValueOnce(new Error('offline'))
    render(<AuditTrailSection />)
    expect(await screen.findByText(/common\.error/)).toBeInTheDocument()
    expect(showErrorToast).toHaveBeenCalledWith('common.error')
  })

  it('handles unparseable bodies and non-array payloads as empty', async () => {
    fetchMock.mockResolvedValueOnce({ ok: true, status: 200, json: () => Promise.reject(new Error('bad json')) })
    const { unmount } = render(<AuditTrailSection />)
    expect(await screen.findByText('No audit events found')).toBeInTheDocument()

    unmount()
    fetchMock.mockResolvedValueOnce(response({ items: [] }))
    render(<AuditTrailSection />)
    expect(await screen.findByText('No audit events found')).toBeInTheDocument()
  })
})
