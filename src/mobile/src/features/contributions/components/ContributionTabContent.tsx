// Tab bodies for the Contributions screen. Give wires the payment form to its
// hooks; History wires the paginated list. Each body stays a thin composition
// so the screen file holds only tab state.
// Strict TS: no `any`.

import { useCallback, useState, type ReactElement } from 'react';
import { Linking } from 'react-native';

import type { ContributionCategory } from '../api/contributionTypes';
import type { UseContributionCategoriesResult } from '../hooks/useContributionCategories';
import type { UseContributionFormResult } from '../hooks/useContributionForm';
import type { UseContributionHistoryResult } from '../hooks/useContributionHistory';
import { ContributionForm, type ContributionFormProps } from './ContributionForm';
import { HistoryList } from './HistoryList';

const UNSAFE_CHECKOUT_MESSAGE = 'Checkout link is not secure. Start the payment again from the app.';
const OPEN_CHECKOUT_FAILED_MESSAGE = 'Could not open the checkout page. Try again.';

export interface GiveTabProps {
  readonly form: UseContributionFormResult;
  readonly categories: UseContributionCategoriesResult;
}

/** Only an absolute https URL may reach the platform opener. */
export function isSafeCheckoutUrl(url: string): boolean {
  return url.startsWith('https://') && url.length > 'https://'.length;
}

interface CheckoutFailure {
  readonly url: string | null;
  readonly message: string;
}

interface CheckoutOpener {
  readonly open: () => void;
  readonly dismiss: () => void;
  readonly error: string | null;
}

/**
 * Opens the hosted checkout with scheme validation and a visible failure.
 * The failure is keyed by the URL that produced it, so a changed link (or a
 * dismissed checkout) never shows a stale error; dismiss also clears it.
 */
function useCheckoutOpener(url: string | null, onDismiss?: () => void): CheckoutOpener {
  const [failure, setFailure] = useState<CheckoutFailure | null>(null);
  const error = failure !== null && failure.url === url ? failure.message : null;
  const open = useCallback((): void => {
    if (url === null) return;
    if (!isSafeCheckoutUrl(url)) {
      setFailure({ url, message: UNSAFE_CHECKOUT_MESSAGE });
      return;
    }
    setFailure(null);
    Linking.openURL(url).catch(() => setFailure({ url, message: OPEN_CHECKOUT_FAILED_MESSAGE }));
  }, [url]);
  const dismiss = useCallback((): void => {
    setFailure(null);
    onDismiss?.();
  }, [onDismiss]);
  return { open, dismiss, error };
}

/** Every form prop except the checkout-opener slot. */
function giveFormProps(
  form: UseContributionFormResult,
  categories: UseContributionCategoriesResult,
): ContributionFormProps {
  return {
    categories: categories.categories,
    categoriesLoading: categories.loading,
    categoriesError: categories.error,
    onRetryCategories: () => {
      void categories.reload();
    },
    selectedCategoryId: form.draft.categoryId,
    amount: form.draft.amount,
    currency: form.draft.currency,
    channel: form.draft.channel,
    errors: form.errors,
    onCategory: (value) => form.dispatch({ type: 'category', value }),
    onAmount: (value) => form.dispatch({ type: 'amount', value }),
    onCurrency: (value) => form.dispatch({ type: 'currency', value }),
    onChannel: (value) => form.dispatch({ type: 'channel', value }),
    onSubmit: () => {
      void form.submit();
    },
    canSubmit: form.canSubmit,
    submitting: form.submission.submitting,
    submissionError: form.submission.error,
    transfer: form.transfer,
    transferError: form.transferError,
    checkoutUrl: form.checkoutUrl,
    checkoutChannel: form.checkoutChannel,
    checkoutStatus: form.checkoutStatus,
    awaitingPayment: form.awaitingPayment,
    onDismissCheckout: form.dismissCheckout,
  };
}

/** Payment form bound to the draft, submit, and category hooks. */
export function GiveTab({ form, categories }: GiveTabProps): ReactElement {
  const checkout = useCheckoutOpener(form.checkoutUrl, form.dismissCheckout);
  return (
    <ContributionForm
      {...giveFormProps(form, categories)}
      onOpenCheckout={checkout.open}
      onDismissCheckout={checkout.dismiss}
      checkoutError={checkout.error}
    />
  );
}

export interface HistoryTabProps {
  readonly history: UseContributionHistoryResult;
  readonly categories: readonly ContributionCategory[];
  readonly onOpenReceipt: (id: string) => void;
}

/** History list bound to the filter and paging hook. */
export function HistoryTab({ history, categories, onOpenReceipt }: HistoryTabProps): ReactElement {
  return <HistoryList history={history} categories={categories} onOpenReceipt={onOpenReceipt} />;
}
