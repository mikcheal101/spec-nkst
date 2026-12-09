// Session-refresh lifecycle.
// Re-checks the current tier from authoritative server-side data and
// pushes state into the `useMemberTier` container. Cache handling
// lives in `tierSessionRefresh`; this hook only tracks mount state.

import { useCallback, useEffect, useRef, useState } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { refreshTierState } from './tierSessionRefresh'
import { useMemberTier, type MemberTierView } from './useMemberTier'

export interface TierSession {
  state: MemberTierView
  refreshing: boolean
  refresh: () => Promise<boolean>
}

export function useTierSession(): TierSession {
  const state = useMemberTier()
  const qc = useQueryClient()
  const [refreshing, setRefreshing] = useState(false)
  const mounted = useRef(true)

  useEffect(() => {
    mounted.current = true
    return () => { mounted.current = false }
  }, [])

  const refresh = useCallback(async (): Promise<boolean> => {
    const before = { tier: state.tier, suspended: state.suspended, revoked: state.revoked }
    if (mounted.current) setRefreshing(true)
    try {
      return await refreshTierState(qc, before)
    } finally {
      if (mounted.current) setRefreshing(false)
    }
  }, [qc, state.revoked, state.suspended, state.tier])

  useEffect(() => {
    void refresh()
    // Refresh once per mount only. Manual calls use `refresh`.
  }, [])

  return { state, refreshing, refresh }
}
