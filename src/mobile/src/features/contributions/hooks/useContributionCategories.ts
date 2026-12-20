// Category discovery state: loads active church-scoped categories on mount and
// on demand, keeps loading/error explicit, and drops late responses after
// unmount. Strict TS: no `any`.

import { useCallback, useEffect, useState } from 'react';

import { listCategories, outcomeMessageOf } from '../api/contributionsApi';
import type { ContributionTransport } from '../api/contributionsApi';
import type { ContributionCategory } from '../api/contributionTypes';
import { useMountedRef } from './useMountedRef';

export interface UseContributionCategoriesResult {
  readonly categories: readonly ContributionCategory[];
  readonly loading: boolean;
  readonly error: string | null;
  readonly reload: () => Promise<void>;
}

interface CategoriesState {
  readonly categories: readonly ContributionCategory[];
  readonly loading: boolean;
  readonly error: string | null;
}

const LOADING: CategoriesState = { categories: [], loading: true, error: null };

/** Loads categories once on mount; `reload` retries after a failure. */
export function useContributionCategories(
  client: ContributionTransport,
): UseContributionCategoriesResult {
  const [state, setState] = useState<CategoriesState>(LOADING);
  const mounted = useMountedRef();

  const reload = useCallback(async (): Promise<void> => {
    setState((current) => ({ ...current, loading: true, error: null }));
    const outcome = await listCategories(client);
    if (!mounted.current) return;
    if (outcome.kind === 'ok') {
      setState({ categories: outcome.data, loading: false, error: null });
      return;
    }
    setState({ categories: [], loading: false, error: outcomeMessageOf(outcome) });
  }, [client, mounted]);

  useEffect(() => {
    void reload();
  }, [reload]);

  return { ...state, reload };
}
