import { auditApi } from '../../../services/api'
import type { AuditEventRow } from '../types'

export interface AuditEventsQuery {
  page?: number
  size?: number
  action?: string
  actor?: string
}

export interface AuditEventsPage {
  rows: AuditEventRow[]
  total: number
  page: number
  size: number
  error: string | null
}

// The hook's display page is one-based; listEvents converts it to the server's
// zero-based Spring page.
const DEFAULT_PAGE = 1
const DEFAULT_SIZE = 20

/** First finite number alias; NaN/Infinity never win over a later valid value. */
function firstFinite(...values: unknown[]): number | null {
  for (const value of values) {
    if (typeof value === 'number' && Number.isFinite(value)) return value
  }
  return null
}

/** First non-blank string alias; a numeric/Date alias never shadows a later string. */
function firstString(...values: unknown[]): string | null {
  for (const value of values) {
    if (typeof value === 'string' && value.trim() !== '') return value
  }
  return null
}

/** First usable id-like value: a non-blank string or a finite number. */
function firstScalar(...values: unknown[]): string | number | null {
  for (const value of values) {
    if (typeof value === 'string' && value.trim() !== '') return value
    if (typeof value === 'number' && Number.isFinite(value)) return value
  }
  return null
}

/**
 * The auth AuditLog serializes camelCase (`occurredAt`, `actorUserId`,
 * `resourceType`, ...) with no snake_case naming strategy; the legacy ledger
 * shape used snake_case keys (`event_id`, `occurred_at`, `actor_id`, ...).
 * Accept both so a payload from either source is never silently blank, and
 * keep unknown fields out of the row. An alias that holds a non-string (a
 * number, a Date) is skipped instead of shadowing a later valid one.
 */
function toAuditRow(raw: unknown, index: number): AuditEventRow {
  const r = (raw ?? {}) as Record<string, unknown>
  const row: AuditEventRow = {}
  // Rows without a server id still need a unique React key.
  row.id = firstScalar(r.event_id, r.id) ?? `audit-row-${index}`
  const occurredAt = firstString(r.occurred_at, r.occurredAt)
  if (occurredAt !== null) row.occurredAt = occurredAt
  const actorId = firstScalar(r.actor_id, r.actorUserId)
  if (actorId !== null) row.actorUserId = actorId
  const actorUsername = firstString(r.actor_username, r.actorUsername)
  if (actorUsername !== null) row.actorUsername = actorUsername
  const action = firstString(r.action, r.event_type)
  if (action !== null) row.action = action
  const resourceType = firstString(r.target_type, r.resource_type, r.resourceType)
  if (resourceType !== null) row.resourceType = resourceType
  const resourceId = firstScalar(r.target_id, r.resource_id, r.resourceId)
  if (resourceId !== null) row.resourceId = String(resourceId)
  const outcome = firstString(r.outcome)
  if (outcome !== null) row.outcome = outcome
  return row
}

/**
 * Normalizes every audit envelope into rows. The auth read returns a Spring
 * page (`{ content, totalElements, totalPages, number, size }`); the legacy
 * ledger alias returned `{ events, total, page, size }` or a bare array.
 * Unknown shapes yield zero rows instead of throwing.
 */
export function toAuditRows(payload: unknown): AuditEventRow[] {
  const record = (payload && typeof payload === 'object' && !Array.isArray(payload))
    ? payload as Record<string, unknown>
    : null
  const events = Array.isArray(payload) ? payload : (record?.events ?? record?.content)
  return Array.isArray(events) ? events.map(toAuditRow) : []
}

function envelopeNumber(payload: unknown, keys: readonly string[], fallback: number): number {
  if (!payload || typeof payload !== 'object') return fallback
  const record = payload as Record<string, unknown>
  return firstFinite(...keys.map((key) => record[key])) ?? fallback
}

/**
 * Portal audit read through the gateway (`GET /api/v1/audit-logs`, auth-owned).
 * Paging and action/actor filters are server-side request params. The hook's
 * page is one-based; the Spring envelope's `number` is zero-based and is
 * converted back to the display page here.
 */
export async function fetchAuditEvents(query: AuditEventsQuery = {}): Promise<AuditEventsPage> {
  const page = query.page ?? DEFAULT_PAGE
  const size = query.size ?? DEFAULT_SIZE
  const params: { page: number; size: number; action?: string; actor?: string } = { page, size }
  if (query.action) params.action = query.action
  if (query.actor) params.actor = query.actor
  const res = await auditApi.listEvents(params)
  if (res.error) return { rows: [], total: 0, page, size, error: res.error }
  const rows = toAuditRows(res.data)
  // The ledger envelope was `{ total, page }`; the auth Spring page is
  // `{ totalElements, number }` with a zero-based number.
  return {
    rows,
    total: envelopeNumber(res.data, ['total', 'totalElements'], rows.length),
    page: envelopeNumber(res.data, ['page'], envelopeNumber(res.data, ['number'], page - 1) + 1),
    size: envelopeNumber(res.data, ['size'], size),
    error: null,
  }
}
