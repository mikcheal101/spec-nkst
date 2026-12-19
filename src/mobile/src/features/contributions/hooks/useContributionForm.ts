// Payment form orchestration: draft state, live validation, the idempotent
// submit, and the dedicated-account follow-up. Checkout ends at the created
// contribution; the dedicated-account path then requests the virtual account
// for that same contribution id. Strict TS: no `any`.

import { useCallback, useMemo, useReducer } from 'react';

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
  /** A contribution exists whose payment is not dismissed yet (H1/M7). */
  readonly awaitingPayment: boolean;
  readonly dismissCheckout: () => void;
  readonly submit: () => Promise<void>;
}

interface TransferSink {
  readonly onAccount: (account: VirtualAccount) => void;
  readonly onError: (message: string) => void;
}

/**
 * Requests dedicated-account details for a bank-transfer intent only. M4:
 * the requested draft channel decides, not the row the server echoed back.
 */
async function requestTransfer(
  client: ContributionTransport,
  contributionId: string,
  requestedChannel: ContributionChannel,
  sink: TransferSink,
): Promise<void> {
  if (requestedChannel !== 'DEDICATED_VIRTUAL_ACCOUNT') return;
  const outcome = await initiateBankTransfer(client, contributionId);
  if (outcome.kind === 'ok') sink.onAccount(outcome.data);
  else sink.onError(outcomeMessageOf(outcome));
}

interface PaymentState {
  readonly transfer: VirtualAccount | null;
  readonly transferError: string | null;
  readonly checkoutUrl: string | null;
  readonly awaitingPaymentId: string | null;
}

const NO_PAYMENT: PaymentState = {
  transfer: null,
  transferError: null,
  checkoutUrl: null,
  awaitingPaymentId: null,
};

type PaymentAction =
  | { readonly type: 'begin' }
  | { readonly type: 'created'; readonly contribution: Contribution }
  | { readonly type: 'transfer'; readonly account: VirtualAccount }
  | { readonly type: 'transferError'; readonly message: string }
  | { readonly type: 'dismiss' };

/** Payment follow-up state; a created intent owns the form until dismissed. */
export function paymentReducer(state: PaymentState, action: PaymentAction): PaymentState {
  switch (action.type) {
    case 'begin':
      return { ...state, transfer: null, transferError: null };
    case 'created':
      return {
        ...state,
        awaitingPaymentId: action.contribution.id,
        checkoutUrl: action.contribution.checkoutUrl,
      };
    case 'transfer':
      return { ...state, transfer: action.account };
    case 'transferError':
      return { ...state, transferError: action.message };
    case 'dismiss':
      return NO_PAYMENT;
    default:
      return state;
  }
}

interface FileArgs {
  readonly client: ContributionTransport;
  readonly draft: ContributionFormState;
  readonly amountMinor: number;
  readonly submission: UseSubmitContributionResult;
  readonly dispatchPayment: (action: PaymentAction) => void;
  readonly clearDraft: () => void;
}

/** Files one intent, records it as awaiting payment, then polls its channel. */
async function fileContribution(args: FileArgs): Promise<void> {
  const created = await args.submission.submit({
    categoryId: args.draft.categoryId ?? '',
    amountMinor: args.amountMinor,
    currency: args.draft.currency,
    channel: args.draft.channel,
  });
  if (created === null) return;
  args.dispatchPayment({ type: 'created', contribution: created });
  args.clearDraft();
  await requestTransfer(args.client, created.id, args.draft.channel, {
    onAccount: (account) => args.dispatchPayment({ type: 'transfer', account }),
    onError: (message) => args.dispatchPayment({ type: 'transferError', message }),
  });
}

interface PaymentFlow {
  readonly transfer: VirtualAccount | null;
  readonly transferError: string | null;
  readonly checkoutUrl: string | null;
  readonly awaitingPayment: boolean;
  readonly canSubmit: boolean;
  readonly dismissCheckout: () => void;
  readonly submit: () => Promise<void>;
}

/** Created-intent state plus the guarded submit and its dismiss/reset. */
function usePaymentFlow(
  client: ContributionTransport,
  draft: ContributionFormState,
  errors: ContributionDraftErrors,
  amountMinor: number | null,
  submission: UseSubmitContributionResult,
  dispatch: (action: ContributionFormAction) => void,
): PaymentFlow {
  const [payment, dispatchPayment] = useReducer(paymentReducer, NO_PAYMENT);
  // H1/M7: the created contribution id, not only the checkout URL, blocks a
  // repeat submit, so a null URL can never re-enable the button.
  const canSubmit =
    amountMinor !== null && draft.categoryId !== null &&
    Object.keys(errors).length === 0 &&
    !submission.submitting &&
    payment.awaitingPaymentId === null;
  const dismissCheckout = useCallback((): void => {
    dispatchPayment({ type: 'dismiss' });
    submission.reset();
  }, [submission]);
  const submit = useCallback(async (): Promise<void> => {
    if (!canSubmit || amountMinor === null) return;
    dispatchPayment({ type: 'begin' });
    await fileContribution({
      client, draft, amountMinor, submission, dispatchPayment,
      clearDraft: () => dispatch({ type: 'clear' }),
    });
  }, [amountMinor, canSubmit, client, dispatch, draft, submission]);
  return {
    transfer: payment.transfer, transferError: payment.transferError,
    checkoutUrl: payment.checkoutUrl,
    awaitingPayment: payment.awaitingPaymentId !== null,
    canSubmit,
    dismissCheckout,
    submit,
  };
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
