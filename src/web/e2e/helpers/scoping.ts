import { expect, type APIRequestContext, type Page } from '@playwright/test'

/**
 * T003 — shared cross-stack seeding helpers for the `013` scoping journeys.
 *
 * These helpers call the real api-service/http surface with a bearer token obtained by the
 * existing UI sign-in helper in the calling spec. Every record they create carries the
 * caller's unique prefix so {@link cleanupByNamePrefix} can remove it afterwards without
 * touching seeded baseline data.
 */

export interface SeededChurch {
  id: number
  name: string
}

export interface SeededMember {
  id: number
  churchId: number
}

export interface ScopingApi {
  request: APIRequestContext
  token: string
  /** Absolute api-service origin, e.g. `http://127.0.0.1:8080`. */
  baseURL: string
}

export function apiBaseURL(): string {
  return process.env.API_BASE_URL ?? process.env.PLAYWRIGHT_API_BASE_URL ?? 'http://127.0.0.1:8080'
}

export function uniqueName(prefix: string): string {
  return `${prefix} ${Date.now()}-${Math.random().toString(36).slice(2, 8)}`
}

function authHeaders(token: string): Record<string, string> {
  return { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' }
}

/** Signs in through the UI and returns the access token the app stored. */
export async function signInAndCaptureToken(
  page: Page,
  username: string,
  password: string,
): Promise<string> {
  await page.goto('/login')
  await page.getByLabel('Username').fill(username)
  await page.getByLabel('Password').fill(password)
  await page.getByRole('button', { name: 'Sign In' }).click()
  await expect(page).toHaveURL(/\/dashboard/, { timeout: 30000 })
  const token = await page.evaluate(() => localStorage.getItem('accessToken'))
  expect(token, 'access token after sign-in').toBeTruthy()
  return token as string
}

export async function createChurch(
  api: ScopingApi,
  name: string,
  address: string,
  parentChurchId?: number,
): Promise<SeededChurch> {
  const response = await api.request.post(`${api.baseURL}/api/v1/churches`, {
    headers: authHeaders(api.token),
    data: { name, address, parentChurchId },
  })
  expect(response.status(), `create church ${name}`).toBeLessThan(300)
  const body = await response.json()
  return { id: body.id as number, name }
}

export async function grantChurchScope(
  api: ScopingApi,
  userId: number,
  churchId: number,
): Promise<void> {
  const response = await api.request.post(
    `${api.baseURL}/api/v1/users/${userId}/church-scopes`,
    { headers: authHeaders(api.token), data: { churchId } },
  )
  expect(response.status(), `grant scope church=${churchId}`).toBeLessThan(300)
}

export async function assignSubChurchAdmin(
  api: ScopingApi,
  churchId: number,
  assigneeUserId: number,
  reason = 'e2e scoping fixture',
): Promise<number> {
  const response = await api.request.post(
    `${api.baseURL}/api/v1/churches/${churchId}/admin-assignments`,
    { headers: authHeaders(api.token), data: { assigneeUserId, reason } },
  )
  expect(response.status(), `assign sub-church admin church=${churchId}`).toBeLessThan(300)
  return (await response.json()).id as number
}

export async function createMember(
  api: ScopingApi,
  churchId: number,
  phone: string,
  firstName: string,
  lastName = 'Scoping',
): Promise<SeededMember> {
  const response = await api.request.post(`${api.baseURL}/api/v1/members`, {
    headers: authHeaders(api.token),
    data: {
      churchId,
      firstName,
      lastName,
      middleName: '',
      gender: 'MALE',
      tel: phone,
      emailAddress: '',
      address: '1 Fixture Way',
      isBaptised: false,
    },
  })
  expect(response.status(), `create member in church=${churchId}`).toBeLessThan(300)
  const body = await response.json()
  return { id: body.id as number, churchId }
}

/**
 * Creates `parent -> child -> grandchild` plus a peer hierarchy and returns the ids so a
 * journey can switch principals without inventing a second seeding shape.
 */
export async function seedDisjointHierarchies(api: ScopingApi, prefix: string) {
  const a = await createChurch(api, `${prefix} A`, '1 A Way')
  const a1 = await createChurch(api, `${prefix} A1`, '2 A Way', a.id)
  const a1a = await createChurch(api, `${prefix} A1a`, '3 A Way', a1.id)
  const b = await createChurch(api, `${prefix} B`, '4 B Way')
  return { a, a1, a1a, b }
}

/** Deletes every church whose name starts with the prefix (children first). */
export async function cleanupByNamePrefix(api: ScopingApi, prefix: string): Promise<void> {
  const response = await api.request.get(
    `${api.baseURL}/api/v1/churches?query=${encodeURIComponent(prefix)}&size=200`,
    { headers: authHeaders(api.token) },
  )
  if (!response.ok()) return
  const body = await response.json()
  const rows: Array<{ id: number; name: string; parentChurch?: { id?: number } | null }> =
    Array.isArray(body) ? body : (body.content ?? [])
  const matches = rows.filter((row) => row.name.startsWith(prefix))
  const depth = (row: (typeof matches)[number]) => (row.parentChurch?.id ? 1 : 0)
  for (const row of [...matches].sort((left, right) => depth(right) - depth(left))) {
    await api.request.delete(`${api.baseURL}/api/v1/churches/${row.id}`, {
      headers: authHeaders(api.token),
    })
  }
}
