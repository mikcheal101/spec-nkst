// Payment follow-up for the contribution form: the created intent owns the
// form until dismissed, then the dedicated-account details are requested for
// it. Split from `useContributionForm` to keep every file and function inside
// its ceiling. Strict TS: no `any`.

import { useCallback, useReducer } from 'react';

import { initiateBankTransfer, outcomeMessageOf } from '../api/contributionsApi';
import type { ContributionTransport } from '../api/contributionsApi';
import type {
  Contribution,
  ContributionChannel,
  ContributionStatus,
  VirtualAccount,
} from '../api/contributionTypes';
import type { ContributionDraftErrors } from '../validation/contributionValidation';
import type { ContributionFormAction, ContributionFormState } from './contributionFormState';
import type { UseSubmitContributionResult } from './useSubmitContribution';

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
  readonly channel: ContributionChannel | null;
  readonly status: ContributionStatus | null;
}

const NO_PAYMENT: PaymentState = {
  transfer: null,
  transferError: null,
  checkoutUrl: null,
  awaitingPaymentId: null,
  channel: null,
  status: null,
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
        channel: action.contribution.channel,
        status: action.contribution.status,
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

interface SubmitGate {
  readonly amountMinor: number | null;
  readonly draft: ContributionFormState;
  readonly errors: ContributionDraftErrors;
  readonly submission: UseSubmitContributionResult;
  readonly awaitingPaymentId: string | null;
}

/**
 * H1/M7: the created contribution id, not only the checkout URL, blocks a
 * repeat submit, so a null URL can never re-enable the button.
 */
function canSubmitNow(gate: SubmitGate): boolean {
  return (
    gate.amountMinor !== null &&
    gate.draft.categoryId !== null &&
    Object.keys(gate.errors).length === 0 &&
    !gate.submission.submitting &&
    gate.awaitingPaymentId === null
  );
}

interface PaymentFlow {
  readonly transfer: VirtualAccount | null;
  readonly transferError: string | null;
  readonly checkoutUrl: string | null;
  readonly checkoutChannel: ContributionChannel | null;
  readonly checkoutStatus: ContributionStatus | null;
  readonly awaitingPayment: boolean;
  readonly canSubmit: boolean;
  readonly dismissCheckout: () => void;
  readonly submit: () => Promise<void>;
}

/** Public flow shape from the reducer state plus the guarded actions. */
function flowOf(
  payment: PaymentState,
  actions: Pick<PaymentFlow, 'canSubmit' | 'dismissCheckout' | 'submit'>,
): PaymentFlow {
  return {
    transfer: payment.transfer,
    transferError: payment.transferError,
    checkoutUrl: payment.checkoutUrl,
    checkoutChannel: payment.channel,
    checkoutStatus: payment.status,
    awaitingPayment: payment.awaitingPaymentId !== null,
    ...actions,
  };
}

/** Created-intent state plus the guarded submit and its dismiss/reset. */
export function usePaymentFlow(
  client: ContributionTransport,
  draft: ContributionFormState,
  errors: ContributionDraftErrors,
  amountMinor: number | null,
  submission: UseSubmitContributionResult,
  dispatch: (action: ContributionFormAction) => void,
): PaymentFlow {
  const [payment, dispatchPayment] = useReducer(paymentReducer, NO_PAYMENT);
  const canSubmit = canSubmitNow({
    amountMinor,
    draft,
    errors,
    submission,
    awaitingPaymentId: payment.awaitingPaymentId,
  });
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
  return flowOf(payment, { canSubmit, dismissCheckout, submit });
}
