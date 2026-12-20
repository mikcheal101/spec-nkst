import { useCallback, useEffect, useRef, useState } from 'react'
import { fetchAuditEvents } from '../api/auditLedgerApi'
import type { AuditEventRow } from '../types'

export interface AuditEventsState {
  events: AuditEventRow[]
  total: number
  page: number
  size: number
  loading: boolean
  error: string | null
  reload: () => void
  goPage: (page: number) => void
}

export interface AuditEventFilter {
  action: string
  actor: string
}

/**
 * Headless ledger read for the Settings audit tab. Paging and filtering are
 * server-side: the action/actor filters are request params, never a client
 * filter over one page. Stale responses are dropped by request sequence.
 */
export function useAuditEvents(enabled: boolean, filter: AuditEventFilter): AuditEventsState {
  const [events, setEvents] = useState<AuditEventRow[]>([])
  const [total, setTotal] = useState(0)
  // The hook exposes one-based display pages; the server's Spring page is
  // zero-based and listEvents converts between them.
  const [page, setPage] = useState(1)
  const size = 20
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const requestSeq = useRef(0)

  const reload = useCallback(async () => {
    if (!enabled) return
    const seq = ++requestSeq.current
    setLoading(true)
    setError(null)
    const res = await fetchAuditEvents({ page, size, action: filter.action, actor: filter.actor })
    if (seq !== requestSeq.current) return
    setEvents(res.rows)
    setTotal(res.total)
    setError(res.error)
    setLoading(false)
  }, [enabled, page, size, filter.action, filter.actor])

  useEffect(() => {
    void reload()
  }, [reload])

  const goPage = useCallback((next: number) => setPage(Math.max(1, next)), [])

  return { events, total, page, size, loading, error, reload, goPage }
}
