// Shell tier refresh (028-platform-stabilization T009: extracted from
// App.tsx). Reads the authoritative tier after sign-in and on launch
// hydration because the keystore token tier is never trusted.

import * as SecureStore from 'expo-secure-store';
import { purgeRestrictedCache, type TierCacheStore } from '../api/tierPurge';
import { readTierSnapshot, refreshTierSession, type TierSnapshot } from '../security/tierSession';
import type { ApiClient } from '../api/client';

/**
 * ASD-STE100 shell tier refresh (020, N4): fail-closed. Network failures
 * keep the GUEST default (the server re-checks every read); a null snapshot
 * (revoked or malformed) purges restricted cache and lands on the denial
 * route. The store reuses the shell's existing encrypted SecureStore - no
 * new dependency - and the purge never throws.
 */
const shellTierCacheStore: TierCacheStore = {
  removeItem: (key: string): Promise<void> => SecureStore.deleteItemAsync(key),
};

export async function refreshShellTier(
  client: ApiClient,
  setSnapshot: (snapshot: TierSnapshot | null) => void,
  onRevoked: () => void,
): Promise<void> {
  let previous: TierSnapshot | null = null;
  try {
    previous = await readTierSnapshot();
  } catch {
    previous = null;
  }
  let snapshot: TierSnapshot | null;
  let privilegeLost = false;
  try {
    const result = await refreshTierSession(client, previous, () => {
      void purgeRestrictedCache(shellTierCacheStore).catch(() => undefined);
      onRevoked();
    });
    snapshot = result.snapshot;
    privilegeLost = result.privilegeLost;
  } catch {
    // Unreachable tier read (offline/locked store): keep the GUEST default.
    return;
  }
  setSnapshot(snapshot);
  if (snapshot === null && !privilegeLost) {
    // First read establishes access, so no previous privilege was lost -
    // a revoked snapshot still holds no access: purge and deny as well.
    void purgeRestrictedCache(shellTierCacheStore).catch(() => undefined);
    onRevoked();
  }
}
