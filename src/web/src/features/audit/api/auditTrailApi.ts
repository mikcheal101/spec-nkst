import type { AuditTrailEvent } from '../types'

// Mirrors the contributions admin fetch helpers. Reads the session token from
// storage and never invents authority: without a token the call short-circuits
// instead of going out bare.

const BASE = import.meta.env.VITE_CONTRIBUTION_API_URL || ''

/** Default page size for admin list calls; DataTables never get unbounded arrays. */
export const ADMIN_PAGE_SIZE = 20

/** Append page/size query support to an admin list query. */
function withPaging(q: URLSearchParams, page: number, size: number = ADMIN_PAGE_SIZE): void {
  q.set('page', String(Math.max(0, page)))
  q.set('size', String(Math.max(1, size)))
}

interface DayBound {
  iso: string | null
  error: string | null
}

/**
 * Local day bound for a `YYYY-MM-DD` date input: start of day by default, end
 * of day when `endOfDay` is set. Invalid input yields a field error instead of
 * throwing (Date.toISOString on an invalid date throws).
 */
function dayBoundISO(value: string, endOfDay: boolean): DayBound {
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

interface SectionResult {
  data: unknown
  error: string | null
  status: number
}

/** Read one admin response body; unparseable bodies become null. */
async function readSectionBody(res: Response): Promise<unknown> {
  try {
    return res.status === 204 ? null : await res.json()
  } catch {
    return null
  }
}

/** Normalize one admin response into data or a human-readable error. */
function sectionOutcome(res: Response, body: unknown): SectionResult {
  const data = (body as Record<string, unknown> | null)?.data ?? body
  if (res.ok) return { data, error: null, status: res.status }
  const payload = (body && typeof body === 'object' ? body : {}) as Record<string, unknown>
  const msg = (payload.message as string) || (payload.error as string) || `Request failed (${res.status})`
  return { data: null, error: msg, status: res.status }
}

async function sectionFetch(path: string, init?: RequestInit): Promise<SectionResult> {
  const token = localStorage.getItem('accessToken')
  if (!token) {
    return { data: null, error: 'Sign in required.', status: 401 }
  }
  // Network failures propagate so callers render their generic error state.
  const res = await fetch(`${BASE}/api/v1${path}`, {
    ...init,
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
  })
  return sectionOutcome(res, await readSectionBody(res))
}

/** Build the audit-events query for one filter set and page. */
function auditTrailQuery(
  f: { entityType: string; action: string; from: string; to: string },
  page: number,
): { search: string; dateError: string | null } {
  const from = dayBoundISO(f.from, false)
  const to = dayBoundISO(f.to, true)
  const bad = from.error ?? to.error
  if (bad) return { search: '', dateError: bad }
  const q = new URLSearchParams()
  if (f.entityType) q.set('entity_type', f.entityType)
  if (f.action.trim()) q.set('action', f.action.trim())
  if (from.iso) q.set('from', from.iso)
  if (to.iso) q.set('to', to.iso)
  withPaging(q, page)
  const qs = q.toString() ? `?${q}` : ''
  return { search: qs, dateError: null }
}

/** Client-side cap: DataTables never receive unbounded arrays. */
export function paginate<T>(rows: T[], page: number, size: number = ADMIN_PAGE_SIZE): T[] {
  return rows.slice(page * size, page * size + size)
}

/** Normalize the audit-events payload into rows. */
function toTrailRows(data: unknown): AuditTrailEvent[] {
  return Array.isArray(data) ? (data as AuditTrailEvent[]) : []
}

export interface TrailPageResult {
  rows: AuditTrailEvent[]
  error: string | null
  denied: boolean
  dateError: string | null
}

/** One filtered audit-events page: query build, fetch, and normalization. */
export async function requestTrailPage(
  filters: { entityType: string; action: string; from: string; to: string },
  page: number,
  fallbackError: string,
): Promise<TrailPageResult> {
  const built = auditTrailQuery(filters, page)
  if (built.dateError) return { rows: [], error: null, denied: false, dateError: built.dateError }
  try {
    const res = await sectionFetch(`/admin/audit-events${built.search}`)
    if (res.error) {
      if (res.status === 403) return { rows: [], error: null, denied: true, dateError: null }
      return { rows: [], error: res.error, denied: false, dateError: null }
    }
    return { rows: toTrailRows(res.data), error: null, denied: false, dateError: null }
  } catch {
    return { rows: [], error: fallbackError, denied: false, dateError: null }
  }
}
