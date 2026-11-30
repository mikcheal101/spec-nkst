export interface ApiErrorDetails {
  status?: number
  code?: string
  correlationId?: string
  retryAfter?: string | null
  details?: Record<string, unknown>
}

/** Error thrown by `unwrap` for a standardized backend ErrorResponse. */
export class ApiError extends Error implements ApiErrorDetails {
  status?: number
  code?: string
  correlationId?: string
  retryAfter?: string | null
  details?: Record<string, unknown>

  constructor(message: string, meta: ApiErrorDetails = {}) {
    super(message)
    this.name = 'ApiError'
    this.status = meta.status
    this.code = meta.code
    this.correlationId = meta.correlationId
    this.retryAfter = meta.retryAfter
    this.details = meta.details
  }
}

/**
 * Parse the standardized `Retry-After` header value into whole seconds.
 * Accepts both delta-seconds and HTTP-date forms; non-positive HTTP dates clamp to zero.
 */
export function parseRetryAfterSeconds(value: string | null | undefined, now = Date.now()): number | null {
  if (!value) return null
  const trimmed = value.trim()
  if (!trimmed) return null
  if (/^\d+$/.test(trimmed)) return Number(trimmed)
  const parsed = Date.parse(trimmed)
  if (Number.isNaN(parsed)) return null
  return Math.max(0, Math.ceil((parsed - now) / 1000))
}

export function getErrorMessage(err: unknown, fallback = 'Something went wrong'): string {
  if (!err) return fallback
  if (typeof err === 'string') return err
  if (err instanceof Error) return err.message || fallback
  if (typeof err === 'object') {
    const anyErr = err as any
    return anyErr?.message || anyErr?.error || anyErr?.data?.message || fallback
  }
  return fallback
}

/** Map standardized error codes/statuses to actionable user-facing feedback. */
export function getActionableErrorMessage(err: unknown, fallback = 'Something went wrong'): string {
  const message = getErrorMessage(err, fallback)
  const meta = err instanceof ApiError ? err : (err && typeof err === 'object' ? err as ApiErrorDetails : undefined)
  const code = (meta?.code || '').toUpperCase()

  if (code.includes('STALE') || code.includes('SCOPE') || code.includes('REVOKED')) {
    return 'Your permissions changed since this page loaded. Refresh the page and try again.'
  }
  if (code.includes('DUPLICATE') || code.includes('CONFLICT') || meta?.status === 409) {
    return `${message} No duplicate record was created.`
  }
  if (code.includes('FORBIDDEN') || meta?.status === 403) {
    return 'You are not authorized to perform this action on the selected church.'
  }
  if (code.includes('UNAUTHORIZED') || meta?.status === 401) {
    return 'Your session is no longer valid. Sign in again and retry.'
  }
  if (code.includes('RATE_LIMIT') || meta?.status === 429) {
    const seconds = parseRetryAfterSeconds(meta?.retryAfter)
    if (seconds === null) return `${message} Please wait before retrying.`
    const unit = seconds === 1 ? 'second' : 'seconds'
    return `${message} Try again in ${seconds} ${unit}.`
  }
  if (meta?.status === 400 || code.includes('VALIDATION')) {
    return `Please check the highlighted information: ${message}`
  }
  return message
}

export function isConflictError(err: unknown): boolean {
  const msg = getErrorMessage(err, '').toLowerCase()
  return msg.includes('conflict') || msg.includes('duplicate') || msg.includes('already exists')
}
