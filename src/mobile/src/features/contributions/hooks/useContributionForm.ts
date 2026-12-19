// Payment form orchestration: draft state, live validation, the idempotent
// submit, and the dedicated-account follow-up. Checkout ends at the created
// contribution; the dedicated-account path then requests the virtual account
// for that same contribution id. The draft reducer lives in
// `contributionFormState` and the payment follow-up in `usePaymentFlow` so
// every file and function stays inside its ceiling. Strict TS: no `any`.

import { useMemo, useReducer } from 'react';

import type { ContributionTransport } from '../api/contributionsApi';
import type {
  ContributionChannel,
  ContributionStatus,
  VirtualAccount,
} from '../api/contributionTypes';
import {
  parseAmountToMinor,
  validateContributionDraft,
  type ContributionDraftErrors,
} from '../validation/contributionValidation';
import {
  INITIAL_CONTRIBUTION_FORM,
  contributionFormReducer,
  type ContributionFormAction,
  type ContributionFormState,
} from './contributionFormState';
import { usePaymentFlow } from './usePaymentFlow';
import { useSubmitContribution, type UseSubmitContributionResult } from './useSubmitContribution';

export interface UseContributionFormResult {
  readonly draft: ContributionFormState;
  readonly dispatch: (action: ContributionFormAction) => void;
  readonly errors: ContributionDraftErrors;
  readonly amountMinor: number | null;
  readonly canSubmit: boolean;
  readonly submission: UseSubmitContributionResult;
  readonly transfer: VirtualAccount | null;
  readonly transferError: string | null;
  readonly checkoutUrl: string | null;
  /** Channel of the created intent; drives the payment follow-up guidance. */
  readonly checkoutChannel: ContributionChannel | null;
  /** Status of the created intent; a settled row asks for no payment. */
  readonly checkoutStatus: ContributionStatus | null;
  /** A contribution exists whose payment is not dismissed yet (H1/M7). */
  readonly awaitingPayment: boolean;
  readonly dismissCheckout: () => void;
  readonly submit: () => Promise<void>;
}

/**
 * Wires the draft to validation, submit, and the bank-transfer follow-up.
 * `categoryCurrencyOf` resolves the selected fund's currency (when known) so
 * a mismatched draft is rejected before the server can 400 it.
 */
export function useContributionForm(
  client: ContributionTransport,
  categoryCurrencyOf: (categoryId: string | null) => string | null = () => null,
): UseContributionFormResult {
  const [draft, dispatch] = useReducer(contributionFormReducer, INITIAL_CONTRIBUTION_FORM);
  const submission = useSubmitContribution({ client });
  const errors = useMemo(
    () => validateContributionDraft(draft, categoryCurrencyOf(draft.categoryId)),
    [draft, categoryCurrencyOf],
  );
  const amountMinor = parseAmountToMinor(draft.amount);
  const payment = usePaymentFlow(client, draft, errors, amountMinor, submission, dispatch);
  return { draft, dispatch, errors, amountMinor, submission, ...payment };
}
