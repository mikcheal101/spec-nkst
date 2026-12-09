// Tier refresh helper. Headless: no JSX, no React lifecycle.
// Fetches the server tier, commits it, and purges restricted caches
// when effective access narrows or is revoked.

import type { QueryClient } from '@tanstack/react-query'
import { memberTierApi, TierDenied } from '../services/memberTierApi'
import {
  rankOf,
  resetMemberTier,
  setMemberTier,
  toEffectiveTier,
  type MemberTierState,
} from './useMemberTier'

const RESTRICTED_QUERY_KEYS = [
  ['contributions'],
  ['announcements'],
] as const

// Local-storage keys holding previously fetched restricted
// announcement content. Any `tier-`-prefixed entry is tier-scoped
// and must go on the same fail-closed path.
const TIER_CONTENT_CACHE_KEYS = ['tier-content-cache'] as const

type TierSnapshot = Pick<MemberTierState, 'tier' | 'suspended' | 'revoked'>

function collectTierScopedKeys(): string[] {
  // A null key means the store shrank mid-sweep. Re-snapshot a
  // bounded number of times so one null hole cannot shelter
  // tier-scoped content. Nulls are skipped, never dereferenced.
  let scoped: string[] = []
  for (let attempt = 0; attempt < 3; attempt += 1) {
    const found: string[] = []
    const n = localStorage.length
    let sawNull = false
    for (let i = 0; i < n; i += 1) {
      const k = localStorage.key(i)
      if (k === null) {
        sawNull = true
        continue
      }
      if (k.startsWith('tier-')) found.push(k)
    }
    scoped = found
    if (!sawNull) break
  }
  return scoped
}

export function purgeTierContentCache(): void {
  try {
    if (typeof localStorage === 'undefined') return
    for (const key of TIER_CONTENT_CACHE_KEYS) localStorage.removeItem(key)
    for (const k of collectTierScopedKeys()) localStorage.removeItem(k)
  } catch {
    // Storage may be unavailable: in-memory query caches are
    // already dropped by the caller, so nothing stale remains.
  }
}

export async function refreshTierState(qc: QueryClient, before: TierSnapshot): Promise<boolean> {
  try {
    const fresh = await memberTierApi.getMyTier()
    const after = toEffectiveTier(fresh)
    setMemberTier({
      tier: fresh.tier,
      suspended: fresh.suspended,
      revoked: fresh.revoked,
      version: fresh.version,
      churchId: fresh.churchId,
    })
    const beforeEffective = toEffectiveTier(before)
    if (after !== null && beforeEffective !== null && rankOf(after) < rankOf(beforeEffective)) {
      // User scope only: drop cached restricted data so a
      // narrowed tier never keeps stale privileged content.
      for (const key of RESTRICTED_QUERY_KEYS) qc.removeQueries({ queryKey: [...key] })
    }
    if (fresh.revoked) {
      // Revocation removes all access: purge query caches and
      // the local content cache fail-closed, even on fresh load.
      for (const key of RESTRICTED_QUERY_KEYS) qc.removeQueries({ queryKey: [...key] })
      purgeTierContentCache()
    }
    return true
  } catch (err) {
    if (err instanceof TierDenied) {
      resetMemberTier()
      // Any denial revokes effective access: drop cached restricted
      // data and the local content cache fail-closed, whatever the
      // status (401, 403, ...). Network/offline errors are not
      // TierDenied and keep current behavior below: return false
      // without purging or resetting.
      for (const key of RESTRICTED_QUERY_KEYS) qc.removeQueries({ queryKey: [...key] })
      purgeTierContentCache()
    }
    return false
  }
}
