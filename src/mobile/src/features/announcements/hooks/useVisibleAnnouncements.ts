// Offline guest-feed filter (028-platform-stabilization T112): keeps only
// announcements the principal may still open after a downgrade or
// revocation. Views call this hook instead of the shared purge adapter so
// the one-way layer flow (views -> hooks -> api) holds.
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { useMemo } from 'react';

import { visibleAnnouncements } from '../../../api/tierPurge';
import type { TierAnnouncement, TierPrincipal } from '../../../security/tierGuard';

/**
 * Returns the offline-filtered rows when `offline` with a guard, otherwise
 * the rows unchanged. Generic over the row type so the legacy guest feed
 * keeps its own row shape.
 */
export function useVisibleAnnouncements<T extends TierAnnouncement>(
  principal: TierPrincipal | null | undefined,
  announcements: readonly T[],
  offline: boolean,
  guarded: boolean,
): readonly T[] {
  return useMemo(() => {
    if (!offline || !guarded) return announcements;
    return visibleAnnouncements(principal, announcements);
  }, [principal, announcements, offline, guarded]);
}
