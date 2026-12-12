import type { ContributionReceipt } from './useContributions'

// ─── Bank-transfer payload shapes (split from useBankTransfer) ───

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
