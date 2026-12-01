import { searchApi } from './api'

function jsonResponse(body: unknown, status = 200): Response {
  return {
    ok: status >= 200 && status < 300,
    status,
    headers: { get: () => null },
    text: async () => JSON.stringify(body),
    json: async () => body,
  } as unknown as Response
}

beforeEach(() => {
  localStorage.clear()
})

describe('searchApi.search', () => {
  it('serializes query, types, limit, page, and includeEmpty', async () => {
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse({ query: 'grace', groups: [] }))
    vi.stubGlobal('fetch', fetchMock)

    const response = await searchApi.search({
      q: 'grace',
      types: ['CHURCH', 'MEMBER'],
      limit: 5,
      page: 2,
      includeEmpty: true,
    })

    expect(response.data).toBeTruthy()
    const url = String(fetchMock.mock.calls[0][0])
    expect(url).toContain('q=grace')
    expect(url).toContain('types=CHURCH%2CMEMBER')
    expect(url).toContain('limit=5')
    expect(url).toContain('page=2')
    expect(url).toContain('includeEmpty=true')
    vi.unstubAllGlobals()
  })

  it('omits empty optional values', async () => {
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse({ query: 'grace', groups: [] }))
    vi.stubGlobal('fetch', fetchMock)

    await searchApi.search({ q: 'grace' })

    const url = String(fetchMock.mock.calls[0][0])
    expect(url).toContain('q=grace')
    expect(url).not.toContain('types=')
    expect(url).not.toContain('limit=')
    expect(url).not.toContain('page=')
    expect(url).not.toContain('includeEmpty=')
    vi.unstubAllGlobals()
  })

  it('preserves the backend error code and correlation id', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(jsonResponse({
      message: 'Unknown search result type',
      code: 'INVALID_RESULT_TYPE',
      correlationId: 'corr-1',
    }, 400)))

    const response = await searchApi.search({ q: 'grace', types: ['NOPE'] })

    expect(response.error).toBe('Unknown search result type')
    expect(response.errorMeta?.code).toBe('INVALID_RESULT_TYPE')
    expect(response.errorMeta?.correlationId).toBe('corr-1')
    expect(response.errorMeta?.status).toBe(400)
    vi.unstubAllGlobals()
  })

  it('maps 503 to the shared error shape', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(jsonResponse({
      message: 'Search is temporarily unavailable',
      code: 'SEARCH_UNAVAILABLE',
    }, 503)))

    const response = await searchApi.search({ q: 'grace' })

    expect(response.error).toBe('Search is temporarily unavailable')
    expect(response.errorMeta?.code).toBe('SEARCH_UNAVAILABLE')
    expect(response.errorMeta?.status).toBe(503)
    vi.unstubAllGlobals()
  })
})
