// T029 useContributionSubmit — member checkout submit plus receipt poll.
// Types, receipt mapping, and transport live in contributionSubmitState/Api;
// this file holds the hook state machine only and re-exports preserved names.
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { useCallback, useEffect, useRef, useState } from 'react';

import { createGlobalFetcher } from '../api/client';
import { getApiBaseUrl } from '../api/config';
import { delay, postContribution, readReceipt, submitPathOf } from './contributionSubmitApi';
import {
  DEFAULT_MAX_POLL_ATTEMPTS,
  DEFAULT_POLL_INTERVAL_MS,
  isSupportedCurrency,
  newIdempotencyKey,
} from './contributionSubmitState';
import type {
  ContributionReceipt,
  ContributionSubmitInput,
  ContributionSubmitPhase,
  ContributionTransfer,
  UseContributionSubmitOptions,
  UseContributionSubmitResult,
} from './contributionSubmitState';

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
export function useContributionSubmit(options: UseContributionSubmitOptions = {}): UseContributionSubmitResult {
  const baseUrl = options.baseUrl ?? getApiBaseUrl();
  const fetcher = options.fetcher ?? createGlobalFetcher();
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

  const submit = useCallback(
    async (input: ContributionSubmitInput): Promise<ContributionReceipt | null> => {
      if (!isSupportedCurrency(input.currency)) {
        setError(`Unsupported currency ${input.currency}. Use NGN or USD.`);
        setPhase('error');
        return null;
      }
      if (!Number.isInteger(input.amountMinor) || input.amountMinor <= 0) {
        setError('Enter a positive amount.');
        setPhase('error');
        return null;
      }
      if (input.categoryId.length === 0) {
        setError('Choose a category.');
        setPhase('error');
        return null;
      }
      const key = input.idempotencyKey ?? newIdempotencyKey();
      const path = submitPathOf(input.channel ?? defaultChannel);
      setPhase('submitting');
      setLoading(true);
      setError(null);
      setTimedOut(false);
      setOffline(false);
      setReceipt(null);
      setTransfer(null);

      let posted = await postContribution(fetcher, baseUrl, path, key, input);
      if (posted.kind === 'network') {
        posted = await postContribution(fetcher, baseUrl, path, key, input);
      }
      if (cancelledRef.current) return null;
      if (posted.kind === 'network') {
        setOffline(true);
        setError('Network unavailable. Check your connection and try again.');
        setPhase('error');
        setLoading(false);
        return null;
      }
      if (posted.kind === 'denial') {
        setError(posted.message);
        setPhase('error');
        setLoading(false);
        return null;
      }
      const opened: ContributionReceipt =
        posted.kind === 'transfer'
          ? {
              id: posted.transfer.contributionId,
              churchId: input.churchId ?? null,
              categoryId: input.categoryId,
              amountMinor: posted.transfer.amountMinor,
              currency: posted.transfer.currency,
              status: 'pending',
              gatewayReference: posted.transfer.reference,
            }
          : posted.receipt;
      if (posted.kind === 'transfer') setTransfer(posted.transfer);
      setReceipt(opened);
      if (opened.status === 'settled') {
        setPhase('settled');
        setLoading(false);
        return opened;
      }
      if (opened.status === 'failed' || opened.status === 'reversed') {
        setError(`Payment ${opened.status}. Try again with a new attempt.`);
        setPhase('error');
        setLoading(false);
        return null;
      }
      setPhase('pending');
      let lastMessage: string | null = null;
      let sawNetwork = false;
      for (let attempt = 0; attempt < maxPollAttempts; attempt += 1) {
        await delay(pollIntervalMs);
        if (cancelledRef.current) return null;
        const read = await readReceipt(fetcher, baseUrl, opened.id);
        if (cancelledRef.current) return null;
        if (read.kind === 'network') {
          sawNetwork = true;
          lastMessage = 'Network unavailable. Check your connection and try again.';
          continue;
        }
        if (read.kind === 'denial') {
          lastMessage = read.message;
          continue;
        }
        if (read.kind === 'transfer') {
          continue;
        }
        setReceipt(read.receipt);
        if (read.receipt.status === 'settled') {
          setPhase('settled');
          setLoading(false);
          return read.receipt;
        }
        if (read.receipt.status === 'failed' || read.receipt.status === 'reversed') {
          setError(`Payment ${read.receipt.status}. Try again with a new attempt.`);
          setPhase('error');
          setLoading(false);
          return null;
        }
      }
      setTimedOut(true);
      setOffline(sawNetwork);
      setError(lastMessage ?? 'Confirmation timed out. Your payment may still settle.');
      setPhase('error');
      setLoading(false);
      return null;
    },
    [baseUrl, defaultChannel, fetcher, maxPollAttempts, pollIntervalMs],
  );

  const reset = useCallback((): void => {
    setPhase('idle');
    setLoading(false);
    setError(null);
    setTimedOut(false);
    setOffline(false);
    setReceipt(null);
    setTransfer(null);
  }, []);

  return { phase, loading, error, timedOut, offline, receipt, transfer, submit, reset };
}
