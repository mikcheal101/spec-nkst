// Member contributions contract types (028-platform-stabilization US2).
// Contract: specs/028-platform-stabilization/contracts/contributions-api.openapi.yaml.
// Request types mirror the served wire exactly. Response interfaces are the
// member-facing projection: contributionParsing normalizes ids to strings and
// the served status case, and drops scope echoes (church_id, member_id) the app
// never renders. The gateway adds /api/v1; scope always derives from the
// session claims, so no church id is ever part of a request. One shared
// codebase serves iOS and Android. Strict TS: no `any`.

/** Member currencies. Amounts are minor units and are never converted. */
export type ContributionCurrencyCode = 'NGN' | 'USD' | 'GBP';

/**
 * Contribution statuses, normalized to the domain's upper case. The API
 * serves the lower-case enum pending/settled/reversed/failed (OpenAPI
 * `Contribution.status`); `statusOf` accepts either case and returns one of
 * these four values.
 */
export type ContributionStatus = 'PENDING' | 'SETTLED' | 'REVERSED' | 'FAILED';

/** Checkout (hosted page) or dedicated virtual account (bank transfer). */
export type ContributionChannel = 'PAYSTACK_CHECKOUT' | 'DEDICATED_VIRTUAL_ACCOUNT';

/** One active church-scoped giving category. Ids normalize to strings. */
export interface ContributionCategory {
  readonly id: string;
  readonly name: string;
  readonly type: string;
  readonly active: boolean;
  /** Fund currency when the server sends one; absent means unspecified. */
  readonly currency?: ContributionCurrencyCode;
}

/** One contribution intent, as returned by submit and history. */
export interface Contribution {
  readonly id: string;
  readonly categoryId: string;
  readonly amountMinor: number;
  readonly currency: ContributionCurrencyCode;
  readonly status: ContributionStatus;
  readonly channel: ContributionChannel;
  readonly gatewayReference: string | null;
  readonly checkoutUrl: string | null;
  readonly createdAt: string;
  readonly settledAt: string | null;
}

/** Dedicated-account details shown for one pending bank transfer. */
export interface VirtualAccount {
  readonly bankName: string;
  readonly accountNumber: string;
  readonly accountName: string;
  readonly expiresAt: string | null;
}

/** Per-currency totals. One entry per currency; never summed across them. */
export type ContributionTotals = Readonly<Record<string, number>>;

/** One page of personal history with per-currency totals. */
export interface HistoryPage {
  readonly items: readonly Contribution[];
  readonly page: number;
  readonly size: number;
  readonly totalItems: number;
  readonly totals: ContributionTotals;
}

/** Settled receipt with the server-composed share text. */
export interface Receipt {
  readonly reference: string;
  readonly amountMinor: number;
  readonly currency: ContributionCurrencyCode;
  readonly settledAt: string;
  readonly status: 'SETTLED';
  readonly shareText: string;
}

/** Form values accepted by the submit hook before a key is attached. */
export interface ContributionDraftInput {
  readonly categoryId: string;
  readonly amountMinor: number;
  readonly currency: ContributionCurrencyCode;
  readonly channel: ContributionChannel;
}

/**
 * POST /api/v1/contributions body (OpenAPI `CreateContributionRequest`).
 * The idempotency key is NOT part of this body: it travels in the
 * `Idempotency-Key` header. `email` is the optional gateway receipt address.
 */
export interface CreateContributionRequest {
  readonly category_id: number | string;
  readonly amountMinor: number;
  readonly currency: ContributionCurrencyCode;
  readonly channel?: ContributionChannel;
  readonly email?: string;
}

/** Optional history filters plus pagination. */
export interface HistoryQuery {
  readonly categoryId?: string;
  readonly status?: string;
  readonly currency?: string;
  readonly from?: string;
  readonly to?: string;
  readonly page?: number;
  readonly size?: number;
}

/** Transport outcome: data, a coded denial, or transport loss. */
export type ApiOutcome<T> =
  | { readonly kind: 'ok'; readonly data: T }
  | { readonly kind: 'denied'; readonly message: string }
  | { readonly kind: 'offline' };

/** Member contribution paths (gateway /api/v1 prefix included). */
export const CONTRIBUTIONS_PATH = '/api/v1/contributions';
export const CONTRIBUTION_CATEGORIES_PATH = `${CONTRIBUTIONS_PATH}/categories`;
export const BANK_TRANSFER_PATH = `${CONTRIBUTIONS_PATH}/bank-transfer/initiate`;

/** Default page size; the API caps one page at 50 rows. */
export const HISTORY_DEFAULT_SIZE = 20;
export const HISTORY_MAX_SIZE = 50;
