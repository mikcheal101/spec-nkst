// Shared fetch for the contributions admin sections.
// Reads the session token from storage. Never invents authority:
// without a token the call short-circuits instead of going out bare.

const BASE = import.meta.env.VITE_CONTRIBUTION_API_URL || ''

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

export async function sectionFetch(path: string, init?: RequestInit) {
  const token = localStorage.getItem('accessToken')
  if (!token) {
    return { data: null, error: 'Sign in required.', status: 401 }
  }
  // Network failures propagate so callers render their generic error state.
  const res = await fetch(`${BASE}/api/v1${path}`, {
    ...init,
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
  })
  let body: unknown = null
  try {
    body = res.status === 204 ? null : await res.json()
  } catch {
    body = null
  }
  const data = (body as Record<string, unknown> | null)?.data ?? body
  if (res.ok) return { data, error: null as string | null, status: res.status }
  const payload = (body && typeof body === 'object' ? body : {}) as Record<string, unknown>
  const msg = (payload.message as string)
    || (payload.error as string) || `Request failed (${res.status})`
  return { data: null, error: msg, status: res.status }
}
