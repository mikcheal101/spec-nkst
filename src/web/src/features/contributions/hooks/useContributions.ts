import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { contributionApi } from '../../../services/api'
import { unwrap } from '../../../hooks/useApi'
import { ApiError } from '../../../shared/utils/error'
import { invalidateDashboardCounters } from '../../../hooks/queryInvalidation'
import { contributionRequest, newIdempotencyKey } from '../api/contributionClient'
import { assertCheckoutAmount, assertOnline } from '../logic/contributionsAdmin'
import { codedMessage } from '../logic/contributionErrors'
import { formatMinor } from '../logic/contributionMoney'
import { toMinor as sharedToMinor } from '../logic/contributionMoney'

export function useContributionsList(_params?: { churchId?: string }) {
  return useQuery({
    queryKey: ['contributions'],
    // Server scopes by caller claims; a client churchId is ignored on purpose.
    queryFn: async () => {
      if (!localStorage.getItem('accessToken')) {
        throw new ApiError('Sign in required.', { status: 401, code: 'UNAUTHENTICATED' })
      }
      return unwrap(contributionApi.listContributions())
    },
  })
}

export function useRecordContribution() {
  const qc = useQueryClient()
  return useMutation({
    // Legacy record form posts minor units with a caller-supplied
    // Idempotency-Key (fresh per form open, reused across retries).
    mutationFn: (data: Record<string, unknown>) => {
      const key = typeof data.idempotencyKey === 'string' && data.idempotencyKey
        ? data.idempotencyKey
        : newIdempotencyKey()
      const { idempotencyKey: _ignored, ...body } = data
      return contributionRequest<unknown>('/api/v1/contributions', {
        method: 'POST',
        body,
        idempotencyKey: key,
      })
    },
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['contributions'] }); invalidateDashboardCounters(qc) },
  })
}

// ─── Member discovery + checkout (US1) ───
// Bank-transfer channel lives in ./useBankTransfer (re-exported below).

/** Checkout channel. Only paystack is wired in T028; bank-transfer lands in T050. */
export type CheckoutChannel = 'paystack' | 'bank-transfer'

export interface ContributionCategory {
  id: string
  name: string
  type: string
  currency: string
  active: boolean
  minAmountMinor?: number | null
  maxAmountMinor?: number | null
}

export interface ContributionReceipt {
  id: string
  amountMinor?: number
  amount?: number
  currency: string
  category_id?: string
  category?: string
  status: 'pending' | 'settled' | 'reversed' | 'failed' | string
  gateway_reference?: string
}

export interface ContributionSubmitInput {
  categoryId: string
  amountMinor: number
  currency: string
  /** Deprecated: ignored. The server scopes church from the caller claims. */
  churchId?: string
  category?: ContributionCategory | null
  channel?: CheckoutChannel
  idempotencyKey?: string
}

/** Member discovery: active categories of the caller church only. */
export function useContributionCategories() {
  return useQuery({
    queryKey: ['contribution-categories'],
    queryFn: () => contributionRequest<ContributionCategory[]>('/api/v1/contributions/categories'),
  })
}

function toMinor(amountMajor: number): number {
  return sharedToMinor(amountMajor)
}

export { codedMessage }

/** Member checkout: POST /contributions with Idempotency-Key. NGN/USD only. */
export function useSubmitContribution() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (input: ContributionSubmitInput) => {
      // Offline guard: fail closed before any network call so a reconnect
      // cannot leave a duplicate pending record (FR-011). Client-side
      // currency guard rejects GBP (and others) before any call (FR-005).
      assertOnline()
      assertCheckoutAmount(input, formatMinor)
      return contributionRequest<ContributionReceipt>('/api/v1/contributions', {
        method: 'POST',
        // church_id is intentionally omitted: the server scopes the call from
        // the caller's claims, so a client value could only tamper with scope.
        body: {
          category_id: input.categoryId,
          amountMinor: input.amountMinor,
          currency: input.currency,
        },
        idempotencyKey: input.idempotencyKey || newIdempotencyKey(),
      })
    },
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['contributions'] }); invalidateDashboardCounters(qc) },
  })
}

/**
 * Member receipt: polls while pending, settles when the gateway webhook lands.
 * Retry is limited to one extra attempt; offline pauses automatically.
 */
export function useContributionReceipt(id: string | null) {
  return useQuery({
    queryKey: ['contribution-receipt', id],
    queryFn: () => contributionRequest<ContributionReceipt>(`/api/v1/contributions/${id}`),
    enabled: !!id,
    retry: 1,
    refetchInterval: (query) => {
      const status = (query.state.data as ContributionReceipt | undefined)?.status
      return status === 'pending' ? 3000 : false
    },
  })
}

// ─── Bank-transfer channel (T050 hardening) ───
// Implemented in ./useBankTransfer; re-exported here so existing imports keep working.
export { formatMinor, isMismatchHold, newIdempotencyKey, normalizeBankTransfer, resolveAmountMinor, useInitiateBankTransfer } from './useBankTransfer'
export { toMinor }
