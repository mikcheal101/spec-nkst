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

/**
 * Normalizes every ledger envelope into rows. The canonical read returns
 * `{ events, total, page, size }`; the legacy alias returns a Spring page or
 * a bare array. Unknown shapes yield zero rows instead of throwing.
 */
export function toAuditRows(payload: unknown): AuditEventRow[] {
  if (Array.isArray(payload)) return payload as AuditEventRow[]
  if (!payload || typeof payload !== 'object') return []
  const record = payload as Record<string, unknown>
  const events = record.events ?? record.content
  return Array.isArray(events) ? (events as AuditEventRow[]) : []
}

function envelopeNumber(payload: unknown, key: string, fallback: number): number {
  if (!payload || typeof payload !== 'object') return fallback
  const value = (payload as Record<string, unknown>)[key]
  return typeof value === 'number' && Number.isFinite(value) ? value : fallback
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
  return {
    rows,
    total: envelopeNumber(res.data, 'total', rows.length),
    page: envelopeNumber(res.data, 'page', page),
    size: envelopeNumber(res.data, 'size', size),
    error: null,
  }
}
