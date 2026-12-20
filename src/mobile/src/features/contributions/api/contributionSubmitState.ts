// contributionSubmitState — member submit phases, receipt/error mapping, idempotency helpers.
//
// Holds the headless submit types plus receipt and error parsing. Transport
// paths and the POST/GET helpers live in contributionSubmitApi. No JSX.
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import type { ApiClient } from '../../../api/client';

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
  /** Server-derived scope echo: display-only, never sent (claims own scope). */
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
  readonly channel?: ContributionChannel;
  readonly idempotencyKey?: string;
}

/**
 * Gated transport: the shell-owned `ApiClient.request` (Authorization bearer
 * header, rotation gate, authoritative 401 intercept). The client owns the
 * session, so paths stay relative and no token ever appears in a URL; the
 * E2E bridge overwrites Authorization on contributions paths, so Detox keeps
 * working. Church scope is never sent: the server derives it from the
 * session claims and echoes `church_id` back as display-only data.
 */
export type ContributionRequest = Pick<ApiClient, 'request'>;

/** Injectable transport plus poll bounds (tests inject a stub request). */
export interface UseContributionSubmitOptions {
  readonly client: ContributionRequest;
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

/**
 * Shared denial helpers for the gated contributions transport. The client
 * throws server denials (fail-closed) and rejects with an `Error` on
 * transport loss, so callers map those two shapes without touching the URL.
 */

/** Shown when the gated client redirects without a network call. */
export const CONTRIBUTION_ROTATION_MESSAGE =
  'Password rotation is required before continuing. Complete rotation to proceed.';

/** True for transport loss (the fetcher rejected); thrown bodies are denials. */
export function isNetworkFault(error: unknown): boolean {
  return error instanceof Error;
}

function statusOf(value: unknown): number | null {
  if (typeof value !== 'object' || value === null) return null;
  const status = (value as Record<string, unknown>).status;
  return typeof status === 'number' ? status : null;
}

/** Fallback copy naming the thrown status when the body carries no message. */
export function fallbackWithStatus(prefix: string, error: unknown): string {
  const status = statusOf(error);
  return status === null ? `${prefix}. Try again.` : `${prefix} (${status}).`;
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
  const message = nonEmptyStringOf(value.message) ?? fallback;
  const code = nonEmptyStringOf(value.code);
  const correlationId = nonEmptyStringOf(value.correlationId);
  if (code !== null && correlationId !== null) return `${message} (${code}, ${correlationId})`;
  if (code !== null) return `${message} (${code})`;
  return message;
}

/** Non-empty string, or null. */
function nonEmptyStringOf(value: unknown): string | null {
  return typeof value === 'string' && value.length > 0 ? value : null;
}

/** Integer number, or null (no sign restriction: the server owns the range). */
function integerOf(value: unknown): number | null {
  return typeof value === 'number' && Number.isInteger(value) ? value : null;
}

/** Category id from either the snake_case or the camelCase slot. */
function categoryIdOf(value: Record<string, unknown>): string | null {
  if (typeof value.category_id === 'string') return value.category_id;
  return typeof value.categoryId === 'string' ? value.categoryId : null;
}

/** Parsed required receipt fields, or null when any is missing or malformed. */
interface ReceiptCore {
  readonly id: string;
  readonly categoryId: string;
  readonly amountMinor: number;
  readonly currency: ContributionCurrency;
  readonly status: ContributionStatusValue;
}

function receiptCoreOf(value: Record<string, unknown>): ReceiptCore | null {
  const id = nonEmptyStringOf(value.id);
  const categoryId = categoryIdOf(value);
  const amountMinor = integerOf(value.amountMinor);
  const currency = isSupportedCurrency(value.currency) ? value.currency : null;
  if (id === null || categoryId === null || amountMinor === null || currency === null) {
    return null;
  }
  if (!isStatusValue(value.status)) return null;
  return { id, categoryId, amountMinor, currency, status: value.status };
}

/** Parses one receipt body defensively; returns null when the shape is wrong. */
export function receiptOf(value: unknown): ContributionReceipt | null {
  // A nested account marks the bank-transfer presentation (mapped to the
  // transfer view); it is never a receipt, even though the outer row carries
  // every receipt field.
  if (!isRecord(value) || value.account != null) return null;
  const core = receiptCoreOf(value);
  if (core === null) return null;
  return {
    ...core,
    churchId: typeof value.church_id === 'string' ? value.church_id : null,
    gatewayReference: typeof value.gateway_reference === 'string' ? value.gateway_reference : null,
  };
}
