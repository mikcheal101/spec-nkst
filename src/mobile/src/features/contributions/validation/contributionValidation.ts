// Amount and currency validation for member contributions (T062). Pure leaf:
// no UI, no transport, no storage. Owner decision: contributions accept NGN
// only - USD and GBP stay parseable in history rows but are never offered or
// accepted for a new payment. Amounts stay integer minor units end to end.
// Strict TS: no `any`.

export const CONTRIBUTION_CURRENCIES = ['NGN'] as const;

export type ContributionCurrency = (typeof CONTRIBUTION_CURRENCIES)[number];

/** One currency's display rules; all supported currencies use two fraction digits. */
export interface CurrencyRule {
  readonly code: ContributionCurrency;
  readonly label: string;
  readonly fractionDigits: number;
}

const CURRENCY_RULES: Record<ContributionCurrency, CurrencyRule> = {
  NGN: { code: 'NGN', label: 'Nigerian Naira', fractionDigits: 2 },
};

/** True iff the value is a currency a new contribution may use. */
export function isContributionCurrency(value: unknown): value is ContributionCurrency {
  return value === 'NGN';
}

/** Rules for one currency; the record is total over the union. */
export function currencyRuleOf(currency: ContributionCurrency): CurrencyRule {
  return CURRENCY_RULES[currency];
}

// Whole digits and at most 2 fraction digits; no sign, comma, or exponent.
// Split-based checks keep the security regex rule quiet (no nested quantifier).
const DIGITS = /^\d+$/;
const FRACTION = /^\d{0,2}$/;
const MAX_WHOLE_DIGITS = 12;

/**
 * Parses a major-unit entry ("12.50") into positive integer minor units.
 * Returns null for blank, zero, negative, over-precise, or unsafe values.
 * String math avoids binary floating-point rounding on the fraction.
 */
export function parseAmountToMinor(text: string): number | null {
  const parts = text.trim().split('.');
  if (parts.length > 2) return null;
  const whole = parts[0];
  const fraction = parts[1] ?? '';
  if (!DIGITS.test(whole) || whole.length > MAX_WHOLE_DIGITS || !FRACTION.test(fraction)) {
    return null;
  }
  const minor = Number(whole) * 100 + Number(fraction.padEnd(2, '0'));
  return Number.isSafeInteger(minor) && minor >= 1 ? minor : null;
}

/** Human message for one amount entry, or null when it is valid. */
export function amountErrorOf(text: string): string | null {
  if (text.trim().length === 0) return 'Enter an amount.';
  if (parseAmountToMinor(text) === null) return 'Enter a positive amount with at most 2 decimals.';
  return null;
}

/** Form values as typed, before validation narrows them. */
export interface ContributionDraft {
  readonly categoryId: string | null;
  readonly amount: string;
  readonly currency: string;
  readonly channel: string;
}

/** Field errors; a key is present only when that field is invalid. */
export interface ContributionDraftErrors {
  readonly categoryId?: string;
  readonly amount?: string;
  readonly currency?: string;
  readonly channel?: string;
}

/** The fund currency in canonical form, or null when the server sent none. */
function expectedCurrencyOf(categoryCurrency: string | null | undefined): string | null {
  if (typeof categoryCurrency !== 'string') return null;
  const normalized = categoryCurrency.trim().toUpperCase();
  return normalized.length === 0 ? null : normalized;
}

/** Validates one draft; an empty object means it is submittable. */
export function validateContributionDraft(
  draft: ContributionDraft,
  categoryCurrency?: string | null,
): ContributionDraftErrors {
  const errors: {
    categoryId?: string;
    amount?: string;
    currency?: string;
    channel?: string;
  } = {};
  if (draft.categoryId === null || draft.categoryId.trim().length === 0) {
    errors.categoryId = 'Choose a category.';
  }
  const expected = expectedCurrencyOf(categoryCurrency);
  // CURRENCY_MISMATCH: the draft can contradict the fund, which the server
  // would reject with a 400. Checked first so it keeps its own message.
  if (expected !== null && draft.currency !== expected) {
    errors.currency = `This fund accepts ${expected} only.`;
  } else if (!isContributionCurrency(draft.currency)) {
    errors.currency = 'Choose NGN.';
  } else {
    const amountError = amountErrorOf(draft.amount);
    if (amountError !== null) errors.amount = amountError;
  }
  if (draft.channel.trim().length === 0) errors.channel = 'Choose a payment method.';
  return errors;
}
