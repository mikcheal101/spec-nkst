// Stored-session transport resolution for the T133 profile container: an
// injected gated client wins; otherwise one client is built from the stored
// member session (or none, fail closed). Tokens stay inside the client.

import { useEffect, useRef, useState } from 'react';

import type { ProfileRequest } from '../api/profileApi';
import { storedProfileClient } from './profileContainerModel';

export function useProfileClient(
  injected: ProfileRequest | undefined,
  enabled: boolean,
): ProfileRequest | null {
  const [client, setClient] = useState<ProfileRequest | null>(injected ?? null);
  const injectedRef = useRef(injected);
  injectedRef.current = injected;
  const injectedRequest = injected?.request;
  useEffect(() => {
    if (!enabled) {
      setClient(null);
      return undefined;
    }
    const current = injectedRef.current;
    if (current !== undefined) {
      setClient(current);
      return undefined;
    }
    let cancelled = false;
    void storedProfileClient().then((resolved) => {
      if (!cancelled) setClient(resolved);
    });
    return () => {
      cancelled = true;
    };
  }, [enabled, injectedRequest]);
  return client;
}
