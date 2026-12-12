// Shared fetch for the contributions admin sections.
// Reads the session token from storage. Never invents authority.

const BASE = import.meta.env.VITE_CONTRIBUTION_API_URL || ''

export async function sectionFetch(path: string) {
  const token = localStorage.getItem('accessToken')
  const res = await fetch(`${BASE}/api/v1${path}`, {
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) } })
  const body = await res.json().catch(() => null)
  const data = (body as Record<string, unknown>)?.data ?? body
  if (res.ok) return { data, error: null as string | null, status: res.status }
  const msg = (body as Record<string, unknown>)?.message as string
    || (body as Record<string, unknown>)?.error as string || `Request failed (${res.status})`
  return { data: null, error: msg, status: res.status }
}
