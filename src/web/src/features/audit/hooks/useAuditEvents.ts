import { useCallback, useEffect, useState } from 'react'
import { fetchAuditEvents } from '../api/auditLedgerApi'
import type { AuditEventRow } from '../types'

export interface AuditEventsState {
  events: AuditEventRow[]
  loading: boolean
  error: string | null
  reload: () => void
}

export interface AuditEventFilter {
  action: string
  actor: string
}

/** Client-side filter over ledger rows; the canonical read takes no params. */
export function filterAuditEvents(events: AuditEventRow[], filter: AuditEventFilter): AuditEventRow[] {
  const action = filter.action.trim().toLowerCase()
  const actor = filter.actor.trim().toLowerCase()
  return events.filter((row) => {
    if (action && !(row.action ?? '').toLowerCase().includes(action)) return false
    const who = String(row.actorUsername ?? row.actorUserId ?? '').toLowerCase()
    if (actor && !who.includes(actor)) return false
    return true
  })
}

/**
 * Headless ledger read for the Settings audit tab. Fetches once on mount;
 * `reload` re-reads the canonical endpoint. Filtering stays in the view.
 */
export function useAuditEvents(enabled: boolean): AuditEventsState {
  const [events, setEvents] = useState<AuditEventRow[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const reload = useCallback(async () => {
    if (!enabled) return
    setLoading(true)
    setError(null)
    const res = await fetchAuditEvents()
    setEvents(res.rows)
    setError(res.error)
    setLoading(false)
  }, [enabled])

  useEffect(() => {
    void reload()
  }, [reload])

  return { events, loading, error, reload }
}
