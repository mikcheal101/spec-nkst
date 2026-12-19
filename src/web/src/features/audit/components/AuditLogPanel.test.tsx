import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { AuditLogPanel } from './AuditLogPanel'
import { auditApi } from '../../../services/api'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (_key: string, fallback?: string) => fallback ?? _key }),
}))

const mockHasPermission = vi.fn()

vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => ({ hasPermission: mockHasPermission }),
}))

vi.mock('../../../services/api', async () => {
  const actual = await vi.importActual<typeof import('../../../services/api')>('../../../services/api')
  return { ...actual, auditApi: { ...actual.auditApi, listServerPage: vi.fn(), listEvents: vi.fn() } }
})

const listEvents = () => vi.mocked(auditApi.listEvents)

const ROW = {
  id: '5f0c6a1e-8f43-4d0e-9c2a-1b7e4c5d6a70',
  action: 'MEMBER_TIER_UPGRADED',
  actorUsername: 'audit-admin',
  actorUserId: 1,
  resourceType: 'MEMBER',
  resourceId: '42',
  outcome: 'SUCCESS',
  occurredAt: '2026-12-10T09:30:00Z',
}

beforeEach(() => {
  vi.clearAllMocks()
  mockHasPermission.mockReturnValue(true)
  listEvents().mockResolvedValue({ data: { events: [ROW], total: 1, page: 1, size: 50 } })
})

describe('AuditLogPanel ledger read', () => {
  it('reads the auth-owned audit endpoint, never the raw server-page API', async () => {
    render(<AuditLogPanel />)
    await waitFor(() => expect(listEvents()).toHaveBeenCalledTimes(1))
    expect(listEvents()).toHaveBeenCalledWith({ page: 1, size: 20 })
    expect(auditApi.listServerPage).not.toHaveBeenCalled()
    expect(await screen.findByText('MEMBER_TIER_UPGRADED')).toBeInTheDocument()
  })

  it('renders the auth Spring page envelope as the one-based display page', async () => {
    listEvents().mockResolvedValue({
      data: { content: [ROW], totalElements: 45, totalPages: 3, number: 0, size: 20 },
    })
    render(<AuditLogPanel />)
    expect(await screen.findByText(/Page 1 of 3/)).toBeInTheDocument()
    expect(screen.getByText(/45 events/)).toBeInTheDocument()
    expect(screen.getByText('MEMBER_TIER_UPGRADED')).toBeInTheDocument()
  })

  it('renders ledger rows with actor and outcome', async () => {
    render(<AuditLogPanel />)
    expect(await screen.findByText('audit-admin')).toBeInTheDocument()
    expect(screen.getByText('SUCCESS')).toBeInTheDocument()
  })

  it('shows the empty state when the ledger returns no events', async () => {
    listEvents().mockResolvedValue({ data: { events: [], total: 0, page: 1, size: 50 } })
    render(<AuditLogPanel />)
    expect(await screen.findByText('No audit logs found')).toBeInTheDocument()
  })
})

describe('AuditLogPanel states', () => {
  it('shows the server error message when the ledger read fails', async () => {
    listEvents().mockResolvedValue({ error: 'Audit ledger read failed' })
    render(<AuditLogPanel />)
    expect(await screen.findByText('Audit ledger read failed')).toBeInTheDocument()
  })

  it('hides the panel when the AUDIT:READ gate denies access', async () => {
    mockHasPermission.mockReturnValue(false)
    render(<AuditLogPanel />)
    expect(await screen.findByText("You don't have permission to view audit logs.")).toBeInTheDocument()
    expect(listEvents()).not.toHaveBeenCalled()
  })

  it('denies SETTINGS:READ-only users and never reads the ledger', async () => {
    mockHasPermission.mockImplementation((req: string[]) => req.includes('SETTINGS:READ'))
    render(<AuditLogPanel />)
    expect(await screen.findByText("You don't have permission to view audit logs.")).toBeInTheDocument()
    expect(listEvents()).not.toHaveBeenCalled()
  })

  it('grants access to AUDIT:READ holders without legacy settings roles', async () => {
    mockHasPermission.mockImplementation((req: string[]) => req.includes('AUDIT:READ'))
    render(<AuditLogPanel />)
    expect(await screen.findByText('MEMBER_TIER_UPGRADED')).toBeInTheDocument()
  })
})

describe('AuditLogPanel access and filter', () => {
  it('sends action and actor filters as request params instead of filtering one page', async () => {
    const user = userEvent.setup()
    render(<AuditLogPanel />)
    await screen.findByText('MEMBER_TIER_UPGRADED')

    await user.type(screen.getByPlaceholderText('Filter action'), 'denied')
    await user.type(screen.getByPlaceholderText('Filter actor'), 'admin')
    await user.click(screen.getByText('Apply Filters'))

    await waitFor(() => expect(listEvents()).toHaveBeenLastCalledWith({
      page: 1, size: 20, action: 'denied', actor: 'admin',
    }))
  })
})

describe('AuditLogPanel paging', () => {
  it('renders Previous/Next from a 45-total envelope', async () => {
    listEvents().mockResolvedValue({ data: { events: [ROW], total: 45, page: 1, size: 20 } })
    render(<AuditLogPanel />)
    expect(await screen.findByText(/Page 1 of 3/)).toBeInTheDocument()
    expect(screen.getByText(/45 events/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Previous' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Next' })).toBeEnabled()
  })

  it('requests page=2 and disables Next on the last page', async () => {
    const user = userEvent.setup()
    listEvents().mockImplementation((params: any) => Promise.resolve({
      data: { events: [{ ...ROW, id: `row-${params.page}`, action: `PAGE_${params.page}` }], total: 45, page: params.page, size: params.size },
    }))
    render(<AuditLogPanel />)
    await screen.findByText('PAGE_1')

    await user.click(screen.getByRole('button', { name: 'Next' }))
    await screen.findByText('PAGE_2')
    await waitFor(() => expect(listEvents()).toHaveBeenLastCalledWith({ page: 2, size: 20 }))
    expect(await screen.findByText(/Page 2 of 3/)).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Next' }))
    await screen.findByText('PAGE_3')
    expect(await screen.findByText(/Page 3 of 3/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Next' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Previous' })).toBeEnabled()
  })
})

describe('AuditLogPanel payload safety', () => {
  it('never renders raw payloads, secrets, or correlation ids', async () => {
    listEvents().mockResolvedValue({
      data: {
        events: [{
          ...ROW,
          correlationId: '0b6f9d2c-secret',
          ipAddress: '10.0.0.1',
          userAgent: 'secret-agent',
          beforeJson: '{"secret":"before"}',
          afterJson: '{"secret":"after"}',
        }],
      },
    })
    render(<AuditLogPanel />)
    await screen.findByText('MEMBER_TIER_UPGRADED')
    expect(screen.queryByText('0b6f9d2c-secret')).not.toBeInTheDocument()
    expect(screen.queryByText('10.0.0.1')).not.toBeInTheDocument()
    expect(screen.queryByText('secret-agent')).not.toBeInTheDocument()
    expect(screen.queryByText('{"secret":"before"}')).not.toBeInTheDocument()
    expect(screen.queryByText('{"secret":"after"}')).not.toBeInTheDocument()
  })
})
