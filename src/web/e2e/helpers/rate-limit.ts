/**
 * Shared 429 handling for the cross-stack Playwright specs.
 *
 * The serial 4-browser matrix shares one stack and one super-admin principal, and
 * the API limits `/api/v1/churches` (and other URIs) per principal per minute
 * (`RateLimitFilter`). Earlier tests in a run can legitimately exhaust that budget,
 * so a create may answer `429` with the documented envelope
 * (`{ code: 'RATE_LIMITED', ... }`) and `Retry-After: 60`. The limiter key expires a
 * minute after the window opened, so waiting out the advertised `Retry-After` plus a
 * one second margin guarantees a fresh budget; that case is a documented transient
 * and is worth resubmitting.
 *
 * A `429` whose body is *not* that envelope is a different bug (a broken limiter, a
 * proxy/gateway error, an empty body). Retrying it would burn a minute of test budget
 * and hide a real product failure, so callers must fail fast instead. This module is
 * deliberately free of Playwright imports (structural types only) so the decision can
 * be unit tested under vitest.
 */

/** Documented default wait when the 429 omits a usable `Retry-After` (the API sends 60). */
export const RATE_LIMIT_FALLBACK_WAIT_SECONDS = 60

/** Upper bound so a pathological `Retry-After` (or a missing header) cannot stall a test. */
export const RATE_LIMIT_MAX_WAIT_SECONDS = 65

/** Added on top of the advertised wait so the limiter window has definitely rolled over. */
export const RATE_LIMIT_WAIT_MARGIN_SECONDS = 1

/** Resubmissions after the first throttled response; unchanged from the previous per-spec loops. */
export const RATE_LIMIT_MAX_RETRIES = 2

/** The error code the backend `ErrorResponse` envelope uses for throttling. */
export const RATE_LIMIT_CODE = 'RATE_LIMITED'

export type RateLimitDecision = { retry: false } | { retry: true; waitMs: number }

/** Structural subset of Playwright's `Response`; keeps this module Playwright-free. */
export interface RateLimitResponseLike {
  status(): number
  headers(): Record<string, string>
  text(): Promise<string>
}

export interface RateLimitRetryOptions {
  /** Resubmissions allowed after the first throttled response. Defaults to 2. */
  maxRetries?: number
  /** Wait used when `Retry-After` is missing or non-numeric. Defaults to 60 s. */
  fallbackSeconds?: number
  /** Hard cap on the advertised wait. Defaults to 65 s. */
  maxSeconds?: number
  /** Timer injection (Playwright's `page.waitForTimeout`, or a no-op in tests). */
  wait?: (waitMs: number) => Promise<void>
  /** Named operation used in fail-fast messages, e.g. `create church POST`. */
  context?: string
}

/** Case-insensitive header read: browsers and proxies do not agree on casing. */
export function readHeader(
  headers: Readonly<Record<string, string | undefined>> = {},
  name: string,
): string | undefined {
  const target = name.toLowerCase()
  for (const [key, value] of Object.entries(headers)) {
    if (key.toLowerCase() === target) return value
  }
  return undefined
}

/**
 * `Retry-After` in seconds, clamped to `[fallback when unusable, maxSeconds]`.
 * Only delta-seconds are honoured; the API never emits the HTTP-date form, and an
 * unparsable value falls back to the documented default rather than guessing.
 */
export function retryAfterSeconds(
  headers: Readonly<Record<string, string | undefined>> = {},
  fallbackSeconds: number = RATE_LIMIT_FALLBACK_WAIT_SECONDS,
  maxSeconds: number = RATE_LIMIT_MAX_WAIT_SECONDS,
): number {
  const raw = readHeader(headers, 'retry-after')
  const parsed = raw === undefined ? Number.NaN : Number(raw.trim())
  const seconds = Number.isFinite(parsed) && parsed > 0 ? parsed : fallbackSeconds
  return Math.min(seconds, maxSeconds)
}

/** `Retry-After` converted to the millisecond sleep used by the retry loops. */
export function retryAfterWaitMs(
  headers: Readonly<Record<string, string | undefined>> = {},
  fallbackSeconds: number = RATE_LIMIT_FALLBACK_WAIT_SECONDS,
  maxSeconds: number = RATE_LIMIT_MAX_WAIT_SECONDS,
): number {
  return (retryAfterSeconds(headers, fallbackSeconds, maxSeconds) + RATE_LIMIT_WAIT_MARGIN_SECONDS) * 1000
}

/** True when `body` is the backend's documented throttle envelope. */
export function isRateLimitedEnvelope(body: unknown): boolean {
  return (
    typeof body === 'object'
    && body !== null
    && (body as { code?: unknown }).code === RATE_LIMIT_CODE
  )
}

/** The `code` field of an envelope-shaped body, if present. */
export function rateLimitCode(body: unknown): unknown {
  if (typeof body !== 'object' || body === null) return undefined
  return (body as { code?: unknown }).code
}

/**
 * Decide how to react to a response.
 *
 * - non-429 => `{ retry: false }` (nothing to do)
 * - 429 with any body other than `{ code: 'RATE_LIMITED' }` => `{ retry: false }`;
 *   the caller must fail fast instead of sleeping on a real product failure
 * - 429 with the documented envelope => `{ retry: true, waitMs }`, derived from
 *   `Retry-After` and clamped to `maxSeconds`, falling back to the documented
 *   default (60 s) when the header is missing or non-numeric
 */
export function rateLimitDetails(
  status: number,
  body: unknown,
  headers: Readonly<Record<string, string | undefined>> = {},
  fallbackSeconds: number = RATE_LIMIT_FALLBACK_WAIT_SECONDS,
  maxSeconds: number = RATE_LIMIT_MAX_WAIT_SECONDS,
): RateLimitDecision {
  if (status !== 429) return { retry: false }
  if (!isRateLimitedEnvelope(body)) return { retry: false }
  return { retry: true, waitMs: retryAfterWaitMs(headers, fallbackSeconds, maxSeconds) }
}

/** Parse a response body as JSON, keeping the raw text when it is not JSON. */
export function parseResponseBody(text: string): unknown {
  const trimmed = text.trim()
  if (!trimmed) return undefined
  try {
    return JSON.parse(trimmed) as unknown
  } catch {
    return trimmed
  }
}

/**
 * Fail-fast message for a 429 that is not the documented envelope. Includes the
 * status, the observed `code`, and a compact body snippet so a limiter regression
 * is diagnosable from the Playwright report alone.
 */
export function describeUnexpectedRateLimit(
  status: number,
  body: unknown,
  options: { context?: string; maxBodyLength?: number } = {},
): string {
  const { context = 'request', maxBodyLength = 240 } = options
  const code = rateLimitCode(body)
  const renderedCode = code === undefined ? 'no code field' : `code ${JSON.stringify(code)}`
  return `${context} answered HTTP ${status} but the body is not the documented ${RATE_LIMIT_CODE} `
    + `envelope (${renderedCode}): ${bodySnippet(body, maxBodyLength)}. `
    + 'An unexpected 429 is a product failure, not a transient rate limit, so it is not retried.'
}

/**
 * Submit, and resubmit only while the response is a documented throttled 429.
 *
 * Returns the final response (so the caller keeps its own `expect(response.ok())`
 * assertion) after `maxRetries` exhausted resubmissions, or throws immediately when a
 * 429 is not the documented envelope.
 */
export async function retryRateLimited<R extends RateLimitResponseLike>(
  submit: () => Promise<R>,
  options: RateLimitRetryOptions = {},
): Promise<R> {
  const {
    maxRetries = RATE_LIMIT_MAX_RETRIES,
    fallbackSeconds = RATE_LIMIT_FALLBACK_WAIT_SECONDS,
    maxSeconds = RATE_LIMIT_MAX_WAIT_SECONDS,
    wait = sleep,
    context = 'request',
  } = options

  let response = await submit()
  for (let attempt = 0; response.status() === 429; attempt += 1) {
    const body = await readBody(response)
    const decision = rateLimitDetails(response.status(), body, response.headers(), fallbackSeconds, maxSeconds)
    if (!decision.retry) {
      throw new Error(describeUnexpectedRateLimit(response.status(), body, { context }))
    }
    // Budget exhausted: hand the throttled response back to the caller's own
    // `expect(response.ok())` so the failure still reports the real status.
    if (attempt >= maxRetries) return response
    await wait(decision.waitMs)
    response = await submit()
  }
  return response
}

function bodySnippet(body: unknown, maxLength: number): string {
  let text: string
  if (body === undefined) {
    text = '<empty response body>'
  } else if (typeof body === 'string') {
    text = body
  } else {
    try {
      text = JSON.stringify(body) ?? String(body)
    } catch {
      text = String(body)
    }
  }
  const compact = text.replace(/\s+/g, ' ').trim()
  return compact.length > maxLength ? `${compact.slice(0, maxLength)}…` : compact
}

async function readBody(response: RateLimitResponseLike): Promise<unknown> {
  try {
    return parseResponseBody(await response.text())
  } catch {
    return undefined
  }
}

function sleep(waitMs: number): Promise<void> {
  return new Promise((resolve) => {
    setTimeout(resolve, waitMs)
  })
}
