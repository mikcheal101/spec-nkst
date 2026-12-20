// Personal history state: filters, page, per-currency totals from the server,
// and the loading/error surface. A filter change resets to the first page; an
// invalid date range blocks the call until it is fixed. Strict TS: no `any`.

import { useCallback, useEffect, useMemo, useRef, useState, type Dispatch, type SetStateAction } from 'react';

import { listContributions, outcomeMessageOf } from '../api/contributionsApi';
import type { ContributionTransport } from '../api/contributionsApi';
import { HISTORY_DEFAULT_SIZE } from '../api/contributionTypes';
import type { HistoryPage } from '../api/contributionTypes';
import {
  EMPTY_HISTORY_FILTERS,
  activeHistoryFilterCount,
  dateRangeError,
  historyFilterReducer,
  historyQueryOf,
  type HistoryFilterAction,
  type HistoryFilters,
} from '../validation/historyFilters';
import { useMountedRef } from './useMountedRef';

export interface UseContributionHistoryResult {
  readonly filters: HistoryFilters;
  readonly activeCount: number;
  readonly applyFilter: (action: HistoryFilterAction) => void;
  readonly page: number;
  readonly pageData: HistoryPage | null;
  readonly loading: boolean;
  readonly error: string | null;
  readonly rangeError: string | null;
  readonly hasNext: boolean;
  readonly hasPrevious: boolean;
  readonly nextPage: () => void;
  readonly previousPage: () => void;
  readonly reload: () => Promise<void>;
}

interface HistoryState {
  readonly pageData: HistoryPage | null;
  readonly loading: boolean;
  readonly error: string | null;
}

const LOADING: HistoryState = { pageData: null, loading: true, error: null };

interface HistoryLoader {
  readonly state: HistoryState;
  readonly rangeError: string | null;
  readonly reload: () => Promise<void>;
}

/** Loads one page per filter/page change; an invalid range sends nothing. */
function useHistoryLoader(
  client: ContributionTransport,
  filters: HistoryFilters,
  page: number,
): HistoryLoader {
  const [state, setState] = useState<HistoryState>(LOADING);
  const mounted = useMountedRef();
  const requestSeq = useRef(0);
  const rangeError = useMemo(() => dateRangeError(filters), [filters]);
  const reload = useCallback(async (): Promise<void> => {
    if (rangeError !== null) return;
    requestSeq.current += 1;
    const requestId = requestSeq.current;
    setState((current) => ({ ...current, loading: true, error: null }));
    const outcome = await listContributions(client, {
      ...historyQueryOf(filters),
      page,
      size: HISTORY_DEFAULT_SIZE,
    });
    if (!mounted.current || requestId !== requestSeq.current) return;
    if (outcome.kind === 'ok') {
      setState({ pageData: outcome.data, loading: false, error: null });
      return;
    }
    setState({ pageData: null, loading: false, error: outcomeMessageOf(outcome) });
  }, [client, filters, mounted, page, rangeError]);
  useEffect(() => {
    void reload();
  }, [reload]);
  return { state, rangeError, reload };
}

interface HistoryPager {
  readonly hasNext: boolean;
  readonly hasPrevious: boolean;
  readonly nextPage: () => void;
  readonly previousPage: () => void;
}

function useHistoryPager(
  pageData: HistoryPage | null,
  page: number,
  setPage: Dispatch<SetStateAction<number>>,
): HistoryPager {
  const size = pageData?.size ?? HISTORY_DEFAULT_SIZE;
  const hasNext = pageData !== null && (page + 1) * size < pageData.totalItems;
  const hasPrevious = page > 0;
  const nextPage = useCallback((): void => {
    if (hasNext) setPage((current) => current + 1);
  }, [hasNext, setPage]);
  const previousPage = useCallback((): void => {
    if (hasPrevious) setPage((current) => current - 1);
  }, [hasPrevious, setPage]);
  return { hasNext, hasPrevious, nextPage, previousPage };
}

/** Loads one page per filter/page change and exposes paging controls. */
export function useContributionHistory(
  client: ContributionTransport,
): UseContributionHistoryResult {
  const [filters, setFilters] = useState<HistoryFilters>(EMPTY_HISTORY_FILTERS);
  const [page, setPage] = useState(0);
  const loader = useHistoryLoader(client, filters, page);
  const pager = useHistoryPager(loader.state.pageData, page, setPage);
  const applyFilter = useCallback((action: HistoryFilterAction): void => {
    setFilters((current) => historyFilterReducer(current, action));
    setPage(0);
  }, []);
  return { filters, activeCount: activeHistoryFilterCount(filters), applyFilter, page, pageData: loader.state.pageData, loading: loader.state.loading, error: loader.state.error, rangeError: loader.rangeError, ...pager, reload: loader.reload };
}
