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
})

describe('fetchAuditEvents', () => {
  it('returns rows from the canonical endpoint', async () => {
    listEvents().mockResolvedValue({ data: { events: [{ id: '1' }] } })
    expect(await fetchAuditEvents()).toEqual({ rows: [{ id: '1' }], error: null })
  })

  it('passes server errors through verbatim', async () => {
    listEvents().mockResolvedValue({ error: 'Audit ledger read failed' })
    expect(await fetchAuditEvents()).toEqual({ rows: [], error: 'Audit ledger read failed' })
  })
})
