// Contribution draft state: typed form values, their actions, and the one
// reducer that applies a change. Split from `useContributionForm` to keep
// every file inside the 200-line logic ceiling. Strict TS: no `any`.

import type { ContributionChannel, ContributionCurrencyCode } from '../api/contributionTypes';

/** Typed form values; currency and channel are always valid options. */
export interface ContributionFormState {
  readonly categoryId: string | null;
  readonly amount: string;
  readonly currency: ContributionCurrencyCode;
  readonly channel: ContributionChannel;
}

export const INITIAL_CONTRIBUTION_FORM: ContributionFormState = {
  categoryId: null,
  amount: '',
  currency: 'NGN',
  channel: 'PAYSTACK_CHECKOUT',
};

export type ContributionFormAction =
  | { readonly type: 'category'; readonly value: string | null }
  | { readonly type: 'amount'; readonly value: string }
  | { readonly type: 'currency'; readonly value: ContributionCurrencyCode }
  | { readonly type: 'channel'; readonly value: ContributionChannel }
  | { readonly type: 'clear' };

/** One field change; unknown actions keep the state (exhaustive union). */
export function contributionFormReducer(
  state: ContributionFormState,
  action: ContributionFormAction,
): ContributionFormState {
  switch (action.type) {
    case 'category':
      return { ...state, categoryId: action.value };
    case 'amount':
      return { ...state, amount: action.value };
    case 'currency':
      return { ...state, currency: action.value };
    case 'channel':
      return { ...state, channel: action.value };
    case 'clear':
      return INITIAL_CONTRIBUTION_FORM;
    default:
      return state;
  }
}
