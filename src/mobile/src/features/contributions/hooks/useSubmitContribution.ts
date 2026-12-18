// Submit hook for member contributions (T048). Double-tap protection lives in
// a ref, not in state: the second synchronous tap sees the in-flight flag
// before React can re-render. One idempotency key is held per payload: a
// denial or transport loss keeps it for retry of the same draft, a changed
// draft or a settlement rotates it. Strict TS: no `any`.

import { useCallback, useRef, useState } from 'react';

import { createContribution, newIdempotencyKey, outcomeMessageOf } from '../api/contributionsApi';
import type { ContributionTransport } from '../api/contributionsApi';
import type { Contribution, ContributionDraftInput } from '../api/contributionTypes';
import { useMountedRef } from './useMountedRef';

type SubmitPhase = 'idle' | 'submitting' | 'settled' | 'error';

export interface UseSubmitContributionOptions {
  readonly client: ContributionTransport;
  /** Key factory; tests inject a deterministic one. */
  readonly createKey?: () => string;
}

export interface UseSubmitContributionResult {
  readonly phase: SubmitPhase;
  readonly submitting: boolean;
  readonly error: string | null;
  readonly contribution: Contribution | null;
  /** Resolves the contribution, or null when denied or already in flight. */
  readonly submit: (input: ContributionDraftInput) => Promise<Contribution | null>;
  readonly reset: () => void;
}

interface SubmitState {
  readonly phase: SubmitPhase;
  readonly error: string | null;
  readonly contribution: Contribution | null;
}

/** One held key plus the payload it was minted for. */
interface KeyedAttempt {
  readonly key: string;
  readonly fingerprint: string;
}

interface SubmitContext {
  readonly client: ContributionTransport;
  readonly createKey: () => string;
  readonly keyRef: { current: KeyedAttempt | null };
  readonly mounted: { readonly current: boolean };
  readonly publish: (state: SubmitState) => void;
}

const IDLE: SubmitState = { phase: 'idle', error: null, contribution: null };

/** Stable identity of one draft: a changed payload must not replay the key. */
function fingerprintOf(input: ContributionDraftInput): string {
  return JSON.stringify([input.categoryId, input.amountMinor, input.currency, input.channel]);
}

/** Reuses the held key only for the same payload; the caller clears on success. */
function attemptKeyOf(
  input: ContributionDraftInput,
  createKey: () => string,
  keyRef: { current: KeyedAttempt | null },
): string {
  const fingerprint = fingerprintOf(input);
  const held = keyRef.current;
  if (held !== null && held.fingerprint === fingerprint) return held.key;
  const key = createKey();
  keyRef.current = { key, fingerprint };
  return key;
}

/** One guarded attempt: stable key, one POST, and the mapped result. */
async function runSubmit(
  input: ContributionDraftInput,
  context: SubmitContext,
): Promise<Contribution | null> {
  const { client, createKey, keyRef, mounted, publish } = context;
  const key = attemptKeyOf(input, createKey, keyRef);
  publish({ phase: 'submitting', error: null, contribution: null });
  const outcome = await createContribution(client, { ...input, idempotencyKey: key });
  if (!mounted.current) return null;
  if (outcome.kind !== 'ok') {
    publish({ phase: 'error', error: outcomeMessageOf(outcome), contribution: null });
    return null;
  }
  keyRef.current = null;
  publish({ phase: 'settled', error: null, contribution: outcome.data });
  return outcome.data;
}

/**
 * Headless submit hook. A second call while the first is in flight resolves
 * null and sends nothing; the first call owns the one idempotency key.
 */
export function useSubmitContribution(
  options: UseSubmitContributionOptions,
): UseSubmitContributionResult {
  const { client, createKey = newIdempotencyKey } = options;
  const [state, setState] = useState<SubmitState>(IDLE);
  const inFlight = useRef(false);
  const keyRef = useRef<KeyedAttempt | null>(null);
  const mounted = useMountedRef();
  const submit = useCallback(
    async (input: ContributionDraftInput): Promise<Contribution | null> => {
      if (inFlight.current) return null;
      inFlight.current = true;
      try {
        return await runSubmit(input, { client, createKey, keyRef, mounted, publish: setState });
      } finally {
        inFlight.current = false;
      }
    },
    [client, createKey, mounted],
  );
  const reset = useCallback((): void => {
    keyRef.current = null;
    setState(IDLE);
  }, []);
  return { ...state, submitting: state.phase === 'submitting', submit, reset };
}
