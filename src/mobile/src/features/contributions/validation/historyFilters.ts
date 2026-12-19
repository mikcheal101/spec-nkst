// History filter state for member contributions (T049). Pure leaf: a reducer,
// a range check, and the query projection the history hook sends to the API.
// The server owns filtering; this module only keeps the UI state consistent.
// Strict TS: no `any`.

export type HistoryStatusFilter = 'PENDING' | 'SETTLED' | 'FAILED';
export type HistoryCurrencyFilter = 'NGN' | 'USD' | 'GBP';

/** One filter set; empty strings and null mean "no filter". */
export interface HistoryFilters {
  readonly categoryId: string | null;
  readonly status: HistoryStatusFilter | null;
  readonly currency: HistoryCurrencyFilter | null;
  readonly from: string;
  readonly to: string;
}

export const EMPTY_HISTORY_FILTERS: HistoryFilters = {
  categoryId: null,
  status: null,
  currency: null,
  from: '',
  to: '',
};

export type HistoryFilterAction =
  | { readonly type: 'category'; readonly value: string | null }
  | { readonly type: 'status'; readonly value: HistoryStatusFilter | null }
  | { readonly type: 'currency'; readonly value: HistoryCurrencyFilter | null }
  | { readonly type: 'from'; readonly value: string }
  | { readonly type: 'to'; readonly value: string }
  | { readonly type: 'clear' };

/** Applies one filter change; unknown actions keep the current state. */
export function historyFilterReducer(
  state: HistoryFilters,
  action: HistoryFilterAction,
): HistoryFilters {
  switch (action.type) {
    case 'category':
      return { ...state, categoryId: action.value };
    case 'status':
      return { ...state, status: action.value };
    case 'currency':
      return { ...state, currency: action.value };
    case 'from':
      return { ...state, from: action.value };
    case 'to':
      return { ...state, to: action.value };
    case 'clear':
      return EMPTY_HISTORY_FILTERS;
    default:
      return state;
  }
}

/** Number of dimensions currently set (drives the "Filters (n)" label). */
export function activeHistoryFilterCount(filters: HistoryFilters): number {
  const values: Array<string | null> = [
    filters.categoryId,
    filters.status,
    filters.currency,
    filters.from,
    filters.to,
  ];
  return values.filter((value) => value !== null && value.length > 0).length;
}

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

/** True for a real calendar date in YYYY-MM-DD form. */
function isIsoDate(value: string): boolean {
  if (!ISO_DATE.test(value)) return false;
  const time = Date.parse(`${value}T00:00:00Z`);
  return Number.isFinite(time) && new Date(time).toISOString().slice(0, 10) === value;
}

/** Range message, or null when both ends are empty or a valid ordered range. */
export function dateRangeError(filters: HistoryFilters): string | null {
  if (filters.from.length > 0 && !isIsoDate(filters.from)) {
    return 'Enter a valid start date (YYYY-MM-DD).';
  }
  if (filters.to.length > 0 && !isIsoDate(filters.to)) {
    return 'Enter a valid end date (YYYY-MM-DD).';
  }
  if (filters.from.length > 0 && filters.to.length > 0 && filters.from > filters.to) {
    return 'The start date must not be after the end date.';
  }
  return null;
}

/** Query slots the contributions API accepts; empty dimensions are absent. */
export interface HistoryQueryParams {
  readonly categoryId?: string;
  readonly status?: string;
  readonly currency?: string;
  readonly from?: string;
  readonly to?: string;
}

/** Projects set filters into query parameters; never sends an empty value. */
export function historyQueryOf(filters: HistoryFilters): HistoryQueryParams {
  const categoryId = filters.categoryId?.trim();
  const from = filters.from.trim();
  const to = filters.to.trim();
  return {
    ...(categoryId !== undefined && categoryId.length > 0 ? { categoryId } : {}),
    ...(filters.status === null ? {} : { status: filters.status }),
    ...(filters.currency === null ? {} : { currency: filters.currency }),
    ...(from.length > 0 ? { from } : {}),
    ...(to.length > 0 ? { to } : {}),
  };
}
