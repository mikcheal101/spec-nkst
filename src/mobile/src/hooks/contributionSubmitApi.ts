// contributionSubmitApi — member contributions transport: submit/receipt
// paths, category reads, and transfer parsing. Receipt/error mapping lives in
// contributionSubmitState. One shared src/mobile/ codebase serves iOS and
// Android. Strict TS: no `any`.

import type { ApiFetcher } from '../api/client';

import { errorMessageOf, isSupportedCurrency, receiptOf } from './contributionSubmitState';
import type {
  ContributionChannel,
  ContributionReceipt,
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

/** Parses one virtual-account body; accepts snake_case or camelCase keys. */
export function transferOf(value: unknown): ContributionTransfer | null {
  if (!isRecord(value)) return null;
  const contributionId = textOf(value, 'contribution_id', 'contributionId');
  const accountNumber = textOf(value, 'account_number', 'accountNumber');
  const bankName = textOf(value, 'bank_name', 'bankName');
  const reference = textOf(value, 'reference', 'gateway_reference');
  if (contributionId === null || accountNumber === null || bankName === null || reference === null) return null;
  if (typeof value.amountMinor !== 'number' || !Number.isInteger(value.amountMinor) || value.amountMinor <= 0) {
    return null;
  }
  if (!isSupportedCurrency(value.currency)) return null;
  const expires = value.expires_at ?? value.expiresAt;
  return {
    contributionId,
    accountNumber,
    bankName,
    amountMinor: value.amountMinor,
    currency: value.currency,
    reference,
    expiresAt: typeof expires === 'string' ? expires : null,
  };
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
  const name = typeof value.name === 'string' && value.name.trim().length > 0 ? value.name.trim() : null;
  const currency = typeof value.currency === 'string' && value.currency.trim().length > 0 ? value.currency.trim() : null;
  if (id === null || name === null || currency === null) return null;
  const min = boundOf(value.min_amount_minor ?? value.minAmountMinor);
  const max = boundOf(value.max_amount_minor ?? value.maxAmountMinor);
  return {
    id,
    name,
    currency,
    ...(min === undefined ? {} : { minAmountMinor: min }),
    ...(max === undefined ? {} : { maxAmountMinor: max }),
  };
}

/** Lists active categories; reads the `{data: [...]}` envelope (or a bare array). */
export async function fetchCategories(fetcher: ApiFetcher, baseUrl: string): Promise<CategoriesOutcome> {
  let response: Awaited<ReturnType<ApiFetcher>>;
  try {
    response = await fetcher(`${baseUrl}${CONTRIBUTION_CATEGORIES_PATH}`, { method: 'GET' });
  } catch {
    return { kind: 'network' };
  }
  if (response.status < 200 || response.status >= 300) {
    return { kind: 'denial', message: errorMessageOf(response.body, `Categories failed (${response.status}).`) };
  }
  const body = response.body;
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
  fetcher: ApiFetcher,
  baseUrl: string,
  path: string,
  key: string,
  input: ContributionSubmitInput,
): Promise<PostOutcome> {
  const body: Record<string, unknown> = {
    category_id: input.categoryId,
    amountMinor: input.amountMinor,
    currency: input.currency,
  };
  if (typeof input.churchId === 'string' && input.churchId.length > 0) {
    body['church_id'] = input.churchId;
  }
  let response: Awaited<ReturnType<ApiFetcher>>;
  try {
    response = await fetcher(`${baseUrl}${path}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'Idempotency-Key': key },
      body: JSON.stringify(body),
    });
  } catch {
    return { kind: 'network' };
  }
  if (response.status < 200 || response.status >= 300) {
    return { kind: 'denial', message: errorMessageOf(response.body, `Contribution failed (${response.status}).`) };
  }
  const receipt = receiptOf(response.body);
  if (receipt !== null) return { kind: 'receipt', receipt };
  if (path === CONTRIBUTION_BANK_TRANSFER_PATH) {
    const transfer = transferOf(response.body);
    if (transfer !== null) return { kind: 'transfer', transfer };
  }
  return { kind: 'denial', message: 'Unexpected response. Try again.' };
}

export async function readReceipt(fetcher: ApiFetcher, baseUrl: string, id: string): Promise<PostOutcome> {
  let response: Awaited<ReturnType<ApiFetcher>>;
  try {
    response = await fetcher(`${baseUrl}${receiptPathOf(id)}`, { method: 'GET' });
  } catch {
    return { kind: 'network' };
  }
  if (response.status < 200 || response.status >= 300) {
    return { kind: 'denial', message: errorMessageOf(response.body, `Receipt failed (${response.status}).`) };
  }
  const receipt = receiptOf(response.body);
  if (receipt === null) return { kind: 'denial', message: 'Unexpected response. Try again.' };
  return { kind: 'receipt', receipt };
}

export function delay(ms: number): Promise<void> {
  return new Promise((resolve) => {
    setTimeout(resolve, ms);
  });
}
