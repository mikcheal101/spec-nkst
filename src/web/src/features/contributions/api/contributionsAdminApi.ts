// Shared fetch for the contributions admin sections.
// Reads the session token from storage. Never invents authority:
// without a token the call short-circuits instead of going out bare.
// API adapters are a leaf: no UI, no hooks, no validation.

const BASE = import.meta.env.VITE_CONTRIBUTION_API_URL || ''

/** Coded message from an admin error envelope with a status fallback. */
function adminErrorMessage(body: unknown, status: number): string {
  const payload = (body && typeof body === 'object' ? body : {}) as Record<string, unknown>
  return (payload.message as string)
    || (payload.error as string) || `Request failed (${status})`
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
  return { data: null, error: adminErrorMessage(body, res.status), status: res.status }
}

/** Admin category governance fetch with the no-token short-circuit. */
export async function adminFetch(path: string, init?: RequestInit) {
  const token = localStorage.getItem('accessToken')
  // No-token short-circuit: never issue a bare unauthenticated admin call.
  if (!token) return { data: null as unknown, error: 'Sign in required.', status: 401 }
  const res = await fetch(`${BASE}/api/v1${path}`, { ...init,
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` } })
  const body = res.status === 204 ? null : await res.json().catch(() => null)
  const data = (body as Record<string, unknown>)?.data ?? body
  if (res.ok) return { data: data as unknown, error: null as string | null, status: res.status }
  return { data: null as unknown, error: adminErrorMessage(body, res.status), status: res.status }
}
