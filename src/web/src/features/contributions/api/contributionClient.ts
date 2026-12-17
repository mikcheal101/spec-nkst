import { ApiError } from '../../../shared/utils/error'
import type { GiveCategory } from '../logic/contributionsAdmin'

// Shared contribution transport (moved from the contribution hooks so views
// stay headless and hooks stay under the file ceiling). API adapters are a
// leaf: no UI, no hooks, no validation.

const contributionBase =
  import.meta.env.VITE_CONTRIBUTION_API_URL || import.meta.env.VITE_API_BASE_URL || ''
const CHECKOUT_TIMEOUT_MS = 15000

export function newIdempotencyKey(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') return crypto.randomUUID()
  return `web-${Date.now()}-${Math.random().toString(16).slice(2)}`
}

function toApiError(res: Response, body: unknown, fallback: string): ApiError {
  const payload = (body && typeof body === 'object' ? body : {}) as Record<string, unknown>
  const headerCorrelation =
    typeof res.headers?.get === 'function' ? res.headers.get('X-Correlation-ID') : null
  return new ApiError(
    (payload.message as string) || (payload.error as string) || fallback,
    {
      status: res.status,
      code: typeof payload.code === 'string' ? payload.code : undefined,
      correlationId:
        typeof payload.correlationId === 'string' ? payload.correlationId : (headerCorrelation ?? undefined),
    },
  )
}

function parseBody(res: Response, raw: string): unknown {
  if (!raw) return {}
  try {
    return JSON.parse(raw) as unknown
  } catch {
    // Unparseable bodies surface as coded API errors, never SyntaxErrors.
    throw toApiError(res, null, `Request failed (${res.status})`)
  }
}

/** Bearer token or a coded sign-in error; never a bare unauthenticated call. */
function requireToken(): string {
  const token = localStorage.getItem('accessToken')
  if (!token) {
    throw new ApiError('Sign in required.', { status: 401, code: 'UNAUTHENTICATED' })
  }
  return token
}

function buildHeaders(token: string, idempotencyKey?: string): Record<string, string> {
  return {
    'Content-Type': 'application/json',
    'X-Correlation-ID': newIdempotencyKey(),
    Authorization: `Bearer ${token}`,
    ...(idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : {}),
  }
}

/** Single fetch attempt: text body, coded parse, envelope unwrap. */
async function attemptFetch<T>(
  path: string,
  options: { method?: string; body?: unknown; idempotencyKey?: string },
  token: string,
): Promise<T> {
  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), CHECKOUT_TIMEOUT_MS)
  try {
    const res = await fetch(`${contributionBase}${path}`, {
      method: options.method || 'GET',
      headers: buildHeaders(token, options.idempotencyKey),
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
      signal: controller.signal,
    })
    const raw = await res.text()
    const body = parseBody(res, raw)
    if (!res.ok) throw toApiError(res, body, `Request failed (${res.status})`)
    const data = (body && typeof body === 'object' ? (body as Record<string, unknown>).data : undefined) ?? body
    return data as T
  } finally {
    clearTimeout(timer)
  }
}

export async function contributionRequest<T>(
  path: string,
  options: { method?: string; body?: unknown; idempotencyKey?: string } = {},
): Promise<T> {
  if (typeof navigator !== 'undefined' && !navigator.onLine) {
    throw new ApiError('You are offline. Reconnect and retry; no duplicate will be created.', { code: 'OFFLINE', status: 0 })
  }
  // No-token short-circuit: the caller surfaces this as a sign-in state.
  const token = requireToken()
  const attempt = () => attemptFetch<T>(path, options, token)
  try {
    return await attempt()
  } catch (err) {
    // Retry once on timeout, then fail cleanly (quickstart scenario 9).
    if (err instanceof DOMException && err.name === 'AbortError') {
      try {
        return await attempt()
      } catch {
        throw new ApiError('The request timed out. Retry once; your idempotency key prevents duplicates.', { code: 'REQUEST_TIMEOUT', status: 408 })
      }
    }
    if (err instanceof ApiError) throw err
    throw new ApiError('Network error. Please check your connection.', { code: 'NETWORK_ERROR', status: 0 })
  }
}

/** Member category discovery for the give dialog (caller-church scope). */
export async function fetchContributionCategories(): Promise<GiveCategory[]> {
  // No-token short-circuit: never issue a bare unauthenticated call.
  const token = localStorage.getItem('accessToken')
  if (!token) throw new ApiError('Sign in required.', { status: 401, code: 'UNAUTHENTICATED' })
  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), CHECKOUT_TIMEOUT_MS)
  try {
    const res = await fetch(`${contributionBase}/api/v1/contributions/categories`, { headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` }, signal: controller.signal })
    const text = await res.text()
    let parsed: unknown = {}
    try {
      parsed = text ? (JSON.parse(text) as unknown) : {}
    } catch {
      throw new ApiError('Request failed', { status: res.status })
    }
    if (!res.ok) throw new ApiError('Request failed', { status: res.status })
    return (((parsed as Record<string, unknown>)?.data ?? parsed) as GiveCategory[])
  } finally { clearTimeout(timer) }
}

/** Whether a contribution API base URL is configured. */
export function hasContributionBase(): boolean {
  return contributionBase !== ''
}
