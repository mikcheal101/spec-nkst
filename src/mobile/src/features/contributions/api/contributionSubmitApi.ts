// contributionSubmitApi — member contributions transport: submit/receipt
// paths, category reads, and transfer parsing. Receipt/error mapping lives in
// contributionSubmitState. Transport is the gated `ContributionRequest`
// (`ApiClient.request`: Authorization bearer header, rotation gate,
// authoritative 401 intercept). One shared src/mobile/ codebase serves iOS
// and Android. Strict TS: no `any`.

import {
  CONTRIBUTION_ROTATION_MESSAGE,
  errorMessageOf,
  fallbackWithStatus,
  isNetworkFault,
  isSupportedCurrency,
  receiptOf,
} from './contributionSubmitState';
import type {
  ContributionChannel,
  ContributionReceipt,
  ContributionRequest,
  ContributionSubmitInput,
  ContributionTransfer,
} from './contributionSubmitState';

/** Member checkout submit path (gateway `/api/v1` prefix, scope from claims). */
export const CONTRIBUTION_SUBMIT_PATH = '/api/v1/contributions';

/** Bank-transfer initiate path (bank transfer posts here through `channel`). */
export const CONTRIBUTION_BANK_TRANSFER_PATH = '/api/v1/contributions/bank-transfer/initiate';

/** Receipt path prefix; the contribution id is appended encoded. */
export const CONTRIBUTION_RECEIPT_PREFIX = '/api/v1/contributions/';

/** Active member category read path (the sheet's fund pills come from here). */
export const CONTRIBUTION_CATEGORIES_PATH = '/api/v1/contributions/categories';

/** Resolves the submit path per channel so T051 adds no new transport. */
export function submitPathOf(channel: ContributionChannel = 'checkout'): string {
  return channel === 'bank-transfer' ? CONTRIBUTION_BANK_TRANSFER_PATH : CONTRIBUTION_SUBMIT_PATH;
}

/** Builds the receipt path for one contribution id. */
export function receiptPathOf(id: string): string {
  return `${CONTRIBUTION_RECEIPT_PREFIX}${encodeURIComponent(id)}`;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

function textOf(record: Record<string, unknown>, snake: string, camel: string): string | null {
  const raw = record[snake] ?? record[camel];
  return typeof raw === 'string' && raw.length > 0 ? raw : null;
}

/**
 * Parses one bank-transfer body: the canonical contribution presentation
 * (the outer row carries the id) plus the issued nested `account`. Without
 * that account there is no transfer to show; snake_case and camelCase
 * aliases are both accepted.
 */
export function transferOf(value: unknown): ContributionTransfer | null {
  if (!isRecord(value) || !isRecord(value.account)) return null;
  const account = value.account;
  const contributionId = textOf(value, 'id', 'contributionId');
  const fields = transferFieldsOf(account);
  const amountMinor = positiveIntegerOf(account.amountMinor);
  if (contributionId === null || fields === null || amountMinor === null) return null;
  if (!isSupportedCurrency(account.currency)) return null;
  const expires = value.expires_at ?? value.expiresAt;
  return {
    contributionId,
    ...fields,
    amountMinor,
    currency: account.currency,
    expiresAt: typeof expires === 'string' ? expires : null,
  };
}

/** Required text fields of one issued account, or null when any is missing. */
function transferFieldsOf(account: Record<string, unknown>): {
  accountNumber: string;
  bankName: string;
  reference: string;
} | null {
  const accountNumber = textOf(account, 'account_number', 'accountNumber');
  const bankName = textOf(account, 'bank_name', 'bankName');
  const reference = textOf(account, 'reference', 'gateway_reference');
  if (accountNumber === null || bankName === null || reference === null) return null;
  return { accountNumber, bankName, reference };
}

/** Strictly positive integer (minor units), or null. */
function positiveIntegerOf(value: unknown): number | null {
  return typeof value === 'number' && Number.isInteger(value) && value > 0 ? value : null;
}

/** One active contribution category offered to the member sheet. */
export interface ContributionCategory {
  readonly id: string;
  readonly name: string;
  readonly currency: string;
  readonly minAmountMinor?: number;
  readonly maxAmountMinor?: number;
}

/** Category read outcome: parsed rows, coded denial, or transport loss. */
export type CategoriesOutcome =
  | { readonly kind: 'categories'; readonly categories: readonly ContributionCategory[] }
  | { readonly kind: 'denial'; readonly message: string }
  | { readonly kind: 'network' };

function idOf(value: unknown): string | null {
  if (typeof value === 'number' && Number.isInteger(value) && value > 0) return String(value);
  if (typeof value === 'string' && value.trim().length > 0) return value.trim();
  return null;
}

function boundOf(value: unknown): number | undefined {
  if (typeof value === 'number' && Number.isInteger(value) && value >= 0) return value;
  if (typeof value === 'string' && /^\d+$/.test(value.trim())) return Number.parseInt(value.trim(), 10);
  return undefined;
}

/** Parses one category row; numeric or string ids both normalize to string. */
export function categoryOf(value: unknown): ContributionCategory | null {
  if (!isRecord(value)) return null;
  const id = idOf(value.id);
  const name = nonEmptyTextOf(value.name);
  const currency = nonEmptyTextOf(value.currency);
  if (id === null || name === null || currency === null) return null;
  return { id, name, currency, ...boundsOf(value) };
}

/** Trimmed non-empty string, or null. */
function nonEmptyTextOf(value: unknown): string | null {
  return typeof value === 'string' && value.trim().length > 0 ? value.trim() : null;
}

/** Optional amount bounds, omitted from the row when absent. */
function boundsOf(value: Record<string, unknown>): {
  minAmountMinor?: number;
  maxAmountMinor?: number;
} {
  const min = boundOf(value.min_amount_minor ?? value.minAmountMinor);
  const max = boundOf(value.max_amount_minor ?? value.maxAmountMinor);
  return {
    ...(min === undefined ? {} : { minAmountMinor: min }),
    ...(max === undefined ? {} : { maxAmountMinor: max }),
  };
}

/** Lists active categories; reads the `{data: [...]}` envelope (or a bare array). */
export async function fetchCategories(transport: ContributionRequest): Promise<CategoriesOutcome> {
  let body: unknown;
  try {
    body = await transport.request<unknown>(CONTRIBUTION_CATEGORIES_PATH, { method: 'GET' });
  } catch (error: unknown) {
    if (isNetworkFault(error)) return { kind: 'network' };
    return { kind: 'denial', message: errorMessageOf(error, fallbackWithStatus('Categories failed', error)) };
  }
  if (body === undefined) return { kind: 'denial', message: CONTRIBUTION_ROTATION_MESSAGE };
  const rows = isRecord(body) && Array.isArray(body.data) ? body.data : Array.isArray(body) ? body : null;
  if (rows === null) return { kind: 'denial', message: 'Unexpected response. Try again.' };
  const categories = rows
    .map((row) => categoryOf(row))
    .filter((category): category is ContributionCategory => category !== null);
  return { kind: 'categories', categories };
}

export type PostOutcome =
  | { readonly kind: 'receipt'; readonly receipt: ContributionReceipt }
  | { readonly kind: 'transfer'; readonly transfer: ContributionTransfer }
  | { readonly kind: 'denial'; readonly message: string }
  | { readonly kind: 'network' };

export async function postContribution(
  transport: ContributionRequest,
  path: string,
  key: string,
  input: ContributionSubmitInput,
): Promise<PostOutcome> {
  // Scope derives from the session claims: no church_id is ever sent.
  const body = JSON.stringify({
    category_id: input.categoryId,
    amountMinor: input.amountMinor,
    currency: input.currency,
  });
  let outcome: unknown;
  try {
    outcome = await transport.request<unknown>(path, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'Idempotency-Key': key },
      body,
    });
  } catch (error: unknown) {
    if (isNetworkFault(error)) return { kind: 'network' };
    return { kind: 'denial', message: errorMessageOf(error, fallbackWithStatus('Contribution failed', error)) };
  }
  if (outcome === undefined) return { kind: 'denial', message: CONTRIBUTION_ROTATION_MESSAGE };
  // The bank-transfer presentation nests the issued account: map it to the
  // transfer view before the strict receipt parser sees the outer row.
  if (path === CONTRIBUTION_BANK_TRANSFER_PATH) {
    const transfer = transferOf(outcome);
    if (transfer !== null) return { kind: 'transfer', transfer };
  }
  const receipt = receiptOf(outcome);
  if (receipt !== null) return { kind: 'receipt', receipt };
  return { kind: 'denial', message: 'Unexpected response. Try again.' };
}

export async function readReceipt(transport: ContributionRequest, id: string): Promise<PostOutcome> {
  let outcome: unknown;
  try {
    outcome = await transport.request<unknown>(receiptPathOf(id), { method: 'GET' });
  } catch (error: unknown) {
    if (isNetworkFault(error)) return { kind: 'network' };
    return { kind: 'denial', message: errorMessageOf(error, fallbackWithStatus('Receipt failed', error)) };
  }
  if (outcome === undefined) return { kind: 'denial', message: CONTRIBUTION_ROTATION_MESSAGE };
  const receipt = receiptOf(outcome);
  if (receipt === null) return { kind: 'denial', message: 'Unexpected response. Try again.' };
  return { kind: 'receipt', receipt };
}

export function delay(ms: number): Promise<void> {
  return new Promise((resolve) => {
    setTimeout(resolve, ms);
  });
}
