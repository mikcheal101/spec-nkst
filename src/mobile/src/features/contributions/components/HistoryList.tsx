// Paginated history list (T066): filters, loading/error/empty surfaces,
// per-currency totals, contribution rows, and paging. State comes from the
// history hook; the view only renders it and forwards user intent.
// Strict TS: no `any`.

import type { ReactElement } from 'react';
import { StyleSheet, View } from 'react-native';

import { StatusState } from '../../../components/ui';
import { spacing } from '../../../theme/tokens';
import type { Contribution } from '../api/contributionTypes';
import type { UseContributionHistoryResult } from '../hooks/useContributionHistory';
import { HistoryFilterBar } from './HistoryFilterBar';
import type { CategoryOption } from './HistoryFilterPickers';
import { HistoryPager, HistoryRow, HistoryTotals } from './HistoryListParts';

export interface HistoryListProps {
  readonly history: UseContributionHistoryResult;
  readonly categories: readonly CategoryOption[];
  readonly onOpenReceipt: (id: string) => void;
  readonly testID?: string;
}

interface EntriesProps {
  readonly history: UseContributionHistoryResult;
  readonly items: readonly Contribution[];
  readonly onOpenReceipt: (id: string) => void;
}

/** Totals, rows, and pager for a non-empty page. */
function HistoryEntries({ history, items, onOpenReceipt }: EntriesProps): ReactElement {
  const totalItems = history.pageData?.totalItems ?? 0;
  const size = history.pageData?.size ?? 1;
  const pageCount = Math.max(1, Math.ceil(totalItems / size));
  return (
    <>
      <HistoryTotals totals={history.pageData?.totals ?? {}} />
      {items.map((item) => (
        <HistoryRow key={item.id} item={item} onOpenReceipt={onOpenReceipt} />
      ))}
      <HistoryPager
        page={history.page}
        pageCount={pageCount}
        hasPrevious={history.hasPrevious}
        hasNext={history.hasNext}
        onPrevious={history.previousPage}
        onNext={history.nextPage}
      />
    </>
  );
}

interface SurfaceProps {
  readonly history: UseContributionHistoryResult;
  readonly onOpenReceipt: (id: string) => void;
  readonly testID: string;
}

/** Exactly one surface: loading, error, empty, or the page itself. */
function HistorySurface({ history, onOpenReceipt, testID }: SurfaceProps): ReactElement {
  if (history.loading) {
    return <StatusState state="loading" title="Loading history" testID={`${testID}-loading`} />;
  }
  if (history.error !== null) {
    return (
      <StatusState
        state="error"
        title="History unavailable"
        message={history.error}
        actionLabel="Retry"
        onAction={() => {
          void history.reload();
        }}
        testID={`${testID}-error`}
      />
    );
  }
  const items = history.pageData?.items ?? [];
  if (items.length === 0) {
    return (
      <StatusState
        state="empty"
        title="No contributions yet"
        message="Your giving history appears here."
        testID={`${testID}-empty`}
      />
    );
  }
  return <HistoryEntries history={history} items={items} onOpenReceipt={onOpenReceipt} />;
}

/** One page of history; filters stay visible in every state. */
export function HistoryList({
  history,
  categories,
  onOpenReceipt,
  testID = 'history-list',
}: HistoryListProps): ReactElement {
  return (
    <View testID={testID} style={styles.container}>
      <HistoryFilterBar
        filters={history.filters}
        categories={categories}
        rangeError={history.rangeError}
        activeCount={history.activeCount}
        onFilter={history.applyFilter}
      />
      <HistorySurface history={history} onOpenReceipt={onOpenReceipt} testID={testID} />
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    gap: spacing.control,
  },
});
