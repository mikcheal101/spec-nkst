/** Map server policy violations to localized guidance strings. */
import { ApiError } from '../shared/utils/error'

export const VIOLATION_KEYS = [
  'TOO_SHORT',
  'MISSING_UPPER',
  'MISSING_LOWER',
  'MISSING_NUMBER',
  'MISSING_SYMBOL',
  'COMMON_PASSWORD',
  'SAME_AS_CURRENT',
  'CONTAINS_IDENTITY',
  'MISMATCH',
] as const

export type RotationError =
  | { kind: 'expired' }
  | { kind: 'ineligible' }
  | { kind: 'violations'; messages: string[] }
  | { kind: 'message'; text: string }

/** Classify a rotation failure so the form stays lean. */
export function classifyRotationError(
  err: unknown,
  t: (key: string) => string,
): RotationError {
  const apiError = err instanceof ApiError ? err : null
  if (apiError?.code === 'AUTH_TEMPORARY_CREDENTIAL_EXPIRED') return { kind: 'expired' }
  if (apiError?.code === 'AUTH_ACCOUNT_NOT_ELIGIBLE') return { kind: 'ineligible' }
  const raw = apiError?.details?.violations
  if (Array.isArray(raw) && raw.length > 0) {
    return { kind: 'violations', messages: localizeViolations(raw, t) }
  }
  return { kind: 'message', text: apiError?.message || t('firstLogin.genericError') }
}

/** Map raw server violations to localized guidance strings. */
export function localizeViolations(
  rawViolations: unknown[],
  t: (key: string) => string,
): string[] {
  return rawViolations.map((item) => {
    const violation = (item && typeof item === 'object' ? item : {}) as Record<string, unknown>
    const code = typeof violation.code === 'string' ? violation.code : ''
    const known = VIOLATION_KEYS.includes(code as (typeof VIOLATION_KEYS)[number])
    if (known) return t(`firstLogin.violations.${code}`)
    if (typeof violation.message === 'string') return violation.message
    return t('firstLogin.violations.UNKNOWN')
  })
}
