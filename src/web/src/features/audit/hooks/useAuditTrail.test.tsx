import { act, renderHook, waitFor } from '@testing-library/react'
import { useAuditTrail } from './useAuditTrail'
import { requestTrailPage } from '../api/auditTrailApi'

vi.mock('../api/auditTrailApi', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../api/auditTrailApi')>()
  return { ...actual, requestTrailPage: vi.fn(actual.requestTrailPage) }
})

const i18n = vi.hoisted(() => ({ t: (key: string, fallback?: string): string => fallback ?? key }))
vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: i18n.t }) }))

function trailRows(count: number) {
  return Array.from({ length: count }, (_, i) => ({ id: `e${i}`, action: 'UPDATE' }))
}

describe('useAuditTrail paging', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('pages the whole trail client-side and never re-requests a server page', async () => {
    // The contributions endpoint returns the whole trail (it ignores page/size),
    // so the client slice is the only pagination: page 2 must show rows 21-40
    // and the request must never carry a page/size or a positional page.
    const rows = trailRows(45)
    vi.mocked(requestTrailPage).mockResolvedValue({
      rows, error: null, denied: false, dateError: null,
    })
    const { result } = renderHook(() => useAuditTrail())
    await waitFor(() => expect(result.current.rows).toHaveLength(45))
    expect(result.current.visible.map((row) => row.id)).toEqual(rows.slice(0, 20).map((row) => row.id))

    act(() => result.current.goPage(1))
    await waitFor(() => expect(result.current.page).toBe(1))
    expect(result.current.visible.map((row) => row.id)).toEqual(rows.slice(20, 40).map((row) => row.id))

    for (const call of vi.mocked(requestTrailPage).mock.calls) {
      expect(call).toHaveLength(2)
      expect(call[0]).not.toHaveProperty('page')
      expect(call[0]).not.toHaveProperty('size')
      expect(call[1]).toBe('common.error')
    }
  })
})
