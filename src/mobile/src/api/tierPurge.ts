/**
 * Restricted-cache purge for privilege loss. Downgrade or revocation purges
 * cached restricted data at once through an injectable store (the shell
 * passes the real cache, tests pass a stub). The purge never throws; callers
 * additionally filter offline renders through `visibleAnnouncements`, which
 * applies the pure `tierGuard` check. Contracts: announcement-filter,
 * data-model section 9 (revoked loses all access including `ALL`).
 *
 * One shared src/mobile/ codebase serves iOS and Android. Strict TS.
 */

import { canViewAnnouncement, type TierAnnouncement, type TierPrincipal } from '../security/tierGuard';

/** Cache keys holding restricted tier content. General keys stay. */
export const RESTRICTED_CACHE_KEYS: readonly string[] = [
  'nkst.tier.announcements.targeted',
  'nkst.tier.announcements.communicant',
  'nkst.tier.contributions',
  // Legacy key written by older builds: still purged so an upgrade cannot
  // leave restricted sermons readable after a downgrade or revocation.
  'nkst.tier.sermons',
];

/** Minimal cache surface used by the purge (shell store or test stub). */
export interface TierCacheStore {
  removeItem(key: string): Promise<void> | void;
}

/** True iff the key holds restricted tier content subject to purge. */
export function isRestrictedCacheKey(key: string): boolean {
  return RESTRICTED_CACHE_KEYS.includes(key);
}

/**
 * Removes every restricted key from the store. Returns the count removed.
 * Never throws: a failing key counts as not removed and the purge continues,
 * so one offline or locked key cannot shield the remaining restricted keys.
 */
export async function purgeRestrictedCache(store: TierCacheStore): Promise<number> {
  let removed = 0;
  for (const key of RESTRICTED_CACHE_KEYS) {
    try {
      await store.removeItem(key);
      removed += 1;
    } catch {
      // Keep purging the remaining keys; the offline render filter below
      // still blocks any key that survives a locked-store failure.
    }
  }
  return removed;
}

/**
 * Offline render filter: keeps only announcements the principal may still
 * open after downgrade or revocation. The caller shows tier guidance when
 * the filtered list hides cached rows (spec N4, US4 acceptance scenario 2).
 */
export function visibleAnnouncements<T extends TierAnnouncement>(
  principal: TierPrincipal | null | undefined,
  items: readonly T[],
): T[] {
  return items.filter((item) => canViewAnnouncement(principal, item));
}
