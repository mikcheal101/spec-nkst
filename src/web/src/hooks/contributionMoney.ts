// Shared minor-unit money helpers for contributions.
// One canonical rule: amounts cross the wire in minor units; when both
// representations are present the minor-unit field wins.

const minorFormat = new Intl.NumberFormat('en-US', {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
})

/** Format a minor-unit amount with exactly two fraction digits. */
export function formatMinor(amountMinor: number, currency: string): string {
  return `${currency} ${minorFormat.format(amountMinor / 100)}`
}

/** Convert major units to minor units once (single rounding point). */
export function toMinor(amountMajor: number): number {
  return Math.round(amountMajor * 100)
}

type Minorish = {
  amountMinor?: unknown
  amount_minor?: unknown
  amount?: unknown
} | null | undefined

function asFiniteNumber(value: unknown): number | undefined {
  return typeof value === 'number' && Number.isFinite(value) ? value : undefined
}

/**
 * Canonical minor-unit resolution: an explicit minor-unit field wins over a
 * major-unit `amount`. Returns undefined when neither is a finite number.
 */
export function resolveAmountMinor(raw: Minorish): number | undefined {
  if (!raw || typeof raw !== 'object') return undefined
  const minor = asFiniteNumber(raw.amountMinor) ?? asFiniteNumber(raw.amount_minor)
  if (minor !== undefined) return minor
  const major = asFiniteNumber(raw.amount)
  return major === undefined ? undefined : Math.round(major * 100)
}
