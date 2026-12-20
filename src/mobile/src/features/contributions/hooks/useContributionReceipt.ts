// Receipt state for the detail sheet: fetch one settled receipt by id, expose
// loading/error, and clear on close. Late responses after unmount are dropped.
// Strict TS: no `any`.

import { useCallback, useRef, useState } from 'react';

import { getReceipt, outcomeMessageOf } from '../api/contributionsApi';
import type { ContributionTransport } from '../api/contributionsApi';
import type { Receipt } from '../api/contributionTypes';
import { useMountedRef } from './useMountedRef';

export interface UseContributionReceiptResult {
  readonly receipt: Receipt | null;
  readonly loading: boolean;
  readonly error: string | null;
  readonly open: (id: string) => Promise<void>;
  readonly close: () => void;
}

interface ReceiptState {
  readonly receipt: Receipt | null;
  readonly loading: boolean;
  readonly error: string | null;
}

const CLOSED: ReceiptState = { receipt: null, loading: false, error: null };

/** Fetches the receipt of one contribution; a non-settled id answers 409. */
export function useContributionReceipt(
  client: ContributionTransport,
): UseContributionReceiptResult {
  const [state, setState] = useState<ReceiptState>(CLOSED);
  const mounted = useMountedRef();
  const latestOpen = useRef(0);

  const open = useCallback(
    async (id: string): Promise<void> => {
      latestOpen.current += 1;
      const requestId = latestOpen.current;
      setState({ receipt: null, loading: true, error: null });
      const outcome = await getReceipt(client, id);
      if (!mounted.current || requestId !== latestOpen.current) return;
      if (outcome.kind === 'ok') {
        setState({ receipt: outcome.data, loading: false, error: null });
        return;
      }
      setState({ receipt: null, loading: false, error: outcomeMessageOf(outcome) });
    },
    [client, mounted],
  );

  const close = useCallback((): void => {
    latestOpen.current += 1;
    setState(CLOSED);
  }, []);

  return { ...state, open, close };
}
