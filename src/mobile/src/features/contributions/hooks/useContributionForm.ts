// Payment form orchestration: draft state, live validation, the idempotent
// submit, and the dedicated-account follow-up. Checkout ends at the created
// contribution; the dedicated-account path then requests the virtual account
// for that same contribution id. Strict TS: no `any`.

import { useCallback, useMemo, useReducer, useState } from 'react';

import { initiateBankTransfer, outcomeMessageOf } from '../api/contributionsApi';
import type { ContributionTransport } from '../api/contributionsApi';
import type {
  Contribution,
  ContributionChannel,
  ContributionCurrencyCode,
  VirtualAccount,
} from '../api/contributionTypes';
import {
  parseAmountToMinor,
  validateContributionDraft,
  type ContributionDraftErrors,
} from '../validation/contributionValidation';
import { useSubmitContribution, type UseSubmitContributionResult } from './useSubmitContribution';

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
  readonly dismissCheckout: () => void;
  readonly submit: () => Promise<void>;
}

interface TransferSink {
  readonly onAccount: (account: VirtualAccount) => void;
  readonly onError: (message: string) => void;
}

/** Requests dedicated-account details for a bank-transfer intent only. */
async function requestTransfer(
  client: ContributionTransport,
  contribution: Contribution,
  sink: TransferSink,
): Promise<void> {
  if (contribution.channel !== 'DEDICATED_VIRTUAL_ACCOUNT') return;
  const outcome = await initiateBankTransfer(client, contribution.id);
  if (outcome.kind === 'ok') sink.onAccount(outcome.data);
  else sink.onError(outcomeMessageOf(outcome));
}

/** Wires the draft to validation, submit, and the bank-transfer follow-up. */
export function useContributionForm(client: ContributionTransport): UseContributionFormResult {
  const [draft, dispatch] = useReducer(contributionFormReducer, INITIAL_CONTRIBUTION_FORM);
  const submission = useSubmitContribution({ client });
  const [transfer, setTransfer] = useState<VirtualAccount | null>(null);
  const [transferError, setTransferError] = useState<string | null>(null);
  const [checkoutUrl, setCheckoutUrl] = useState<string | null>(null);
  const errors = useMemo(() => validateContributionDraft(draft), [draft]);
  const amountMinor = parseAmountToMinor(draft.amount);
  // A created checkout blocks repeat submits until the member dismisses it,
  // so a second press cannot file a second intent for the same payment.
  const canSubmit = amountMinor !== null && draft.categoryId !== null
    && Object.keys(errors).length === 0 && !submission.submitting && checkoutUrl === null;

  const dismissCheckout = useCallback((): void => setCheckoutUrl(null), []);

  const submit = useCallback(async (): Promise<void> => {
    if (!canSubmit || amountMinor === null || draft.categoryId === null) return;
    setTransfer(null);
    setTransferError(null);
    const created = await submission.submit({ categoryId: draft.categoryId, amountMinor, currency: draft.currency, channel: draft.channel });
    if (created === null) return;
    setCheckoutUrl(created.checkoutUrl);
    await requestTransfer(client, created, { onAccount: setTransfer, onError: setTransferError });
  }, [amountMinor, canSubmit, client, draft, submission]);

  return {
    draft, dispatch, errors, amountMinor, canSubmit, submission,
    transfer, transferError, checkoutUrl, dismissCheckout, submit,
  };
}
