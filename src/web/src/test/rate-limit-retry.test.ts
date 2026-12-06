import { describe, expect, it, vi } from 'vitest'
import {
  RATE_LIMIT_CODE,
  describeUnexpectedRateLimit,
  isRateLimitedEnvelope,
  parseResponseBody,
  rateLimitCode,
  rateLimitDetails,
  readHeader,
  retryAfterWaitMs,
  retryRateLimited,
  type RateLimitResponseLike,
} from '../../e2e/helpers/rate-limit'

const ENVELOPE = { code: RATE_LIMIT_CODE }

function mockResponse(
  status: number,
  body: unknown,
  headers: Record<string, string> = {},
): RateLimitResponseLike {
  return {
    status: () => status,
    headers: () => headers,
    text: async () => {
      if (typeof body === 'string') return body
      if (body === undefined) return ''
      return JSON.stringify(body)
    },
  }
}

describe('rateLimitDetails', () => {
  it('retries a documented 429 envelope, honouring Retry-After plus the margin', () => {
    expect(rateLimitDetails(429, ENVELOPE, { 'Retry-After': '30' })).toEqual({
      retry: true,
      waitMs: 31000,
    })
  })

  it('does not retry a 429 without the documented envelope', () => {
    expect(rateLimitDetails(429, { code: 'CONFLICT' }, { 'Retry-After': '30' })).toEqual({
      retry: false,
    })
    expect(rateLimitDetails(429, undefined, { 'Retry-After': '30' })).toEqual({ retry: false })
    expect(rateLimitDetails(429, 'RATE_LIMITED', { 'Retry-After': '30' })).toEqual({
      retry: false,
    })
  })

  it('does not retry non-429 statuses even with the envelope', () => {
    expect(rateLimitDetails(500, ENVELOPE, { 'Retry-After': '30' })).toEqual({ retry: false })
    expect(rateLimitDetails(201, ENVELOPE, {})).toEqual({ retry: false })
  })

  it('falls back to 60 s (plus margin) when Retry-After is missing or NaN', () => {
    expect(rateLimitDetails(429, ENVELOPE, {})).toEqual({ retry: true, waitMs: 61000 })
    expect(rateLimitDetails(429, ENVELOPE, { 'Retry-After': 'not-a-number' })).toEqual({
      retry: true,
      waitMs: 61000,
    })
    expect(retryAfterWaitMs({})).toBe(61000)
  })

  it('clamps an absurd Retry-After to the 65 s cap (plus margin)', () => {
    expect(rateLimitDetails(429, ENVELOPE, { 'Retry-After': '600' })).toEqual({
      retry: true,
      waitMs: 66000,
    })
  })

  it('reads Retry-After case-insensitively', () => {
    for (const headers of [
      { 'retry-after': '30' },
      { 'Retry-After': '30' },
      { 'RETRY-AFTER': '30' },
    ]) {
      expect(rateLimitDetails(429, ENVELOPE, headers)).toEqual({ retry: true, waitMs: 31000 })
    }
  })
})

describe('isRateLimitedEnvelope', () => {
  it('accepts only the documented RATE_LIMITED code', () => {
    expect(isRateLimitedEnvelope({ code: 'RATE_LIMITED' })).toBe(true)
    expect(isRateLimitedEnvelope({ code: 'CONFLICT' })).toBe(false)
    expect(isRateLimitedEnvelope({})).toBe(false)
    expect(isRateLimitedEnvelope(null)).toBe(false)
    expect(isRateLimitedEnvelope(undefined)).toBe(false)
    expect(isRateLimitedEnvelope('RATE_LIMITED')).toBe(false)
  })
})

describe('retryRateLimited', () => {
  it('passes through a non-throttled response without waiting', async () => {
    const wait = vi.fn(async () => {})
    const response = await retryRateLimited(() => Promise.resolve(mockResponse(201, { id: 1 })), {
      wait,
    })
    expect(response.status()).toBe(201)
    expect(wait).not.toHaveBeenCalled()
  })

  it('honours the wait and resubmits a documented 429 envelope', async () => {
    const wait = vi.fn(async () => {})
    let calls = 0
    const response = await retryRateLimited(
      () => {
        calls += 1
        return Promise.resolve(
          calls === 1 ? mockResponse(429, ENVELOPE, { 'Retry-After': '30' }) : mockResponse(201, { id: 7 }),
        )
      },
      { context: 'create church POST', wait },
    )
    expect(response.status()).toBe(201)
    expect(calls).toBe(2)
    expect(wait).toHaveBeenCalledTimes(1)
    expect(wait).toHaveBeenCalledWith(31000)
  })

  it('returns the throttled response after exhausting retries', async () => {
    const wait = vi.fn(async () => {})
    let calls = 0
    const response = await retryRateLimited(
      () => {
        calls += 1
        return Promise.resolve(mockResponse(429, ENVELOPE, { 'Retry-After': '30' }))
      },
      { context: 'create church POST', wait },
    )
    expect(response.status()).toBe(429)
    expect(calls).toBe(3)
    expect(wait).toHaveBeenCalledTimes(2)
  })

  it('fails fast on a 429 without the envelope, without waiting', async () => {
    const wait = vi.fn(async () => {})
    let calls = 0
    await expect(
      retryRateLimited(
        () => {
          calls += 1
          return Promise.resolve(mockResponse(429, { code: 'CONFLICT' }))
        },
        { context: 'create church POST', wait },
      ),
    ).rejects.toThrow(/create church POST answered HTTP 429.*CONFLICT/s)
    expect(calls).toBe(1)
    expect(wait).not.toHaveBeenCalled()
  })
})

describe('fail-fast diagnostics for unexpected 429 bodies', () => {
  it('fails fast on a 429 with an empty body, naming the missing envelope', async () => {
    const wait = vi.fn(async () => {})
    await expect(
      retryRateLimited(() => Promise.resolve(mockResponse(429, undefined)), {
        context: 'lookup GET',
        wait,
      }),
    ).rejects.toThrow(/lookup GET answered HTTP 429.*no code field.*<empty response body>/s)
    expect(wait).not.toHaveBeenCalled()
  })

  it('fails fast on a 429 with a non-JSON string body, echoing the raw text', async () => {
    const wait = vi.fn(async () => {})
    await expect(
      retryRateLimited(() => Promise.resolve(mockResponse(429, 'Bad Gateway: proxy blew up')), {
        context: 'lookup GET',
        wait,
      }),
    ).rejects.toThrow(/proxy blew up/)
    expect(wait).not.toHaveBeenCalled()
  })

  it('fails fast when the 429 body cannot even be read', async () => {
    const wait = vi.fn(async () => {})
    const unreadable: RateLimitResponseLike = {
      status: () => 429,
      headers: () => ({}),
      text: async () => {
        throw new Error('connection reset')
      },
    }
    await expect(
      retryRateLimited(() => Promise.resolve(unreadable), { context: 'lookup GET', wait }),
    ).rejects.toThrow(/lookup GET answered HTTP 429.*<empty response body>/s)
    expect(wait).not.toHaveBeenCalled()
  })

  it('renders hostile bodies without throwing', () => {
    const circular: Record<string, unknown> = {}
    circular.self = circular
    expect(describeUnexpectedRateLimit(429, circular)).toContain(RATE_LIMIT_CODE)
    const fn = () => {}
    expect(describeUnexpectedRateLimit(429, fn)).toContain('HTTP 429')
    expect(describeUnexpectedRateLimit(429, 'x'.repeat(500))).toContain('…')
    expect(
      describeUnexpectedRateLimit(429, { code: 'CONFLICT' }, { context: 'op', maxBodyLength: 10 }),
    ).toContain('…')
  })

  it('reads headers case-insensitively and tolerates missing input', () => {
    expect(readHeader(undefined, 'retry-after')).toBeUndefined()
    expect(readHeader({}, 'retry-after')).toBeUndefined()
    expect(readHeader({ 'X-Other': '1' }, 'retry-after')).toBeUndefined()
    expect(parseResponseBody('')).toBeUndefined()
    expect(rateLimitCode('nope')).toBeUndefined()
    expect(rateLimitCode(null)).toBeUndefined()
  })

  it('uses the built-in sleep when no wait is injected', async () => {
    vi.useFakeTimers()
    try {
      let calls = 0
      const pending = retryRateLimited(
        () => {
          calls += 1
          return Promise.resolve(
            calls === 1
              ? mockResponse(429, ENVELOPE, { 'Retry-After': '30' })
              : mockResponse(201, { id: 1 }),
          )
        },
        { context: 'default-wait op' },
      )
      await vi.advanceTimersByTimeAsync(31000)
      const response = await pending
      expect(response.status()).toBe(201)
      expect(calls).toBe(2)
    } finally {
      vi.useRealTimers()
    }
  })
})
