// T029 useContributionSubmit — member checkout submit plus receipt poll.
// Types, receipt mapping, and transport live in contributionSubmitState/Api;
// this file holds the hook state machine only and re-exports preserved names.
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { useCallback, useEffect, useRef, useState } from 'react';

import { postContribution, submitPathOf } from './contributionSubmitApi';
import {
  DEFAULT_MAX_POLL_ATTEMPTS,
  DEFAULT_POLL_INTERVAL_MS,
  newIdempotencyKey,
} from './contributionSubmitState';
import type {
  ContributionReceipt,
  ContributionRequest,
  ContributionSubmitInput,
  ContributionSubmitPhase,
  ContributionTransfer,
  UseContributionSubmitOptions,
  UseContributionSubmitResult,
} from './contributionSubmitState';
import { openedReceiptOf, pollReceipt, submitInputError } from './contributionSubmitPoll';

export {
  CONTRIBUTION_BANK_TRANSFER_PATH,
  CONTRIBUTION_RECEIPT_PREFIX,
  CONTRIBUTION_SUBMIT_PATH,
  receiptPathOf,
  submitPathOf,
  transferOf,
} from './contributionSubmitApi';
export { errorMessageOf, isSupportedCurrency, newIdempotencyKey, receiptOf } from './contributionSubmitState';
export type {
  ContributionChannel,
  ContributionCurrency,
  ContributionReceipt,
  ContributionStatusValue,
  ContributionSubmitInput,
  ContributionSubmitPhase,
  ContributionTransfer,
  UseContributionSubmitOptions,
  UseContributionSubmitResult,
} from './contributionSubmitState';

/**
 * Headless checkout hook: submits with an idempotency key, then polls the
 * receipt to settled. Bank transfer stores the virtual account in `transfer`.
 * No JSX; the sheet renders phase, loading, error, timedOut, offline,
 * receipt, and transfer.
 */
export function useContributionSubmit(options: UseContributionSubmitOptions): UseContributionSubmitResult {
  const client: ContributionRequest = options.client;
  const defaultChannel = options.defaultChannel ?? 'checkout';
  const pollIntervalMs = options.pollIntervalMs ?? DEFAULT_POLL_INTERVAL_MS;
  const maxPollAttempts = options.maxPollAttempts ?? DEFAULT_MAX_POLL_ATTEMPTS;
  const cancelledRef = useRef(false);
  const [phase, setPhase] = useState<ContributionSubmitPhase>('idle');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [timedOut, setTimedOut] = useState(false);
  const [offline, setOffline] = useState(false);
  const [receipt, setReceipt] = useState<ContributionReceipt | null>(null);
  const [transfer, setTransfer] = useState<ContributionTransfer | null>(null);

  useEffect(() => {
    cancelledRef.current = false;
    return () => {
      cancelledRef.current = true;
    };
  }, []);

  const reset = useCallback((): void => {
    setPhase('idle');
    setLoading(false);
    setError(null);
    setTimedOut(false);
    setOffline(false);
    setReceipt(null);
    setTransfer(null);
  }, []);

  const fail = useCallback((message: string): null => {
    setError(message);
    setPhase('error');
    setLoading(false);
    return null;
  }, []);

  const beginAttempt = useCallback((): void => {
    setPhase('submitting');
    setLoading(true);
    setError(null);
    setTimedOut(false);
    setOffline(false);
    setReceipt(null);
    setTransfer(null);
  }, []);

  const settle = useCallback((receipt: ContributionReceipt): ContributionReceipt => {
    setPhase('settled');
    setLoading(false);
    return receipt;
  }, []);

  const submit = useCallback(
    async (input: ContributionSubmitInput): Promise<ContributionReceipt | null> => {
      const invalid = submitInputError(input);
      if (invalid !== null) return fail(invalid);
      const key = input.idempotencyKey ?? newIdempotencyKey();
      const path = submitPathOf(input.channel ?? defaultChannel);
      beginAttempt();
      let posted = await postContribution(client, path, key, input);
      if (posted.kind === 'network') {
        posted = await postContribution(client, path, key, input);
      }
      if (cancelledRef.current) return null;
      if (posted.kind === 'network') {
        setOffline(true);
        return fail('Network unavailable. Check your connection and try again.');
      }
      if (posted.kind === 'denial') return fail(posted.message);
      const opened = openedReceiptOf(posted, input);
      if (posted.kind === 'transfer') setTransfer(posted.transfer);
      setReceipt(opened);
      if (opened.status === 'settled') return settle(opened);
      if (opened.status === 'failed' || opened.status === 'reversed') {
        return fail(`Payment ${opened.status}. Try again with a new attempt.`);
      }
      setPhase('pending');
      const poll = await pollReceipt(
        client,
        opened.id,
        maxPollAttempts,
        pollIntervalMs,
        () => cancelledRef.current,
        setReceipt,
      );
      if (cancelledRef.current || poll.kind === 'cancelled') return null;
      if (poll.kind === 'settled') return settle(poll.receipt);
      if (poll.kind === 'terminal') return fail(poll.message);
      setTimedOut(true);
      setOffline(poll.offline);
      return fail(
        poll.offline
          ? 'Network unavailable. Check your connection and try again.'
          : 'Confirmation timed out. Your payment may still settle.',
      );
    },
    [beginAttempt, client, defaultChannel, fail, maxPollAttempts, pollIntervalMs, settle],
  );

  return { phase, loading, error, timedOut, offline, receipt, transfer, submit, reset };
}
