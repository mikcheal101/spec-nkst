// Shell verification-status loader (028-platform-stabilization US1): once a
// session exists, read the signed-in member's verification status from
// api-service and store the mapped value in the shell. Fail closed: any error
// or malformed payload stores null, so restricted content stays locked.
// Tokens stay inside the client; nothing is logged.

import { useEffect } from 'react';

import type { ApiClient } from '../api/client';
import type { VerificationGateStatus } from '../hooks/useVerificationStatus';
import { toVerificationGateStatus } from './sessionMappings';
import { useLatestRef } from './useShellClients';

/** Member-scoped verification-status route (api-service). */
export const VERIFICATION_STATUS_PATH = '/api/v1/members/me/verification/status';

/**
 * Loads the member verification status when `enabled` (a session exists).
 * The callback receives a known status string or null; it never receives an
 * unknown value.
 */
export function useMemberVerificationStatus(
  apiClient: ApiClient,
  enabled: boolean,
  onStatus: (status: VerificationGateStatus) => void,
): void {
  const onStatusRef = useLatestRef(onStatus);
  useEffect(() => {
    if (!enabled) return undefined;
    let cancelled = false;
    void apiClient
      .request<unknown>(VERIFICATION_STATUS_PATH)
      .then((payload) => {
        if (!cancelled) onStatusRef.current(toVerificationGateStatus(payload));
      })
      .catch(() => {
        if (!cancelled) onStatusRef.current(null);
      });
    return () => {
      cancelled = true;
    };
  }, [apiClient, enabled, onStatusRef]);
}
