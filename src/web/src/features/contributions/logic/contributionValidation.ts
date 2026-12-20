import { ApiError } from '../../../shared/utils/error'
import type { CheckoutAmountInput, GiveCategory } from './contributionsAdmin'

function unsupportedCurrencyError(currency: string): ApiError {
  return new ApiError(`Unsupported currency ${currency}. Use NGN or USD.`, { status: 400, code: 'UNSUPPORTED_CURRENCY' })
}

function rangeError(bound: number, currency: string, below: boolean, formatMinor: (minor: number, currency: string) => string): ApiError {
  const direction = below ? 'below the minimum' : 'above the maximum'
  return new ApiError(`Amount is ${direction} of ${formatMinor(bound, currency)} for this category.`, { status: 422, code: 'AMOUNT_OUT_OF_RANGE' })
}

export function checkCurrency(input: CheckoutAmountInput): ApiError | null {
  if (input.currency === 'NGN' || input.currency === 'USD') return null
  return unsupportedCurrencyError(input.currency)
}

export function checkRange(
  input: CheckoutAmountInput,
  formatMinor: (minor: number, currency: string) => string,
): ApiError | null {
  const min = input.category?.minAmountMinor ?? null
  const max = input.category?.maxAmountMinor ?? null
  if (min != null && input.amountMinor < min) return rangeError(min, input.currency, true, formatMinor)
  if (max != null && input.amountMinor > max) return rangeError(max, input.currency, false, formatMinor)
  return null
}

export interface GiveFormState {
  categoryId: string
  amount: string
  currency: string
}

export type GiveValidation =
  | { ok: true; minor: number }
  | { ok: false; error: string }

export interface LegacyRecordState {
  amount: string
  currency: string
  type: string
  notes: string
  contributorName: string
}

/**
 * Legacy record-form validation: required contributor, numeric major amount,
 * single conversion to integer minor units. Returns the coded error text.
 */
export function validateLegacyRecord(
  form: LegacyRecordState,
  t: (key: string) => string,
): { ok: true; minor: number } | { ok: false; error: string } {
  if (!form.contributorName.trim()) {
    const m = t('validation.requiredFields')
    return { ok: false, error: m }
  }
  // Numeric validation uses Number(): parseFloat would accept trailing junk.
  const major = Number(form.amount)
  if (form.amount.trim() === '' || !Number.isFinite(major) || major <= 0) {
    return { ok: false, error: t('validation.requiredFields') }
  }
  // Single conversion point: minor units are integers greater than zero.
  const minor = Math.round(Number(form.amount) * 100)
  if (!Number.isInteger(minor) || minor <= 0) {
    return { ok: false, error: t('validation.requiredFields') }
  }
  return { ok: true, minor }
}

function checkGivePresence(
  form: GiveFormState,
  t: (key: string, fallback?: string) => string,
): { major: number } | { error: string } {
  // Numeric validation uses Number(): parseFloat would accept trailing junk.
  const major = Number(form.amount)
  if (!form.categoryId || !Number.isFinite(major) || major <= 0) {
    return { error: t('contributions.enterAmount', 'Enter a category and a valid amount.') }
  }
  return { major }
}

function checkGiveMinor(
  major: number,
  t: (key: string, fallback?: string) => string,
): { minor: number } | { error: string } {
  // Single conversion point: minor units are integers greater than zero.
  const minor = Math.round(major * 100)
  if (!Number.isInteger(minor) || minor <= 0) {
    return { error: t('contributions.enterAmount', 'Enter a category and a valid amount.') }
  }
  return { minor }
}

function checkGiveRange(
  minor: number,
  selected: GiveCategory | null,
  formatMinor: (minor: number, currency: string) => string,
): { error: string } | null {
  if (selected?.minAmountMinor != null && minor < selected.minAmountMinor) {
    return { error: `AMOUNT_OUT_OF_RANGE: Amount is below the minimum of ${formatMinor(selected.minAmountMinor, selected.currency)} for this category.` }
  }
  if (selected?.maxAmountMinor != null && minor > selected.maxAmountMinor) {
    return { error: `AMOUNT_OUT_OF_RANGE: Amount is above the maximum of ${formatMinor(selected.maxAmountMinor, selected.currency)} for this category.` }
  }
  return null
}

/**
 * Give-dialog validation (single conversion point: minor units are integers
 * greater than zero). Numeric checks use Number(): parseFloat would accept
 * trailing junk. Returns the coded error text the dialog surfaces.
 */
export function validateGiveInput(
  form: GiveFormState,
  selected: GiveCategory | null,
  online: boolean,
  formatMinor: (minor: number, currency: string) => string,
  t: (key: string, fallback?: string) => string,
): GiveValidation {
  if (!online) {
    return { ok: false, error: 'OFFLINE: You are offline. Reconnect and retry; no duplicate will be created.' }
  }
  const presence = checkGivePresence(form, t)
  if ('error' in presence) return { ok: false, error: presence.error }
  if (checkCurrency({ currency: form.currency, amountMinor: 0 })) {
    return { ok: false, error: `UNSUPPORTED_CURRENCY: Unsupported currency ${form.currency}. Use NGN or USD.` }
  }
  const converted = checkGiveMinor(presence.major, t)
  if ('error' in converted) return { ok: false, error: converted.error }
  const ranged = checkGiveRange(converted.minor, selected, formatMinor)
  if (ranged) return { ok: false, error: ranged.error }
  return { ok: true, minor: converted.minor }
}
