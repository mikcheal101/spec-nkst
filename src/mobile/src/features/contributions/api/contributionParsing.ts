// Defensive parsing for member contributions payloads. Every parser accepts
// `unknown` and returns null when a required field is missing or malformed, so
// a bad body becomes a coded denial instead of a render crash. Ids normalize to
// strings (the server may send numbers); amounts stay integer minor units.
// Strict TS: no `any`.

import type {
  Contribution,
  ContributionCategory,
  ContributionChannel,
  ContributionCurrencyCode,
  ContributionStatus,
  ContributionTotals,
  HistoryPage,
  Receipt,
  VirtualAccount,
} from './contributionTypes';

export function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

/** Trimmed non-empty string, or null. */
export function nonEmptyTextOf(value: unknown): string | null {
  return typeof value === 'string' && value.trim().length > 0 ? value.trim() : null;
}

/** Positive integer id (number or digit string) normalized to a string. */
export function idOf(value: unknown): string | null {
  if (typeof value === 'number' && Number.isInteger(value) && value > 0) return String(value);
  return nonEmptyTextOf(value);
}

/** Integer, or null. */
export function integerOf(value: unknown): number | null {
  return typeof value === 'number' && Number.isInteger(value) ? value : null;
}

/** Non-negative integer, or null. */
function countOf(value: unknown): number | null {
  const parsed = integerOf(value);
  return parsed !== null && parsed >= 0 ? parsed : null;
}

export function currencyOf(value: unknown): ContributionCurrencyCode | null {
  return value === 'NGN' || value === 'USD' || value === 'GBP' ? value : null;
}

export function statusOf(value: unknown): ContributionStatus | null {
  const name = typeof value === 'string' ? value.toUpperCase() : null;
  return name === 'PENDING' || name === 'SETTLED' || name === 'REVERSED' || name === 'FAILED'
    ? name
    : null;
}

export function channelOf(value: unknown): ContributionChannel | null {
  if (value === 'PAYSTACK_CHECKOUT' || value === 'DEDICATED_VIRTUAL_ACCOUNT') return value;
  return null;
}

/** One category row; an absent `active` flag defaults to active. */
export function categoryOf(value: unknown): ContributionCategory | null {
  if (!isRecord(value)) return null;
  const id = idOf(value.id);
  const name = nonEmptyTextOf(value.name);
  if (id === null || name === null) return null;
  const currency = currencyOf(value.currency);
  return {
    id,
    name,
    type: nonEmptyTextOf(value.type) ?? 'GENERAL',
    active: value.active !== false,
    ...(currency === null ? {} : { currency }),
  };
}

/** Required contribution fields, or null when any is missing or malformed. */
function contributionCoreOf(value: Record<string, unknown>): Omit<
  Contribution,
  'gatewayReference' | 'checkoutUrl' | 'settledAt'
> | null {
  const id = idOf(value.id);
  const categoryId = idOf(value.categoryId ?? value.category_id);
  const amountMinor = integerOf(value.amountMinor);
  const currency = currencyOf(value.currency);
  const status = statusOf(value.status);
  const channel = channelOf(value.channel);
  const createdAt = nonEmptyTextOf(value.createdAt ?? value.created_at);
  if (id === null || categoryId === null || amountMinor === null || currency === null) return null;
  if (status === null || channel === null || createdAt === null) return null;
  return { id, categoryId, amountMinor, currency, status, channel, createdAt };
}

/** One contribution row; camelCase and snake_case slots are both read. */
export function contributionOf(value: unknown): Contribution | null {
  if (!isRecord(value)) return null;
  const core = contributionCoreOf(value);
  if (core === null) return null;
  return {
    ...core,
    gatewayReference: nonEmptyTextOf(value.gatewayReference ?? value.gateway_reference),
    checkoutUrl: nonEmptyTextOf(value.checkoutUrl ?? value.checkout_url),
    settledAt: nonEmptyTextOf(value.settledAt ?? value.settled_at),
  };
}

/** One history page; malformed item rows are dropped, never crash the list. */
export function historyPageOf(value: unknown): HistoryPage | null {
  if (!isRecord(value) || !Array.isArray(value.items)) return null;
  const page = countOf(value.page);
  const size = countOf(value.size);
  const totalItems = countOf(value.totalItems ?? value.total_items);
  if (page === null || size === null || totalItems === null) return null;
  const items = value.items
    .map((row) => contributionOf(row))
    .filter((row): row is Contribution => row !== null);
  return { items, page, size, totalItems, totals: totalsOf(value.totals) };
}

/** Per-currency totals; non-integer entries are dropped, never summed. */
export function totalsOf(value: unknown): ContributionTotals {
  if (!isRecord(value)) return {};
  const totals: Record<string, number> = {};
  for (const [currency, amount] of Object.entries(value)) {
    const parsed = integerOf(amount);
    if (parsed !== null) totals[currency] = parsed;
  }
  return totals;
}

/** One settled receipt; a non-SETTLED status is malformed here. */
export function receiptOf(value: unknown): Receipt | null {
  if (!isRecord(value)) return null;
  const reference = nonEmptyTextOf(value.reference);
  const amountMinor = integerOf(value.amountMinor);
  const currency = currencyOf(value.currency);
  const settledAt = nonEmptyTextOf(value.settledAt ?? value.settled_at);
  const shareText = nonEmptyTextOf(value.shareText ?? value.share_text);
  if (reference === null || amountMinor === null || currency === null) return null;
  if (settledAt === null || shareText === null || value.status !== 'SETTLED') return null;
  return { reference, amountMinor, currency, settledAt, status: 'SETTLED', shareText };
}

/** One dedicated virtual account; optional expiry stays null when absent. */
export function virtualAccountOf(value: unknown): VirtualAccount | null {
  if (!isRecord(value)) return null;
  const bankName = nonEmptyTextOf(value.bankName ?? value.bank_name);
  const accountNumber = nonEmptyTextOf(value.accountNumber ?? value.account_number);
  const accountName = nonEmptyTextOf(value.accountName ?? value.account_name);
  if (bankName === null || accountNumber === null || accountName === null) return null;
  return {
    bankName,
    accountNumber,
    accountName,
    expiresAt: nonEmptyTextOf(value.expiresAt ?? value.expires_at),
  };
}
