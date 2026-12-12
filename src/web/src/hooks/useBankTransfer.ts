import { useMutation, useQueryClient } from '@tanstack/react-query'
import { ApiError } from '../shared/utils/error'
import { invalidateDashboardCounters } from './queryInvalidation'
import type { ContributionReceipt, ContributionSubmitInput } from './useContributions'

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
  return new ApiError(
    (payload.message as string) || (payload.error as string) || fallback,
    {
      status: res.status,
      code: typeof payload.code === 'string' ? payload.code : undefined,
      correlationId: typeof payload.correlationId === 'string' ? payload.correlationId : undefined,
    },
  )
}

export async function contributionRequest<T>(
  path: string,
  options: { method?: string; body?: unknown; idempotencyKey?: string } = {},
): Promise<T> {
  if (typeof navigator !== 'undefined' && !navigator.onLine) {
    throw new ApiError('You are offline. Reconnect and retry; no duplicate will be created.', { code: 'OFFLINE', status: 0 })
  }
  const token = localStorage.getItem('accessToken')
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    'X-Correlation-ID': newIdempotencyKey(),
    ...(token ? { Authorization: `Bearer ${token}` } : {}),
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
      const body = raw ? JSON.parse(raw) as unknown : {}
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

export function formatMinor(amountMinor: number, currency: string): string {
  return `${currency} ${(amountMinor / 100).toLocaleString()}`
}

// ─── Bank-transfer channel (T050) ───

export interface BankTransferInitiation {
  id: string
  accountNumber: string
  bankName: string
  amountMinor?: number
  amount?: number
  currency: string
  reference: string
  expiresAt?: string | null
  status: string
  gateway_reference?: string
  holdReason?: string | null
}

const MISMATCH_HOLD_STATUSES = new Set(['held', 'mismatch_hold', 'mismatch-hold', 'on_hold', 'on-hold'])

/** True when the receipt is held for amount-mismatch review. */
export function isMismatchHold(
  receipt: (ContributionReceipt & { holdReason?: string | null; hold_reason?: string | null }) | null | undefined,
): boolean {
  if (!receipt) return false
  if (MISMATCH_HOLD_STATUSES.has(String(receipt.status ?? '').toLowerCase())) return true
  const reason = receipt.holdReason ?? receipt.hold_reason ?? null
  return typeof reason === 'string' && reason.trim().length > 0
}

/** Normalize snake_case/camelCase virtual-account payloads into one shape. */
export function normalizeBankTransfer(raw: unknown): BankTransferInitiation {
  const r = (raw && typeof raw === 'object' ? raw : {}) as Record<string, unknown>
  const str = (...keys: string[]): string => {
    for (const k of keys) {
      const v = r[k]
      if (typeof v === 'string' && v) return v
    }
    return ''
  }
  const num = (...keys: string[]): number | undefined => {
    for (const k of keys) {
      const v = r[k]
      if (typeof v === 'number' && Number.isFinite(v)) return v
    }
    return undefined
  }
  const optStr = (...keys: string[]): string | null => {
    for (const k of keys) {
      const v = r[k]
      if (typeof v === 'string' && v) return v
    }
    return null
  }
  const gatewayRef = str('gateway_reference', 'gatewayReference')
  return {
    id: str('id', 'contribution_id', 'contributionId'),
    accountNumber: str('accountNumber', 'account_number', 'virtualAccountNumber', 'virtual_account_number'),
    bankName: str('bankName', 'bank_name', 'bank'),
    amountMinor: num('amountMinor', 'amount_minor'),
    amount: num('amount'),
    currency: str('currency') || 'NGN',
    reference: str('reference', 'transferReference', 'transfer_reference') || gatewayRef,
    expiresAt: optStr('expiresAt', 'expires_at'),
    status: str('status') || 'pending',
    gateway_reference: gatewayRef || undefined,
    holdReason: optStr('holdReason', 'hold_reason'),
  }
}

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
        body: { church_id: input.churchId, category_id: input.categoryId, amountMinor: input.amountMinor, currency: input.currency },
        idempotencyKey: input.idempotencyKey || newIdempotencyKey(),
      })
      return normalizeBankTransfer(raw)
    },
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['contributions'] }); invalidateDashboardCounters(qc) },
  })
}
