// P2 draft resume on mount (028-platform-stabilization T009: split out of
// OnboardingScreen.tsx so every function stays under 35 lines).
// Refs only, mount-once: the gated transport is stable for the screen.

import { useEffect } from 'react';
import { ROTATION_ROUTE } from '../../../api/client';
import {
  DRAFT_PATH,
  ROTATION_REQUIRED_MESSAGE,
  forwardGateDenial,
  persistSessionIfPresent,
  type GateDenialHooks,
  type OnboardingRequest,
} from '../api/model';
import { extractDraft } from '../validation/draftReading';

interface ResumeArgs extends GateDenialHooks {
  clientRef: { current: OnboardingRequest };
  applyDraft: (draft: Record<string, unknown>) => void;
  setLoading: (loading: boolean) => void;
  setError: (error: string | null) => void;
}

export function useDraftResume(args: ResumeArgs): void {
  const { clientRef, applyDraft, setLoading, setError } = args;
  const { onSessionExpiredRef, onRotationRequiredRef } = args;
  useEffect(() => {
    let cancelled = false;
    void resumeDraft(clientRef.current, {
      isCancelled: () => cancelled,
      applyDraft,
      setError,
      onSessionExpiredRef,
      onRotationRequiredRef,
    }).finally(() => {
      if (!cancelled) setLoading(false);
    });
    return () => {
      cancelled = true;
    };
  }, [clientRef, applyDraft, setError, setLoading, onSessionExpiredRef, onRotationRequiredRef]);
}

interface ResumeRunArgs extends GateDenialHooks {
  isCancelled: () => boolean;
  applyDraft: (draft: Record<string, unknown>) => void;
  setError: (error: string | null) => void;
}

async function resumeDraft(gated: OnboardingRequest, args: ResumeRunArgs): Promise<void> {
  try {
    const body: unknown = await gated.request<unknown>(DRAFT_PATH, { method: 'GET' });
    if (args.isCancelled()) return;
    if (body === undefined) {
      // Client-side rotation redirect: no network call, no draft. Forward to
      // the prop as well (T144): an injected client's own callback may be a no-op.
      args.onRotationRequiredRef.current?.(ROTATION_ROUTE);
      args.setError(ROTATION_REQUIRED_MESSAGE);
      return;
    }
    await persistSessionIfPresent(body);
    const draft = extractDraft(body);
    if (draft !== null) args.applyDraft(draft);
  } catch (error: unknown) {
    if (args.isCancelled()) return;
    // T144: forward authoritative gate denials even when the (possibly
    // injected) client's own callbacks are no-ops.
    forwardGateDenial(error, args);
    args.setError('Could not load your draft. Check your connection and reopen this screen.');
  }
}
