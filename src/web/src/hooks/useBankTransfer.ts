import { useMutation, useQueryClient } from '@tanstack/react-query'
import { ApiError } from '../shared/utils/error'
import { invalidateDashboardCounters } from './queryInvalidation'
import { formatMinor, resolveAmountMinor } from './contributionMoney'
import { isMismatchHold, normalizeBankTransfer } from './contributionPayloads'
import type { ContributionSubmitInput } from './useContributions'
import type { BankTransferInitiation } from './contributionPayloads'

// ─── Shared contribution transport (T050 hardening) ───
// Moved here from useContributions so both hooks stay under 200 lines.
// Only type imports come from useContributions, so there is no runtime import cycle.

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

export async function contributionRequest<T>(
  path: string,
  options: { method?: string; body?: unknown; idempotencyKey?: string } = {},
): Promise<T> {
  if (typeof navigator !== 'undefined' && !navigator.onLine) {
    throw new ApiError('You are offline. Reconnect and retry; no duplicate will be created.', { code: 'OFFLINE', status: 0 })
  }
  // No-token short-circuit: never issue a bare unauthenticated call. The
  // caller surfaces this as a sign-in/denied state.
  const token = localStorage.getItem('accessToken')
  if (!token) {
    throw new ApiError('Sign in required.', { status: 401, code: 'UNAUTHENTICATED' })
  }
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    'X-Correlation-ID': newIdempotencyKey(),
    Authorization: `Bearer ${token}`,
    ...(options.idempotencyKey ? { 'Idempotency-Key': options.idempotencyKey } : {}),
  }
  const attempt = async (): Promise<T> => {
    const controller = new AbortController()
    const timer = setTimeout(() => controller.abort(), CHECKOUT_TIMEOUT_MS)
    try {
      const res = await fetch(`${contributionBase}${path}`, {
        method: options.method || 'GET',
        headers,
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

export { formatMinor, isMismatchHold, normalizeBankTransfer, resolveAmountMinor }
export type { BankTransferInitiation } from './contributionPayloads'

// ─── Bank-transfer channel (T050) ───

function guardCheckoutAmount(input: ContributionSubmitInput): void {
  if (input.currency !== 'NGN' && input.currency !== 'USD') {
    throw new ApiError(`Unsupported currency ${input.currency}. Use NGN or USD.`, { status: 400, code: 'UNSUPPORTED_CURRENCY' })
  }
  const min = input.category?.minAmountMinor ?? null
  const max = input.category?.maxAmountMinor ?? null
  if (min != null && input.amountMinor < min) {
    throw new ApiError(`Amount is below the minimum of ${formatMinor(min, input.currency)} for this category.`, { status: 422, code: 'AMOUNT_OUT_OF_RANGE' })
  }
  if (max != null && input.amountMinor > max) {
    throw new ApiError(`Amount is above the maximum of ${formatMinor(max, input.currency)} for this category.`, { status: 422, code: 'AMOUNT_OUT_OF_RANGE' })
  }
}

/** Bank-transfer initiate: POST /contributions/bank-transfer/initiate with Idempotency-Key. */
export function useInitiateBankTransfer() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: async (input: ContributionSubmitInput): Promise<BankTransferInitiation> => {
      guardCheckoutAmount(input)
      const raw = await contributionRequest<unknown>('/api/v1/contributions/bank-transfer/initiate', {
        method: 'POST',
        // church_id is intentionally omitted: the server scopes the call from
        // the caller's claims, so a client value could only tamper with scope.
        body: { category_id: input.categoryId, amountMinor: input.amountMinor, currency: input.currency },
        idempotencyKey: input.idempotencyKey || newIdempotencyKey(),
      })
      return normalizeBankTransfer(raw)
    },
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['contributions'] }); invalidateDashboardCounters(qc) },
  })
}
