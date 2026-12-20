// Legacy sheet inputs plus the category loader (028-platform-stabilization
// T112: extracted from the sheet screen so views stay headless of transport).
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { useCallback, useEffect, useState } from 'react';

import { fetchCategories, type ContributionCategory } from '../api/contributionSubmitApi';
import type {
  ContributionChannel,
  ContributionCurrency,
} from './useContributionSubmit';
import type { ContributionRequest } from '../api/contributionSubmitState';

const NETWORK_ERROR_COPY = 'Network unavailable. Check your connection and try again.';

export interface ContributionSheet {
  readonly categories: readonly ContributionCategory[];
  readonly categoriesLoading: boolean;
  readonly categoriesError: string | null;
  readonly categoryId: string | null;
  readonly amountMajor: string;
  readonly currency: ContributionCurrency;
  readonly channel: ContributionChannel;
  readonly setCategoryId: (id: string | null) => void;
  readonly setAmountMajor: (value: string) => void;
  readonly setCurrency: (currency: ContributionCurrency) => void;
  readonly setChannel: (channel: ContributionChannel) => void;
  readonly loadCategories: () => Promise<void>;
}

/** Sheet inputs plus the category loader shared by mount and retry. */
export function useContributionSheet(client: ContributionRequest): ContributionSheet {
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

  return {
    categories, categoriesLoading, categoriesError, categoryId, amountMajor, currency, channel,
    setCategoryId, setAmountMajor, setCurrency, setChannel, loadCategories,
  };
}
