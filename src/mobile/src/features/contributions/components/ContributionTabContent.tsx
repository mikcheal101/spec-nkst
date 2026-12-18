// Tab bodies for the Contributions screen. Give wires the payment form to its
// hooks; History wires the paginated list. Each body stays a thin composition
// so the screen file holds only tab state.
// Strict TS: no `any`.

import type { ReactElement } from 'react';
import { Linking } from 'react-native';

import type { ContributionCategory } from '../api/contributionTypes';
import type { UseContributionCategoriesResult } from '../hooks/useContributionCategories';
import type { UseContributionFormResult } from '../hooks/useContributionForm';
import type { UseContributionHistoryResult } from '../hooks/useContributionHistory';
import { ContributionForm } from './ContributionForm';
import { HistoryList } from './HistoryList';

export interface GiveTabProps {
  readonly form: UseContributionFormResult;
  readonly categories: UseContributionCategoriesResult;
}

/** Payment form bound to the draft, submit, and category hooks. */
export function GiveTab({ form, categories }: GiveTabProps): ReactElement {
  return (
    <ContributionForm
      categories={categories.categories}
      categoriesLoading={categories.loading}
      categoriesError={categories.error}
      onRetryCategories={() => {
        void categories.reload();
      }}
      selectedCategoryId={form.draft.categoryId}
      amount={form.draft.amount}
      currency={form.draft.currency}
      channel={form.draft.channel}
      errors={form.errors}
      onCategory={(value) => form.dispatch({ type: 'category', value })}
      onAmount={(value) => form.dispatch({ type: 'amount', value })}
      onCurrency={(value) => form.dispatch({ type: 'currency', value })}
      onChannel={(value) => form.dispatch({ type: 'channel', value })}
      onSubmit={() => {
        void form.submit();
      }}
      canSubmit={form.canSubmit}
      submitting={form.submission.submitting}
      submissionError={form.submission.error}
      transfer={form.transfer}
      transferError={form.transferError}
      checkoutUrl={form.checkoutUrl}
      onOpenCheckout={() => {
        if (form.checkoutUrl !== null) void Linking.openURL(form.checkoutUrl);
      }}
      onDismissCheckout={form.dismissCheckout}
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
