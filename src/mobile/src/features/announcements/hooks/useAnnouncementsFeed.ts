// Scoped announcements feed hook (028-platform-stabilization T112). Loads
// the live feed through the feature API adapter over the shell-owned gated
// client. Scope stays server-side: pagination only, no church/tier override.
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { useCallback, useEffect, useState } from 'react';

import type { ApiClient } from '../../../api/client';
import { createAnnouncementsApi, type Announcement } from '../api/announcementsApi';

export interface AnnouncementsFeed {
  /** Server-scoped rows for this member's church and tier. */
  readonly announcements: readonly Announcement[];
  /** True while the scoped read is in flight. */
  readonly isLoading: boolean;
  /** Display-safe failure message; null when the read succeeds. */
  readonly error: string | null;
  /** Re-runs the scoped read after a failure. */
  readonly retry: () => void;
}

/**
 * Loads the scoped feed on mount and on retry. A missing client (never in
 * the shell) reads as an empty feed, never a crash. Fail-closed: a failed
 * read keeps the previous rows with an error, never stale privileged rows.
 */
export function useAnnouncementsFeed(client: Pick<ApiClient, 'request'>): AnnouncementsFeed {
  const [announcements, setAnnouncements] = useState<readonly Announcement[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [nonce, setNonce] = useState(0);
  const retry = useCallback((): void => {
    setNonce((current) => current + 1);
  }, []);

  useEffect(() => {
    let cancelled = false;
    setIsLoading(true);
    setError(null);
    void createAnnouncementsApi(client as ApiClient)
      .list()
      .then((page) => {
        if (cancelled) return;
        setAnnouncements(page.items);
        setIsLoading(false);
      })
      .catch(() => {
        if (cancelled) return;
        setIsLoading(false);
        setError('Announcements are unavailable.');
      });
    return () => {
      cancelled = true;
    };
  }, [client, nonce]);

  return { announcements, isLoading, error, retry };
}
