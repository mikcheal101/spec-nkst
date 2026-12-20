// contributionSubmitFlow - the member submit state machine body, extracted
// from useContributionSubmit (028-platform-stabilization T009) so every
// function stays inside the 35-line ceiling. Actions are injected by the
// hook so this module stays free of React.
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { postContribution, submitPathOf } from '../api/contributionSubmitApi';
import type { PostOutcome } from '../api/contributionSubmitApi';
import { openedReceiptOf, pollReceipt, submitInputError } from './contributionSubmitPoll';
import type { PollOutcome } from './contributionSubmitPoll';
import { newIdempotencyKey } from '../api/contributionSubmitState';
import type {
  ContributionChannel,
  ContributionReceipt,
  ContributionRequest,
  ContributionStatusValue,
  ContributionSubmitInput,
  ContributionSubmitPhase,
  ContributionTransfer,
} from '../api/contributionSubmitState';

const NETWORK_MESSAGE = 'Network unavailable. Check your connection and try again.';
const TIMEOUT_MESSAGE = 'Confirmation timed out. Your payment may still settle.';

/** Defaults resolved once by the hook per render. */
export interface SubmitDefaults {
  channel: ContributionChannel;
  pollIntervalMs: number;
  maxPollAttempts: number;
}

/** State writes the flow needs; the hook binds them to React setters. */
export interface SubmitFlowActions {
  fail(message: string): null;
  beginAttempt(): void;
  settle(receipt: ContributionReceipt): ContributionReceipt;
  isCancelled(): boolean;
  setOffline(offline: boolean): void;
  setReceipt(receipt: ContributionReceipt): void;
  setTransfer(transfer: ContributionTransfer): void;
  setPhase(phase: ContributionSubmitPhase): void;
  setTimedOut(timedOut: boolean): void;
}

/** Submits one attempt, then polls the opened receipt to a final outcome. */
export async function runSubmitFlow(
  transport: ContributionRequest,
  input: ContributionSubmitInput,
  defaults: SubmitDefaults,
  actions: SubmitFlowActions,
): Promise<ContributionReceipt | null> {
  const invalid = submitInputError(input);
  if (invalid !== null) return actions.fail(invalid);
  const key = input.idempotencyKey ?? newIdempotencyKey();
  const path = submitPathOf(input.channel ?? defaults.channel);
  actions.beginAttempt();
  const posted = await postWithRetry(transport, path, key, input);
  if (actions.isCancelled()) return null;
  if (posted.kind === 'network') return failOffline(actions);
  if (posted.kind === 'denial') return actions.fail(posted.message);
  const opened = startedReceipt(posted, input, actions);
  if (opened.status === 'settled') return actions.settle(opened);
  if (isTerminal(opened.status)) return actions.fail(terminalMessage(opened.status));
  actions.setPhase('pending');
  const poll = await pollReceipt(
    transport,
    opened.id,
    defaults.maxPollAttempts,
    defaults.pollIntervalMs,
    actions.isCancelled,
    actions.setReceipt,
  );
  return finishPoll(poll, actions);
}

/** One held key plus the payload it was minted for (L1). */
export interface KeyedAttempt {
  readonly key: string;
  readonly fingerprint: string;
}

/** Stable identity of one draft: a changed payload must not replay the key. */
function fingerprintOf(input: ContributionSubmitInput): string {
  return JSON.stringify([input.categoryId, input.amountMinor, input.currency, input.channel]);
}

/**
 * One guarded attempt: keeps one key until the attempt settles successfully,
 * and rotates the key as soon as the draft payload changes (L1) so a denial
 * for one draft can never be replayed for another.
 */
export async function runKeyedSubmitFlow(
  transport: ContributionRequest,
  input: ContributionSubmitInput,
  defaults: SubmitDefaults,
  actions: SubmitFlowActions,
  keyRef: { current: KeyedAttempt | null },
): Promise<ContributionReceipt | null> {
  const fingerprint = fingerprintOf(input);
  const held = keyRef.current;
  const key =
    held !== null && held.fingerprint === fingerprint
      ? held.key
      : (input.idempotencyKey ?? newIdempotencyKey());
  keyRef.current = { key, fingerprint };
  const outcome = await runSubmitFlow(transport, { ...input, idempotencyKey: key }, defaults, actions);
  if (outcome !== null) keyRef.current = null;
  return outcome;
}

/** One silent retry on transport loss; a denial or receipt returns at once. */
async function postWithRetry(
  transport: ContributionRequest,
  path: string,
  key: string,
  input: ContributionSubmitInput,
): Promise<PostOutcome> {
  const first = await postContribution(transport, path, key, input);
  if (first.kind !== 'network') return first;
  return postContribution(transport, path, key, input);
}

function failOffline(actions: SubmitFlowActions): null {
  actions.setOffline(true);
  return actions.fail(NETWORK_MESSAGE);
}

/** Publishes the opened receipt (and transfer details) for the sheet. */
function startedReceipt(
  posted: Extract<PostOutcome, { kind: 'receipt' | 'transfer' }>,
  input: ContributionSubmitInput,
  actions: SubmitFlowActions,
): ContributionReceipt {
  const opened = openedReceiptOf(posted, input);
  if (posted.kind === 'transfer') actions.setTransfer(posted.transfer);
  actions.setReceipt(opened);
  return opened;
}

function isTerminal(status: ContributionStatusValue): boolean {
  return status === 'failed' || status === 'reversed';
}

function terminalMessage(status: ContributionStatusValue): string {
  return `Payment ${status}. Try again with a new attempt.`;
}

/** Maps the poll end to the hook state and the resolved value. */
function finishPoll(poll: PollOutcome, actions: SubmitFlowActions): ContributionReceipt | null {
  if (actions.isCancelled() || poll.kind === 'cancelled') return null;
  if (poll.kind === 'settled') return actions.settle(poll.receipt);
  if (poll.kind === 'terminal') return actions.fail(poll.message);
  actions.setTimedOut(true);
  actions.setOffline(poll.offline);
  return actions.fail(poll.offline ? NETWORK_MESSAGE : TIMEOUT_MESSAGE);
}
