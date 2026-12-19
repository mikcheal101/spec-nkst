// T029 useContributionSubmit - member checkout submit plus receipt poll.
// Types, receipt mapping, and transport live in contributionSubmitState/Api;
// the flow body lives in contributionSubmitFlow; this file holds the hook
// wiring only and re-exports preserved names.
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { useCallback, useEffect, useRef, useState } from 'react';

import { runKeyedSubmitFlow } from './contributionSubmitFlow';
import type { KeyedAttempt, SubmitDefaults, SubmitFlowActions } from './contributionSubmitFlow';
import {
  DEFAULT_MAX_POLL_ATTEMPTS,
  DEFAULT_POLL_INTERVAL_MS,
} from '../api/contributionSubmitState';
import type {
  ContributionReceipt,
  ContributionSubmitInput,
  ContributionSubmitPhase,
  ContributionTransfer,
  UseContributionSubmitOptions,
  UseContributionSubmitResult,
} from '../api/contributionSubmitState';

export type {
  ContributionChannel,
  ContributionCurrency,
  UseContributionSubmitOptions,
  UseContributionSubmitResult,
} from '../api/contributionSubmitState';

interface SubmitFlags {
  phase: ContributionSubmitPhase;
  setPhase: (phase: ContributionSubmitPhase) => void;
  loading: boolean;
  setLoading: (loading: boolean) => void;
  error: string | null;
  setError: (error: string | null) => void;
  timedOut: boolean;
  setTimedOut: (timedOut: boolean) => void;
  offline: boolean;
  setOffline: (offline: boolean) => void;
  receipt: ContributionReceipt | null;
  setReceipt: (receipt: ContributionReceipt | null) => void;
  transfer: ContributionTransfer | null;
  setTransfer: (transfer: ContributionTransfer | null) => void;
}

function useSubmitFlags(): SubmitFlags {
  const [phase, setPhase] = useState<ContributionSubmitPhase>('idle');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [timedOut, setTimedOut] = useState(false);
  const [offline, setOffline] = useState(false);
  const [receipt, setReceipt] = useState<ContributionReceipt | null>(null);
  const [transfer, setTransfer] = useState<ContributionTransfer | null>(null);
  return {
    phase, setPhase, loading, setLoading, error, setError,
    timedOut, setTimedOut, offline, setOffline, receipt, setReceipt,
    transfer, setTransfer,
  };
}

interface SubmitActions {
  reset: () => void;
  fail: (message: string) => null;
  beginAttempt: () => void;
  settle: (receipt: ContributionReceipt) => ContributionReceipt;
}

function useSubmitActions(flags: SubmitFlags): SubmitActions {
  const {
    setPhase, setLoading, setError, setTimedOut, setOffline, setReceipt, setTransfer,
  } = flags;
  const reset = useCallback((): void => {
    setPhase('idle');
    setLoading(false);
    setError(null);
    setTimedOut(false);
    setOffline(false);
    setReceipt(null);
    setTransfer(null);
  }, [setPhase, setLoading, setError, setTimedOut, setOffline, setReceipt, setTransfer]);
  const fail = useCallback((message: string): null => {
    setError(message);
    setPhase('error');
    setLoading(false);
    return null;
  }, [setError, setPhase, setLoading]);
  const beginAttempt = useCallback((): void => {
    setPhase('submitting');
    setLoading(true);
    setError(null);
    setTimedOut(false);
    setOffline(false);
    setReceipt(null);
    setTransfer(null);
  }, [setPhase, setLoading, setError, setTimedOut, setOffline, setReceipt, setTransfer]);
  const settle = useCallback((receipt: ContributionReceipt): ContributionReceipt => {
    setPhase('settled');
    setLoading(false);
    return receipt;
  }, [setPhase, setLoading]);
  return { reset, fail, beginAttempt, settle };
}

/** Marks the mounted attempt cancelled on unmount so late polls stop. */
function useCancelledRef() {
  const cancelledRef = useRef(false);
  useEffect(() => {
    cancelledRef.current = false;
    return () => {
      cancelledRef.current = true;
    };
  }, []);
  return cancelledRef;
}

/** Binds the flow actions to the hook setters and the unmount flag. */
function flowActionsOf(
  flags: SubmitFlags,
  cancelledRef: { current: boolean },
  actions: Pick<SubmitActions, 'fail' | 'beginAttempt' | 'settle'>,
): SubmitFlowActions {
  return {
    fail: actions.fail,
    beginAttempt: actions.beginAttempt,
    settle: actions.settle,
    isCancelled: () => cancelledRef.current,
    setOffline: flags.setOffline,
    setReceipt: flags.setReceipt,
    setTransfer: flags.setTransfer,
    setPhase: flags.setPhase,
    setTimedOut: flags.setTimedOut,
  };
}

function resultOf(
  flags: SubmitFlags,
  submit: (input: ContributionSubmitInput) => Promise<ContributionReceipt | null>,
  reset: () => void,
): UseContributionSubmitResult {
  return {
    phase: flags.phase,
    loading: flags.loading,
    error: flags.error,
    timedOut: flags.timedOut,
    offline: flags.offline,
    receipt: flags.receipt,
    transfer: flags.transfer,
    submit,
    reset,
  };
}

/**
 * Headless checkout hook: submits with an idempotency key, then polls the
 * receipt to settled. Bank transfer stores the virtual account in `transfer`.
 * No JSX; the sheet renders phase, loading, error, timedOut, offline,
 * receipt, and transfer.
 */
export function useContributionSubmit(options: UseContributionSubmitOptions): UseContributionSubmitResult {
  const { client } = options;
  const defaultChannel = options.defaultChannel ?? 'checkout';
  const pollIntervalMs = options.pollIntervalMs ?? DEFAULT_POLL_INTERVAL_MS;
  const maxPollAttempts = options.maxPollAttempts ?? DEFAULT_MAX_POLL_ATTEMPTS;
  const cancelledRef = useCancelledRef();
  const inFlightRef = useRef(false);
  const attemptKeyRef = useRef<KeyedAttempt | null>(null);
  const flags = useSubmitFlags();
  const { reset, fail, beginAttempt, settle } = useSubmitActions(flags);
  const flowActions = flowActionsOf(flags, cancelledRef, { fail, beginAttempt, settle });

  const submit = useCallback(
    async (input: ContributionSubmitInput): Promise<ContributionReceipt | null> => {
      if (inFlightRef.current) return null;
      inFlightRef.current = true;
      try {
        const defaults: SubmitDefaults = { channel: defaultChannel, pollIntervalMs, maxPollAttempts };
        return await runKeyedSubmitFlow(client, input, defaults, flowActions, attemptKeyRef);
      } finally {
        inFlightRef.current = false;
      }
    },
    [client, defaultChannel, flowActions, maxPollAttempts, pollIntervalMs],
  );

  return resultOf(flags, submit, reset);
}
