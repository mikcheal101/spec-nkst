// Contributions member sheet (Group B shell + 005 + 022): navy amount header,
// fetched fund pills, channel toggle (checkout vs bank transfer), display-only
// One-Time/Recurring control, amount input, and Give. Bank transfer posts with
// `channel: 'bank-transfer'` and shows the gateway virtual account. The outer
// wrapper keeps testID `restricted-content` for the shell verification-gate
// tests, and the tier guard below stays exactly as before.
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS.

import { useMemo } from 'react';

import { TIER_DENIAL_ROUTE } from '../../../security/tierGuard';
import { useTierGuard, type TierGuardState } from '../../../hooks/useTierGuard';
import type { ContributionRequest } from '../api/contributionSubmitState';
import { useContributionSheet } from '../hooks/useContributionSheet';
import {
  useContributionSubmit,
  type ContributionChannel,
  type ContributionCurrency,
  type UseContributionSubmitOptions,
} from '../hooks/useContributionSubmit';
import { ContributionsSheetView, parseAmountMinor } from './ContributionsSheetView';

/** Re-guard input; absent disables redirect without changing the sheet. */
const INERT_GUARD: TierGuardState = {
  principal: null,
  currentRoute: TIER_DENIAL_ROUTE,
  navigate: () => undefined,
};

export interface ContributionsScreenProps {
  /** Lifecycle re-guard; restricted screens re-guard on navigation. */
  readonly guard?: TierGuardState;
  /**
   * Shell-owned gated client (`ApiClient.request`): every category, submit,
   * and receipt call carries `Authorization: Bearer <session-token>` with
   * refresh plus 401 handling. Required so no path can run unauthenticated.
   */
  readonly client: ContributionRequest;
  /** Injectable poll bounds; tests inject tight bounds here. */
  readonly submitOptions?: Omit<UseContributionSubmitOptions, 'client'>;
}

export function ContributionsScreen({ guard, client, submitOptions }: ContributionsScreenProps) {
  useTierGuard(guard ?? INERT_GUARD);
  const hookOptions: UseContributionSubmitOptions = useMemo(
    () => ({ ...submitOptions, client }),
    [client, submitOptions],
  );
  const submission = useContributionSubmit(hookOptions);
  const sheet = useContributionSheet(client);
  const amountMinor = parseAmountMinor(sheet.amountMajor);
  const giveNow = giveNowOf(sheet.categoryId, amountMinor, submission, sheet);
  return (
    <ContributionsSheetView
      amountMajor={sheet.amountMajor}
      amountMinor={amountMinor}
      categories={sheet.categories}
      categoriesError={sheet.categoriesError}
      categoriesLoading={sheet.categoriesLoading}
      categoryId={sheet.categoryId}
      channel={sheet.channel}
      currency={sheet.currency}
      onAmountChange={sheet.setAmountMajor}
      onCategorySelect={sheet.setCategoryId}
      onChannelSelect={sheet.setChannel}
      onCurrencySelect={sheet.setCurrency}
      onGiveNow={giveNow}
      onRetryCategories={() => {
        void sheet.loadCategories();
      }}
      submission={submission}
    />
  );
}

/** Give Now stays inert until a category and a positive amount exist. */
function giveNowOf(
  categoryId: string | null,
  amountMinor: number | null,
  submission: ReturnType<typeof useContributionSubmit>,
  input: { currency: ContributionCurrency; channel: ContributionChannel },
): (() => void) | undefined {
  if (categoryId === null || amountMinor === null || submission.loading) return undefined;
  return () => {
    void submission.submit({ categoryId, amountMinor, currency: input.currency, channel: input.channel });
  };
}
