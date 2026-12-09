import { expect, type Page, type Route } from '@playwright/test'

/**
 * Shared primitives for the 020 member-tier web E2E suites (T026, T040, T052,
 * T068) and the Scenario 5 audit-ledger proof.
 *
 * Every helper mirrors the loopback-mocked API contract used across the tier
 * specs: JWT-shaped tokens decoded from the Authorization header, Spring Page
 * envelopes, the guard-errors denial shape from contracts/guard-errors.md,
 * and the audit-ledger query filtered by `targetMemberId`.
 */

export interface TierPrincipal {
  sub: string
  churchId: string
}

export function encodeTierToken(payload: Record<string, unknown>): string {
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
  return `${encode({ alg: 'HS256', typ: 'JWT' })}.${encode(payload)}.sig`
}

export async function authenticateTier(page: Page, accessToken: string): Promise<string> {
  await page.addInitScript((token: string) => {
    localStorage.setItem('accessToken', token)
    localStorage.setItem('refreshToken', 'fake-refresh-token')
  }, accessToken)
  return accessToken
}

export function decodeTierPrincipal(authHeader: string | null): TierPrincipal | null {
  if (!authHeader || !authHeader.startsWith('Bearer ')) return null
  try {
    const payload = JSON.parse(
      Buffer.from(authHeader.slice('Bearer '.length).split('.')[1] ?? '', 'base64url').toString('utf8'),
    ) as { sub?: string; churchId?: string }
    if (!payload.sub) return null
    return { sub: payload.sub, churchId: payload.churchId ?? '' }
  } catch {
    return null
  }
}

export function decodeTierSubject(authHeader: string | null): string | null {
  return decodeTierPrincipal(authHeader)?.sub ?? null
}

export async function fulfillTierJson(route: Route, body: unknown, status = 200): Promise<void> {
  await route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) })
}

export function contractDenialBody(path: string, correlationId: string): Record<string, unknown> {
  return {
    timestamp: new Date().toISOString(),
    status: 403,
    error: 'Forbidden',
    code: 'AUTHZ_FORBIDDEN',
    message: 'Access denied',
    path,
    correlationId,
    details: null,
  }
}

/** 403 denial with an `X-Correlation-ID` echo, per contracts/guard-errors.md. */
export async function fulfillContractDenial(route: Route, path: string, fallbackId: string): Promise<void> {
  const correlationId = route.request().headers()['x-correlation-id'] ?? fallbackId
  await route.fulfill({
    status: 403,
    headers: { 'X-Correlation-ID': correlationId },
    contentType: 'application/json',
    body: JSON.stringify(contractDenialBody(path, correlationId)),
  })
}

export const TIER_DENIAL_KEYS = [
  'code',
  'correlationId',
  'details',
  'error',
  'message',
  'path',
  'status',
  'timestamp',
].sort()

export interface TierApiResult {
  status: number
  correlationHeader: string | null
  contentType: string | null
  body: unknown
}

export async function apiFetchTier(
  page: Page,
  method: string,
  path: string,
  options: { token?: string | null; body?: unknown; correlationId?: string; fallbackId?: string } = {},
): Promise<TierApiResult> {
  return page.evaluate(
    async ({ method: m, path: p, token, body, correlationId, fallbackId }) => {
      const headers: Record<string, string> = {
        'Content-Type': 'application/json',
        'X-Correlation-ID': correlationId ?? fallbackId,
      }
      if (token) headers.Authorization = `Bearer ${token}`
      const response = await fetch(p, {
        method: m,
        headers,
        body: body === undefined ? undefined : JSON.stringify(body),
      })
      const text = await response.text()
      let parsed: unknown = null
      try {
        parsed = text ? JSON.parse(text) : null
      } catch {
        parsed = text
      }
      return {
        status: response.status,
        correlationHeader: response.headers.get('x-correlation-id'),
        contentType: response.headers.get('content-type'),
        body: parsed,
      }
    },
    {
      method,
      path,
      token: options.token ?? null,
      body: options.body,
      correlationId: options.correlationId,
      fallbackId: options.fallbackId ?? '',
    },
  )
}

export function tierDenialSignature(body: unknown): Record<string, unknown> {
  const record = body as Record<string, unknown>
  return {
    status: record.status,
    error: record.error,
    code: record.code,
    message: record.message,
    details: record.details ?? null,
  }
}

export function expectContractDenial(result: TierApiResult, path: string, correlationId: string): void {
  expect(result.status).toBe(403)
  expect(result.contentType ?? '').toContain('application/json')
  expect(result.correlationHeader).toBe(correlationId)
  const body = result.body as Record<string, unknown>
  expect(Object.keys(body).sort()).toEqual(TIER_DENIAL_KEYS)
  expect(body.status).toBe(403)
  expect(body.error).toBe('Forbidden')
  expect(body.code).toBe('AUTHZ_FORBIDDEN')
  expect(body.message).toBe('Access denied')
  expect(body.path).toBe(path)
  expect(body.correlationId).toBe(correlationId)
  expect(body.details ?? null).toBeNull()
  const serialized = JSON.stringify(body)
  expect(serialized).not.toContain('Restricted')
  expect(serialized).not.toContain('Church B')
  expect(serialized).not.toContain('assembly content')
}

/** Spring Page envelope for a fixed content list. */
export function springPage(content: unknown[]): Record<string, unknown> {
  return {
    data: {
      content,
      totalElements: content.length,
      totalPages: 1,
      number: 0,
      size: 20,
      first: true,
      last: true,
      empty: content.length === 0,
    },
  }
}

export interface TierAuditRow {
  targetMemberId: unknown
  [key: string]: unknown
}

/**
 * Audit-ledger read filtered by `targetMemberId` (the quickstart Scenario 5
 * query shape). Without the filter every stored row is returned.
 */
export async function fulfillTierLedger(
  route: Route,
  url: URL,
  events: TierAuditRow[],
  targetParam = 'targetMemberId',
): Promise<void> {
  const target = url.searchParams.get(targetParam)
  const content = target ? events.filter((event) => event.targetMemberId === target) : events
  await fulfillTierJson(route, { data: { content, totalElements: content.length } })
}

const TIER_PERMISSIONS = ['can_read_announcements', 'can_read_contribution', 'ANNOUNCEMENTS:READ']

export async function fulfillTierPermissions(route: Route, userId: number): Promise<void> {
  await fulfillTierJson(route, { data: { permissions: TIER_PERMISSIONS, roles: [], userId } })
}

export async function fulfillEmptyRoles(route: Route): Promise<void> {
  await fulfillTierJson(route, { data: [] })
}
