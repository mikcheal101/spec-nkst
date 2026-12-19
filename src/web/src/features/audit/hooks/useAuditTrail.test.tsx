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

  it('keeps page-2 rows visible instead of slicing a server page twice', async () => {
    // The contributions endpoint returns the whole trail (it ignores page/size),
    // so the client slice is the only pagination left.
    vi.mocked(requestTrailPage).mockResolvedValue({
      rows: trailRows(45), error: null, denied: false, dateError: null,
    })
    const { result } = renderHook(() => useAuditTrail())
    await waitFor(() => expect(result.current.rows).toHaveLength(45))

    act(() => result.current.goPage(1))
    await waitFor(() => expect(result.current.page).toBe(1))
    expect(result.current.visible.length).toBeGreaterThan(0)
  })
})
