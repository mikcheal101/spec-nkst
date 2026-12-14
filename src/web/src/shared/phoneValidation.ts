/** Shared phone format rule for member contact forms. */
const PHONE_SEPARATORS = /[\s\-()]/g

/**
 * Check phone format.
 * Strip spaces, dashes, and parentheses first.
 * Allow one optional leading plus.
 * Require 7 to 15 digits after cleanup.
 */
export function isValidPhone(value: string | null | undefined): boolean {
  if (typeof value !== 'string') return false
  if (!value.trim()) return false
  const stripped = value.replace(PHONE_SEPARATORS, '')
  if (!stripped) return false
  const digits = stripped.startsWith('+') ? stripped.slice(1) : stripped
  if (digits.includes('+')) return false
  return /^\d{7,15}$/.test(digits)
}
