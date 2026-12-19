import type { ContributionReceipt } from '../hooks/useContributions'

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

function pickStr(r: Record<string, unknown>, ...keys: string[]): string {
  for (const k of keys) {
    const v = r[k]
    if (typeof v === 'string' && v) return v
  }
  return ''
}

function pickNum(r: Record<string, unknown>, ...keys: string[]): number | undefined {
  for (const k of keys) {
    const v = r[k]
    if (typeof v === 'number' && Number.isFinite(v)) return v
  }
  return undefined
}

function pickOptStr(r: Record<string, unknown>, ...keys: string[]): string | null {
  for (const k of keys) {
    const v = r[k]
    if (typeof v === 'string' && v) return v
  }
  return null
}

/**
 * Normalize snake_case/camelCase virtual-account payloads into one shape.
 *
 * The canonical DVA presentation nests the issued account under `account`
 * (BankTransferController.presentTransfer). Spreading it over the row keeps
 * nested values authoritative while flat fields still serve the legacy shape
 * an older contributions-service can answer with during a rolling deploy.
 */
export function normalizeBankTransfer(raw: unknown): BankTransferInitiation {
  const r = (raw && typeof raw === 'object' ? raw : {}) as Record<string, unknown>
  const account = (r.account && typeof r.account === 'object' ? r.account : {}) as Record<string, unknown>
  const row = { ...r, ...account }
  const gatewayRef = pickStr(r, 'gateway_reference', 'gatewayReference')
  return {
    id: pickStr(r, 'id', 'contribution_id', 'contributionId'),
    accountNumber: pickStr(row, 'accountNumber', 'account_number', 'virtualAccountNumber', 'virtual_account_number'),
    bankName: pickStr(row, 'bankName', 'bank_name', 'bank'),
    amountMinor: pickNum(row, 'amountMinor', 'amount_minor'),
    amount: pickNum(r, 'amount'),
    currency: pickStr(row, 'currency') || 'NGN',
    reference: pickStr(row, 'reference', 'transferReference', 'transfer_reference') || gatewayRef,
    expiresAt: pickOptStr(r, 'expiresAt', 'expires_at'),
    status: pickStr(r, 'status') || 'pending',
    gateway_reference: gatewayRef || undefined,
    holdReason: pickOptStr(r, 'holdReason', 'hold_reason'),
  }
}
