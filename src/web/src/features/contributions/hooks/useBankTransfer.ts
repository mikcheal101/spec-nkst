import { useMutation, useQueryClient } from '@tanstack/react-query'
import { invalidateDashboardCounters } from '../../../hooks/queryInvalidation'
import { contributionRequest, newIdempotencyKey } from '../api/contributionClient'
import { assertCheckoutAmount } from '../logic/contributionsAdmin'
import { formatMinor, resolveAmountMinor } from '../logic/contributionMoney'
import { isMismatchHold, normalizeBankTransfer } from '../logic/contributionPayloads'
import type { ContributionSubmitInput } from './useContributions'
import type { BankTransferInitiation } from '../logic/contributionPayloads'

// Shared transport lives in ../api/contributionClient (API adapters are a
// leaf); re-exported here so existing imports keep working.
export { contributionRequest, newIdempotencyKey } from '../api/contributionClient'

export { formatMinor, isMismatchHold, normalizeBankTransfer, resolveAmountMinor }
export type { BankTransferInitiation } from '../logic/contributionPayloads'

// ─── Bank-transfer channel (T050) ───

/** Bank-transfer initiate: POST /contributions/bank-transfer/initiate with Idempotency-Key. */
export function useInitiateBankTransfer() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: async (input: ContributionSubmitInput): Promise<BankTransferInitiation> => {
      assertCheckoutAmount(input, formatMinor)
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
