import { render, screen, fireEvent, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { AuditTrailSection } from './AuditTrailSection'
import { showErrorToast } from '../shared/utils/swal'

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

const events = [
  { id: 'e1', actorId: 'u1', action: 'UPDATE', entityType: 'CATEGORY', entityId: 'c1', reasonCode: 'R1', occurredAt: '2024-01-15T10:00:00Z' },
  { id: 'e2' },
]

describe('AuditTrailSection', () => {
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
      expect(urls.some((u) => u.includes('entity_type=CONTRIBUTION')
        && u.includes('action=CREATE')
        && u.includes('from=2024-01-01T00%3A00%3A00.000Z')
        && u.includes('to=2024-02-01T00%3A00%3A00.000Z'))).toBe(true)
    })
  })

  it('clears the filters and reloads without a query string', async () => {
    fetchMock.mockResolvedValue(response([]))
    const user = userEvent.setup()
    render(<AuditTrailSection />)
    await screen.findByText('No audit events found')

    await user.type(screen.getByLabelText('Action'), 'DELETE')
    await user.click(screen.getByText('Clear'))

    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2))
    expect(String(fetchMock.mock.calls[1][0])).toContain('/api/v1/admin/audit-events')
    expect(String(fetchMock.mock.calls[1][0])).not.toContain('?')
    expect(screen.getByLabelText('Action')).toHaveValue('')
  })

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
