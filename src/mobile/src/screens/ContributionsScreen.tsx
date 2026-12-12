// Contributions member sheet (Group B shell + 005 + 022): navy amount header,
// fetched fund pills, channel toggle (checkout vs bank transfer), display-only
// One-Time/Recurring control, amount input, and Give. Bank transfer posts with
// `channel: 'bank-transfer'` and shows the gateway virtual account. The outer
// wrapper keeps testID `restricted-content` for the shell verification-gate
// tests, and the tier guard below stays exactly as before.
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS.

import { useCallback, useEffect, useMemo, useState } from 'react';

import { TIER_DENIAL_ROUTE } from '../security/tierGuard';
import { useTierGuard, type TierGuardState } from '../hooks/useTierGuard';
import { fetchCategories, type ContributionCategory } from '../hooks/contributionSubmitApi';
import type { ContributionRequest } from '../hooks/contributionSubmitState';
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

const NETWORK_ERROR_COPY = 'Network unavailable. Check your connection and try again.';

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
  const [categories, setCategories] = useState<readonly ContributionCategory[]>([]);
  const [categoriesLoading, setCategoriesLoading] = useState(true);
  const [categoriesError, setCategoriesError] = useState<string | null>(null);
  const [categoryId, setCategoryId] = useState<string | null>(null);
  const [amountMajor, setAmountMajor] = useState('');
  const [currency, setCurrency] = useState<ContributionCurrency>('NGN');
  const [channel, setChannel] = useState<ContributionChannel>('checkout');

  const loadCategories = useCallback(async (): Promise<void> => {
    setCategoriesLoading(true);
    setCategoriesError(null);
    const outcome = await fetchCategories(client);
    if (outcome.kind === 'categories') {
      setCategories(outcome.categories);
      setCategoryId(outcome.categories[0]?.id ?? null);
    } else {
      setCategories([]);
      setCategoryId(null);
      setCategoriesError(outcome.kind === 'network' ? NETWORK_ERROR_COPY : outcome.message);
    }
    setCategoriesLoading(false);
  }, [client]);

  useEffect(() => {
    void loadCategories();
  }, [loadCategories]);

  const amountMinor = parseAmountMinor(amountMajor);
  const giveNow =
    categoryId !== null && amountMinor !== null && !submission.loading
      ? () => {
          void submission.submit({ categoryId, amountMinor, currency, channel });
        }
      : undefined;

  return (
    <ContributionsSheetView
      amountMajor={amountMajor}
      amountMinor={amountMinor}
      categories={categories}
      categoriesError={categoriesError}
      categoriesLoading={categoriesLoading}
      categoryId={categoryId}
      channel={channel}
      currency={currency}
      onAmountChange={setAmountMajor}
      onCategorySelect={setCategoryId}
      onChannelSelect={setChannel}
      onCurrencySelect={setCurrency}
      onGiveNow={giveNow}
      onRetryCategories={() => {
        void loadCategories();
      }}
      submission={submission}
    />
  );
}
