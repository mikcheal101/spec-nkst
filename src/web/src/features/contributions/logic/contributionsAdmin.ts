/** Pure admin-list helpers for the contributions feature (no fetch, no UI). */

/** Default page size for admin list calls; DataTables never get unbounded arrays. */
export const ADMIN_PAGE_SIZE = 20

/** Append page/size query support to an admin list query. */
export function withPaging(q: URLSearchParams, page: number, size: number = ADMIN_PAGE_SIZE): void {
  q.set('page', String(Math.max(0, page)))
  q.set('size', String(Math.max(1, size)))
}

export interface DayBound {
  iso: string | null
  error: string | null
}

/**
 * Local day bound for a `YYYY-MM-DD` date input: start of day by default,
 * end of day when `endOfDay` is set. Invalid input yields a field error
 * instead of throwing (Date.toISOString on an invalid date throws).
 */
export function dayBoundISO(value: string, endOfDay: boolean): DayBound {
  if (!value) return { iso: null, error: null }
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value.trim())
  if (!m) return { iso: null, error: `Invalid date: ${value}` }
  const y = Number(m[1])
  const mo = Number(m[2]) - 1
  const d = Number(m[3])
  const at = endOfDay ? new Date(y, mo, d, 23, 59, 59, 999) : new Date(y, mo, d, 0, 0, 0, 0)
  if (Number.isNaN(at.getTime()) || at.getFullYear() !== y || at.getMonth() !== mo || at.getDate() !== d) {
    return { iso: null, error: `Invalid date: ${value}` }
  }
  return { iso: at.toISOString(), error: null }
}

/** Client-side cap: DataTables never receive unbounded arrays. */
export function paginate<T>(rows: T[], page: number, size: number = ADMIN_PAGE_SIZE): T[] {
  return rows.slice(page * size, page * size + size)
}

/** Admin-governed contribution category. */
export type AdminCategory = {
  id: string
  name: string
  type: 'tithe' | 'offering' | 'custom-other'
  currency: 'NGN' | 'USD'
  active: boolean
}

/** Category option for the member give dialog. */
export interface GiveCategory {
  id: string
  name: string
  currency: string
  minAmountMinor?: number | null
  maxAmountMinor?: number | null
}

/** Admin contribution record row. */
export interface RecordRow {
  id?: string
  categoryId?: number
  amountMinor?: number
  currency?: string
  status?: string
  createdAt?: string
}

/** Gateway reconciliation review row. */
export interface ReconciliationRow {
  id: string
  contributionId?: string
  gatewayReference?: string
  gatewayEventId?: string
  matchResult?: string
  createdAt?: string
  updatedAt?: string
}

import { ApiError } from '../../../shared/utils/error'
import { checkCurrency, checkRange } from './contributionValidation'

/**
 * Fail closed while offline so a reconnect cannot leave a duplicate record
 * (FR-011). Status 503 matches the checkout guard callers always relied on.
 */
export function assertOnline(): void {
  if (typeof navigator !== 'undefined' && !navigator.onLine) {
    throw new ApiError('You are offline. Reconnect and retry; no duplicate will be created.', { status: 503, code: 'OFFLINE' })
  }
}

export interface CheckoutAmountInput {
  currency: string
  amountMinor: number
  category?: { minAmountMinor?: number | null; maxAmountMinor?: number | null } | null
}

export function assertCheckoutAmount(
  input: CheckoutAmountInput,
  formatMinor: (minor: number, currency: string) => string,
): void {
  const failed = checkCurrency(input) ?? checkRange(input, formatMinor)
  if (failed) throw failed
}

/** Per-currency settled subtotal display (no conversion across currencies). */
export function formatAdminAmount(minor: number, currency: string): string {
  return `${currency} ${(minor / 100).toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
}

/** Admin timestamp display; blank when the value is missing. */
export function formatAdminWhen(value?: string): string {
  return value ? new Date(value).toLocaleString() : ''
}

