// Member contributions API adapter (028-platform-stabilization US2, T063).
// One thin function per endpoint in the contributions contract; every call
// goes through the shell-owned gated transport (`ApiClient.request`), so the
// bearer header, rotation gate, and 401 intercept stay outside this feature.
// The app talks only to the church API: no gateway host or secret appears
// here, and no church id is ever sent (scope comes from session claims).
// Strict TS: no `any`.

import type { ApiClient } from '../../../api/client';
import {
  categoryOf,
  contributionOf,
  historyPageOf,
  isRecord,
  nonEmptyTextOf,
  receiptOf,
  virtualAccountOf,
} from './contributionParsing';
import {
  BANK_TRANSFER_PATH,
  CONTRIBUTION_CATEGORIES_PATH,
  CONTRIBUTIONS_PATH,
  HISTORY_DEFAULT_SIZE,
  HISTORY_MAX_SIZE,
} from './contributionTypes';
import type {
  ApiOutcome,
  Contribution,
  ContributionCategory,
  HistoryPage,
  HistoryQuery,
  Receipt,
  SubmitContributionInput,
  VirtualAccount,
} from './contributionTypes';

/** Gated transport slice the feature depends on; tests inject a stub. */
export type ContributionTransport = Pick<ApiClient, 'request'>;

/** Shown when the gated client redirects without a network call. */
export const CONTRIBUTION_ROTATION_MESSAGE =
  'Password rotation is required before continuing. Complete rotation to proceed.';

/** Shown for transport loss; the retry decision stays with the caller. */
export const CONTRIBUTION_OFFLINE_MESSAGE =
  'Network unavailable. Check your connection and try again.';

/** True for transport loss; thrown bodies are server denials. */
function isNetworkFault(error: unknown): boolean {
  return error instanceof Error;
}

/** Coded denial text, keeping the machine code and correlation id when sent. */
export function denialMessageOf(error: unknown): string {
  if (!isRecord(error)) return 'Request failed. Try again.';
  const message = nonEmptyTextOf(error.message) ?? 'Request failed.';
  const code = nonEmptyTextOf(error.code);
  const correlationId = nonEmptyTextOf(error.correlationId);
  if (code !== null && correlationId !== null) return `${message} (${code}, ${correlationId})`;
  return code === null ? message : `${message} (${code})`;
}

/** Display text for a non-success outcome. */
export function outcomeMessageOf(
  outcome: Extract<ApiOutcome<unknown>, { kind: 'denied' | 'offline' }>,
): string {
  return outcome.kind === 'offline' ? CONTRIBUTION_OFFLINE_MESSAGE : outcome.message;
}

/** Runs one gated call and maps it to an outcome through a strict parser. */
async function call<T>(
  transport: ContributionTransport,
  path: string,
  options: Parameters<ContributionTransport['request']>[1],
  parse: (value: unknown) => T | null,
): Promise<ApiOutcome<T>> {
  let body: unknown;
  try {
    body = await transport.request<unknown>(path, options);
  } catch (error) {
    return isNetworkFault(error) ? { kind: 'offline' } : { kind: 'denied', message: denialMessageOf(error) };
  }
  if (body === undefined) return { kind: 'denied', message: CONTRIBUTION_ROTATION_MESSAGE };
  const data = parse(body);
  if (data === null) return { kind: 'denied', message: 'Unexpected response. Try again.' };
  return { kind: 'ok', data };
}

function categoriesOf(value: unknown): readonly ContributionCategory[] | null {
  const rows = Array.isArray(value) ? value : isRecord(value) && Array.isArray(value.data) ? value.data : null;
  if (rows === null) return null;
  return rows.map(categoryOf).filter((row): row is ContributionCategory => row !== null);
}

/** Active church-scoped categories. */
export function listCategories(
  transport: ContributionTransport,
): Promise<ApiOutcome<readonly ContributionCategory[]>> {
  return call(transport, CONTRIBUTION_CATEGORIES_PATH, { method: 'GET' }, categoriesOf);
}

/** Numeric ids go back as numbers (the contract types them int64). */
function idPayload(id: string): number | string {
  return /^\d+$/.test(id) && Number.isSafeInteger(Number(id)) ? Number(id) : id;
}

/** Starts one contribution; the same key from the same member replays it. */
export function createContribution(
  transport: ContributionTransport,
  input: SubmitContributionInput,
): Promise<ApiOutcome<Contribution>> {
  const body = JSON.stringify({
    categoryId: idPayload(input.categoryId),
    // The E2E contributions service reads the snake_case slot as well.
    category_id: idPayload(input.categoryId),
    amountMinor: input.amountMinor,
    currency: input.currency,
    idempotencyKey: input.idempotencyKey,
    channel: input.channel,
  });
  return call(transport, CONTRIBUTIONS_PATH, {
    method: 'POST',
    // The service requires the key as a header; the contract keeps it in the body.
    headers: { 'Content-Type': 'application/json', 'Idempotency-Key': input.idempotencyKey },
    body,
  }, contributionOf);
}

function appendParam(params: string[], name: string, value: string | undefined): void {
  if (typeof value === 'string' && value.trim().length > 0) {
    params.push(`${name}=${encodeURIComponent(value.trim())}`);
  }
}

function pageOf(value: number | undefined): number {
  return typeof value === 'number' && Number.isInteger(value) && value > 0 ? value : 0;
}

function sizeOf(value: number | undefined): number {
  if (typeof value !== 'number' || !Number.isInteger(value)) return HISTORY_DEFAULT_SIZE;
  return Math.min(HISTORY_MAX_SIZE, Math.max(1, value));
}

/** Relative history path; defaults are omitted so the URL stays stable. */
export function historyPath(query: HistoryQuery = {}): string {
  const params: string[] = [];
  appendParam(params, 'categoryId', query.categoryId);
  appendParam(params, 'status', query.status);
  appendParam(params, 'currency', query.currency);
  appendParam(params, 'from', query.from);
  appendParam(params, 'to', query.to);
  const page = pageOf(query.page);
  if (page > 0) params.push(`page=${page}`);
  const size = sizeOf(query.size);
  if (size !== HISTORY_DEFAULT_SIZE) params.push(`size=${size}`);
  return params.length === 0 ? CONTRIBUTIONS_PATH : `${CONTRIBUTIONS_PATH}?${params.join('&')}`;
}

/** Paginated personal history with per-currency totals. */
export function listContributions(
  transport: ContributionTransport,
  query: HistoryQuery = {},
): Promise<ApiOutcome<HistoryPage>> {
  return call(transport, historyPath(query), { method: 'GET' }, historyPageOf);
}

/** One member-scoped resource path; ids are encoded, never interpolated raw. */
function memberPath(id: string, suffix = ''): string {
  return `${CONTRIBUTIONS_PATH}/${encodeURIComponent(id)}${suffix}`;
}

/** Reads one contribution; a foreign row answers the same denial. */
export function getContribution(
  transport: ContributionTransport,
  id: string,
): Promise<ApiOutcome<Contribution>> {
  return call(transport, memberPath(id), { method: 'GET' }, contributionOf);
}

/** Reads the receipt of one settled contribution. */
export function getReceipt(
  transport: ContributionTransport,
  id: string,
): Promise<ApiOutcome<Receipt>> {
  return call(transport, memberPath(id, '/receipt'), { method: 'GET' }, receiptOf);
}

/** Requests dedicated-account details for one bank-transfer intent. */
export function initiateBankTransfer(
  transport: ContributionTransport,
  contributionId: string,
): Promise<ApiOutcome<VirtualAccount>> {
  const body = JSON.stringify({ contributionId: idPayload(contributionId) });
  return call(transport, BANK_TRANSFER_PATH, {
    method: 'POST',
    // The controller requires this header; the contribution id keeps a retry
    // replaying the same intent instead of minting a new one.
    headers: { 'Content-Type': 'application/json', 'Idempotency-Key': `transfer-${contributionId}` },
    body,
  }, virtualAccountOf);
}

let fallbackKeyCount = 0;

/** One idempotency key (16-64 characters); retries reuse the caller's key. */
export function newIdempotencyKey(): string {
  const uuid = globalThis.crypto?.randomUUID?.();
  if (typeof uuid === 'string' && uuid.length >= 16) return uuid;
  fallbackKeyCount += 1;
  const random = Math.random().toString(36).slice(2, 10);
  return `contrib-${Date.now().toString(36)}-${random}-${fallbackKeyCount}`;
}
