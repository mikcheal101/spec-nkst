// contributionSubmitPoll — submit opening plus the receipt poll loop.
//
// Pure validation/synthesis plus the polling helper live here so the hook
// file stays within its ceiling and every function stays short. Transport is
// the gated `ContributionRequest`; only network faults retry, while a coded
// denial breaks the poll at once (the server decision is final).
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { delay, readReceipt } from '../api/contributionSubmitApi';
import type { PostOutcome } from '../api/contributionSubmitApi';
import { isSupportedCurrency } from '../api/contributionSubmitState';
import type {
  ContributionReceipt,
  ContributionRequest,
  ContributionSubmitInput,
} from '../api/contributionSubmitState';

/** Terminal poll end: settled receipt, final message, timeout, or cancel. */
export type PollOutcome =
  | { readonly kind: 'settled'; readonly receipt: ContributionReceipt }
  | { readonly kind: 'terminal'; readonly message: string }
  | { readonly kind: 'timeout'; readonly offline: boolean }
  | { readonly kind: 'cancelled' };

/** Validation copy for one Give Now attempt, or null when submittable. */
export function submitInputError(input: ContributionSubmitInput): string | null {
  if (!isSupportedCurrency(input.currency)) {
    return `Unsupported currency ${input.currency}. Use NGN or USD.`;
  }
  if (!Number.isInteger(input.amountMinor) || input.amountMinor <= 0) {
    return 'Enter a positive amount.';
  }
  if (input.categoryId.length === 0) return 'Choose a category.';
  return null;
}

/** Opens the receipt under poll: transfers synthesize a pending receipt. */
export function openedReceiptOf(
  posted: Extract<PostOutcome, { kind: 'receipt' | 'transfer' }>,
  input: ContributionSubmitInput,
): ContributionReceipt {
  if (posted.kind === 'transfer') {
    return {
      id: posted.transfer.contributionId,
      churchId: null,
      categoryId: input.categoryId,
      amountMinor: posted.transfer.amountMinor,
      currency: posted.transfer.currency,
      status: 'pending',
      gatewayReference: posted.transfer.reference,
    };
  }
  return posted.receipt;
}

/**
 * Polls one receipt to settled. Denials and terminal statuses end the poll
 * at once with their message; only network faults retry to the attempt cap.
 */
export async function pollReceipt(
  client: ContributionRequest,
  id: string,
  maxPollAttempts: number,
  pollIntervalMs: number,
  isCancelled: () => boolean,
  onReceipt: (receipt: ContributionReceipt) => void,
): Promise<PollOutcome> {
  let sawNetwork = false;
  for (let attempt = 0; attempt < maxPollAttempts; attempt += 1) {
    await delay(pollIntervalMs);
    if (isCancelled()) return { kind: 'cancelled' };
    const read = await readReceipt(client, id);
    if (isCancelled()) return { kind: 'cancelled' };
    if (read.kind === 'network') {
      sawNetwork = true;
      continue;
    }
    if (read.kind === 'denial') return { kind: 'terminal', message: read.message };
    if (read.kind === 'transfer') {
      continue;
    }
    onReceipt(read.receipt);
    if (read.receipt.status === 'settled') return { kind: 'settled', receipt: read.receipt };
    if (read.receipt.status === 'failed' || read.receipt.status === 'reversed') {
      return { kind: 'terminal', message: `Payment ${read.receipt.status}. Try again with a new attempt.` };
    }
  }
  return { kind: 'timeout', offline: sawNetwork };
}
