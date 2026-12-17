import { auditApi } from '../../../services/api'
import type { AuditEventRow } from '../types'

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

/** Canonical portal audit read through the gateway (`GET /api/v1/audit`). */
export async function fetchAuditEvents(): Promise<{ rows: AuditEventRow[]; error: string | null }> {
  const res = await auditApi.listEvents()
  if (res.error) return { rows: [], error: res.error }
  return { rows: toAuditRows(res.data), error: null }
}
