import { fetchAuditEvents, toAuditRows } from './auditLedgerApi'
import { auditApi } from '../../../services/api'

vi.mock('../../../services/api', async () => {
  const actual = await vi.importActual<typeof import('../../../services/api')>('../../../services/api')
  return { ...actual, auditApi: { ...actual.auditApi, listEvents: vi.fn() } }
})

const listEvents = () => vi.mocked(auditApi.listEvents)

beforeEach(() => {
  vi.clearAllMocks()
})

describe('toAuditRows', () => {
  it('passes bare arrays through', () => {
    expect(toAuditRows([{ id: '1' }])).toEqual([{ id: '1' }])
  })

  it('reads the ledger events envelope', () => {
    expect(toAuditRows({ events: [{ id: '1' }], total: 1 })).toEqual([{ id: '1' }])
  })

  it('reads the legacy page content envelope', () => {
    expect(toAuditRows({ content: [{ id: '1' }] })).toEqual([{ id: '1' }])
  })

  it('yields zero rows for unknown shapes instead of throwing', () => {
    expect(toAuditRows(null)).toEqual([])
    expect(toAuditRows(undefined)).toEqual([])
    expect(toAuditRows('nope')).toEqual([])
    expect(toAuditRows({ total: 0 })).toEqual([])
  })

  it('maps the ledger snake_case contract payload to display fields', () => {
    expect(toAuditRows({
      events: [{
        event_id: 'evt-1',
        occurred_at: '2026-01-02T03:04:05Z',
        actor_id: 7,
        target_type: 'MEMBER',
        target_id: 42,
        action: 'MEMBER_UPDATE',
        outcome: 'SUCCESS',
      }],
      total: 1,
    })).toEqual([{
      id: 'evt-1',
      occurredAt: '2026-01-02T03:04:05Z',
      actorUserId: 7,
      action: 'MEMBER_UPDATE',
      resourceType: 'MEMBER',
      resourceId: '42',
      outcome: 'SUCCESS',
    }])
  })

  it('prefers a valid camelCase alias over a non-string snake_case one', () => {
    expect(toAuditRows([{
      occurred_at: 123,
      occurredAt: '2026-01-02T03:04:05Z',
      action: 5,
      event_type: 'LOGIN',
    }])).toEqual([{
      id: 'audit-row-0',
      occurredAt: '2026-01-02T03:04:05Z',
      action: 'LOGIN',
    }])
  })

  it('rejects NaN scalars and gives id-less rows unique keys', () => {
    const rows = toAuditRows([{ actor_id: Number.NaN }, { actor_id: Number.NaN }])
    expect(rows[0].actorUserId).toBeUndefined()
    expect(rows[0].id).toBe('audit-row-0')
    expect(rows[1].id).toBe('audit-row-1')
  })
})

describe('fetchAuditEvents', () => {
  it('returns rows from the canonical endpoint with the envelope fields', async () => {
    listEvents().mockResolvedValue({ data: { events: [{ id: '1' }], total: 1, page: 1, size: 20 } })
    expect(await fetchAuditEvents()).toEqual({ rows: [{ id: '1' }], total: 1, page: 1, size: 20, error: null })
    expect(listEvents()).toHaveBeenCalledWith({ page: 1, size: 20 })
  })

  it('threads page, size and filters through as request params', async () => {
    listEvents().mockResolvedValue({ data: { events: [{ id: '2' }], total: 45, page: 2, size: 20 } })
    expect(await fetchAuditEvents({ page: 2, size: 20, action: 'LOGIN', actor: 'u1' })).toEqual({
      rows: [{ id: '2' }], total: 45, page: 2, size: 20, error: null,
    })
    expect(listEvents()).toHaveBeenCalledWith({ page: 2, size: 20, action: 'LOGIN', actor: 'u1' })
  })

  it('maps the auth Spring page envelope to the one-based portal page', async () => {
    listEvents().mockResolvedValue({
      data: { content: [{ id: '1' }], totalElements: 45, totalPages: 3, number: 0, size: 20 },
    })
    expect(await fetchAuditEvents()).toEqual({
      rows: [{ id: '1' }], total: 45, page: 1, size: 20, error: null,
    })
  })

  it('converts a zero-based Spring page number to the display page', async () => {
    listEvents().mockResolvedValue({
      data: { content: [{ id: '2' }], totalElements: 45, totalPages: 3, number: 1, size: 20 },
    })
    expect((await fetchAuditEvents({ page: 2 })).page).toBe(2)
  })

  it('ignores a non-finite total and falls through to totalElements', async () => {
    listEvents().mockResolvedValue({
      data: { events: [{ id: '1' }], total: Number.NaN, totalElements: 7, number: 0, size: 20 },
    })
    const result = await fetchAuditEvents()
    expect(result.total).toBe(7)
    expect(result.page).toBe(1)
  })

  it('keeps a 45-total envelope when one page holds few rows', async () => {
    listEvents().mockResolvedValue({ data: { events: [{ id: '1' }], total: 45, page: 1, size: 20 } })
    const result = await fetchAuditEvents({ page: 1 })
    expect(result.total).toBe(45)
    expect(result.page).toBe(1)
    expect(result.size).toBe(20)
  })

  it('falls back to the requested window when the envelope omits it', async () => {
    listEvents().mockResolvedValue({ data: { events: [{ id: '1' }, { id: '2' }] } })
    expect(await fetchAuditEvents({ page: 3, size: 10 })).toEqual({
      rows: [{ id: '1' }, { id: '2' }], total: 2, page: 3, size: 10, error: null,
    })
  })

  it('passes server errors through verbatim', async () => {
    listEvents().mockResolvedValue({ error: 'Audit ledger read failed' })
    expect(await fetchAuditEvents({ page: 2 })).toEqual({
      rows: [], total: 0, page: 2, size: 20, error: 'Audit ledger read failed',
    })
  })
})
