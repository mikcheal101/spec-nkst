import { afterEach, describe, expect, it, vi } from 'vitest'
import { sectionFetch } from '../api/contributionsAdminApi'
import { ADMIN_PAGE_SIZE, dayBoundISO, withPaging } from '../logic/contributionsAdmin'

afterEach(() => {
  localStorage.clear()
  vi.unstubAllGlobals()
  vi.unstubAllEnvs()
})

describe('dayBoundISO', () => {
  it('returns nulls for an empty filter', () => {
    expect(dayBoundISO('', false)).toEqual({ iso: null, error: null })
  })

  it('builds local day bounds', () => {
    expect(dayBoundISO('2024-01-01', false)).toEqual({ iso: new Date(2024, 0, 1).toISOString(), error: null })
    expect(dayBoundISO('2024-01-01', true)).toEqual({ iso: new Date(2024, 0, 1, 23, 59, 59, 999).toISOString(), error: null })
  })

  it('reports malformed and rolled-over dates as field errors', () => {
    expect(dayBoundISO('not-a-date', false).error).toMatch(/Invalid date/)
    expect(dayBoundISO('2024-13-45', false).error).toMatch(/Invalid date/)
    expect(dayBoundISO('2024-02-30', true).error).toMatch(/Invalid date/)
  })
})

describe('withPaging', () => {
  it('appends page and size to an admin list query', () => {
    const q = new URLSearchParams()
    withPaging(q, 2)
    expect(q.get('page')).toBe('2')
    expect(q.get('size')).toBe(String(ADMIN_PAGE_SIZE))
    withPaging(q, -1, 0)
    expect(q.get('page')).toBe('0')
    expect(q.get('size')).toBe('1')
  })
})

describe('sectionFetch', () => {
  it('defaults the API base URL when the env var is empty', async () => {
    vi.stubEnv('VITE_CONTRIBUTION_API_URL', '')
    vi.resetModules()
    try {
      const mod = await import('../api/contributionsAdminApi')
      const fetchMock = vi.fn().mockResolvedValue({ status: 200, json: async () => ({ data: [] }) })
      vi.stubGlobal('fetch', fetchMock)
      localStorage.setItem('accessToken', 'tok')
      await mod.sectionFetch('/admin/contributions')
      expect(String(fetchMock.mock.calls[0][0])).toMatch(/^\/api\/v1\/admin\/contributions/)
    } finally {
      vi.unstubAllEnvs()
    }
  })

  it('short-circuits without a token instead of calling bare', async () => {
    const fetchMock = vi.fn()
    vi.stubGlobal('fetch', fetchMock)
    const res = await sectionFetch('/admin/contributions')
    expect(res).toMatchObject({ data: null, error: 'Sign in required.', status: 401 })
    expect(fetchMock).not.toHaveBeenCalled()
  })
})
