// contributionSubmitState — member submit phases, receipt/error mapping, idempotency helpers.
//
// Holds the headless submit types plus receipt and error parsing. Transport
// paths and the POST/GET helpers live in contributionSubmitApi. No JSX.
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import type { ApiFetcher } from '../api/client';

/** Member channel. Checkout posts to contributions; bank transfer initiates. */
export type ContributionChannel = 'checkout' | 'bank-transfer';

/** Member currencies. GBP waits for a follow-up specification. */
export type ContributionCurrency = 'NGN' | 'USD';

/** Forward-only member receipt statuses. Settled never returns to pending. */
export type ContributionStatusValue = 'pending' | 'settled' | 'reversed' | 'failed';

/** Hook lifecycle. `submitting` covers the POST; `pending` covers the poll. */
export type ContributionSubmitPhase = 'idle' | 'submitting' | 'pending' | 'settled' | 'error';

/** Settled receipt shape shown on the member sheet (minor units, no convert). */
export interface ContributionReceipt {
  readonly id: string;
  readonly churchId: string | null;
  readonly categoryId: string;
  readonly amountMinor: number;
  readonly currency: string;
  readonly status: ContributionStatusValue;
  readonly gatewayReference: string | null;
}

/** Gateway-issued transfer details for one bank-transfer contribution. */
export interface ContributionTransfer {
  readonly contributionId: string;
  readonly accountNumber: string;
  readonly bankName: string;
  readonly amountMinor: number;
  readonly currency: string;
  readonly reference: string;
  readonly expiresAt: string | null;
}

/** One Give Now attempt. `currency` stays `string` so misuse fails cleanly. */
export interface ContributionSubmitInput {
  readonly categoryId: string;
  readonly amountMinor: number;
  readonly currency: string;
  readonly churchId?: string;
  readonly channel?: ContributionChannel;
  readonly idempotencyKey?: string;
}

/** Injectable transport plus poll bounds (tests inject a stub fetcher). */
export interface UseContributionSubmitOptions {
  readonly baseUrl?: string;
  readonly fetcher?: ApiFetcher;
  readonly defaultChannel?: ContributionChannel;
  readonly pollIntervalMs?: number;
  readonly maxPollAttempts?: number;
}

/** Headless result: loading, error, timeout, and offline states for the sheet. */
export interface UseContributionSubmitResult {
  readonly phase: ContributionSubmitPhase;
  readonly loading: boolean;
  readonly error: string | null;
  readonly timedOut: boolean;
  readonly offline: boolean;
  readonly receipt: ContributionReceipt | null;
  readonly transfer: ContributionTransfer | null;
  readonly submit: (input: ContributionSubmitInput) => Promise<ContributionReceipt | null>;
  readonly reset: () => void;
}

/** Default poll gap between receipt reads (ms). */
export const DEFAULT_POLL_INTERVAL_MS = 1500;

/** Default receipt reads before the hook marks `timedOut`. */
export const DEFAULT_MAX_POLL_ATTEMPTS = 8;

let fallbackKeyCounter = 0;

/** True iff the value is a member currency (NGN or USD only). */
export function isSupportedCurrency(value: unknown): value is ContributionCurrency {
  return value === 'NGN' || value === 'USD';
}

/** Creates one idempotency key; retries reuse the same key, never a new one. */
export function newIdempotencyKey(): string {
  const slot = globalThis as unknown as {
    crypto?: { randomUUID?: () => string };
  };
  if (typeof slot.crypto?.randomUUID === 'function') {
    return slot.crypto.randomUUID();
  }
  fallbackKeyCounter += 1;
  return `contrib-${Date.now()}-${fallbackKeyCounter}`;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

function isStatusValue(value: unknown): value is ContributionStatusValue {
  return value === 'pending' || value === 'settled' || value === 'reversed' || value === 'failed';
}

/** Reads one coded server message with its correlation id when present. */
export function errorMessageOf(value: unknown, fallback: string): string {
  if (!isRecord(value)) return fallback;
  const message = typeof value.message === 'string' && value.message.length > 0 ? value.message : fallback;
  const code = typeof value.code === 'string' && value.code.length > 0 ? value.code : null;
  const correlationId =
    typeof value.correlationId === 'string' && value.correlationId.length > 0 ? value.correlationId : null;
  if (code !== null && correlationId !== null) return `${message} (${code}, ${correlationId})`;
  if (code !== null) return `${message} (${code})`;
  return message;
}

/** Parses one receipt body defensively; returns null when the shape is wrong. */
export function receiptOf(value: unknown): ContributionReceipt | null {
  if (!isRecord(value)) return null;
  if (typeof value.id !== 'string' || value.id.length === 0) return null;
  if (typeof value.category_id !== 'string' && typeof value.categoryId !== 'string') return null;
  if (typeof value.amountMinor !== 'number' || !Number.isInteger(value.amountMinor)) return null;
  if (typeof value.currency !== 'string' || !isSupportedCurrency(value.currency)) return null;
  if (!isStatusValue(value.status)) return null;
  const categoryId = typeof value.category_id === 'string' ? value.category_id : (value.categoryId as string);
  return {
    id: value.id,
    churchId: typeof value.church_id === 'string' ? value.church_id : null,
    categoryId,
    amountMinor: value.amountMinor,
    currency: value.currency,
    status: value.status,
    gatewayReference: typeof value.gateway_reference === 'string' ? value.gateway_reference : null,
  };
}
