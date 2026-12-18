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

// The ledger's pages are one-based: page 0 is a validation error.
const DEFAULT_PAGE = 1
const DEFAULT_SIZE = 20

/** One scalar ledger event, whatever the transport called it. */
function scalar(value: unknown): string | number | null {
  return typeof value === 'string' || typeof value === 'number' ? value : null
}

/**
 * The ledger serves snake_case (`event_id`, `occurred_at`, `actor_id`, ...);
 * the table renders camelCase. Accept both so the real payload is never
 * silently blank, and keep unknown fields out of the row.
 */
function toAuditRow(raw: unknown): AuditEventRow {
  const r = (raw ?? {}) as Record<string, unknown>
  const row: AuditEventRow = {}
  const id = scalar(r.event_id ?? r.id)
  if (id !== null) row.id = id
  if (typeof (r.occurred_at ?? r.occurredAt) === 'string') {
    row.occurredAt = (r.occurred_at ?? r.occurredAt) as string
  }
  const actor = scalar(r.actor_id ?? r.actorUserId)
  if (actor !== null) row.actorUserId = actor
  if (typeof (r.actor_username ?? r.actorUsername) === 'string') {
    row.actorUsername = (r.actor_username ?? r.actorUsername) as string
  }
  if (typeof (r.action ?? r.event_type) === 'string') {
    row.action = (r.action ?? r.event_type) as string
  }
  if (typeof (r.target_type ?? r.resource_type ?? r.resourceType) === 'string') {
    row.resourceType = (r.target_type ?? r.resource_type ?? r.resourceType) as string
  }
  const resourceId = scalar(r.target_id ?? r.resource_id ?? r.resourceId)
  if (resourceId !== null) row.resourceId = String(resourceId)
  if (typeof r.outcome === 'string') row.outcome = r.outcome
  return row
}

/**
 * Normalizes every ledger envelope into rows. The canonical read returns
 * `{ events, total, page, size }`; the legacy alias returns a Spring page or
 * a bare array. Unknown shapes yield zero rows instead of throwing.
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
  for (const key of keys) {
    const value = record[key]
    if (typeof value === 'number' && Number.isFinite(value)) return value
  }
  return fallback
}

/**
 * Canonical portal audit read through the gateway (`GET /api/v1/audit`).
 * Paging and action/actor filters are server-side request params; the
 * `{ events, total, page, size }` envelope is preserved for the pager.
 */
export async function fetchAuditEvents(query: AuditEventsQuery = {}): Promise<AuditEventsPage> {
  const page = query.page ?? DEFAULT_PAGE
  const size = query.size ?? DEFAULT_SIZE
  const params: { page: number; size: number; action?: string; actor_id?: string } = { page, size }
  if (query.action) params.action = query.action
  if (query.actor) params.actor_id = query.actor
  const res = await auditApi.listEvents(params)
  if (res.error) return { rows: [], total: 0, page, size, error: res.error }
  const rows = toAuditRows(res.data)
  // The ledger envelope is `{ total, page }`; the auth Spring page is
  // `{ totalElements, number }` with a zero-based number.
  return {
    rows,
    total: envelopeNumber(res.data, ['total', 'totalElements'], rows.length),
    page: envelopeNumber(res.data, ['page'], envelopeNumber(res.data, ['number'], page - 1) + 1),
    size: envelopeNumber(res.data, ['size'], size),
    error: null,
  }
}
