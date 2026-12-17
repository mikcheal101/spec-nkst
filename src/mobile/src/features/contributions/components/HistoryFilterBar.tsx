// History filter bar: the pill dimensions plus the date range. The range
// message renders as an alert and blocks the history call upstream.
// Strict TS: no `any`.

import type { ReactElement } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { FormField } from '../../../components/ui';
import { colors, spacing, typography } from '../../../theme/tokens';
import type { HistoryFilterAction, HistoryFilters } from '../validation/historyFilters';
import { HistoryFilterPickers, type CategoryOption } from './HistoryFilterPickers';

interface DateRangeFieldsProps {
  readonly filters: HistoryFilters;
  readonly onFilter: (action: HistoryFilterAction) => void;
  readonly testID: string;
}

function DateRangeFields({ filters, onFilter, testID }: DateRangeFieldsProps): ReactElement {
  return (
    <View style={styles.dates}>
      <View style={styles.dateField}>
        <FormField
          label="From"
          value={filters.from}
          onChangeText={(value) => onFilter({ type: 'from', value })}
          placeholder="YYYY-MM-DD"
          testID={`${testID}-from`}
        />
      </View>
      <View style={styles.dateField}>
        <FormField
          label="To"
          value={filters.to}
          onChangeText={(value) => onFilter({ type: 'to', value })}
          placeholder="YYYY-MM-DD"
          testID={`${testID}-to`}
        />
      </View>
    </View>
  );
}

function RangeAlert({ message, testID }: { message: string | null; testID: string }): ReactElement | null {
  if (message === null) return null;
  return (
    <Text testID={`${testID}-range-error`} style={styles.error} accessibilityRole="alert">
      {message}
    </Text>
  );
}

function ClearFilters({
  count,
  onFilter,
  testID,
}: {
  readonly count: number;
  readonly onFilter: (action: HistoryFilterAction) => void;
  readonly testID: string;
}): ReactElement | null {
  if (count === 0) return null;
  return (
    <Pressable
      testID={`${testID}-clear`}
      onPress={() => onFilter({ type: 'clear' })}
      accessibilityRole="button"
      accessibilityLabel="Clear filters"
      style={styles.clear}
    >
      <Text style={styles.clearText}>Clear filters ({count})</Text>
    </Pressable>
  );
}

export interface HistoryFilterBarProps {
  readonly filters: HistoryFilters;
  readonly categories: readonly CategoryOption[];
  readonly rangeError: string | null;
  readonly activeCount: number;
  readonly onFilter: (action: HistoryFilterAction) => void;
  readonly testID?: string;
}

export function HistoryFilterBar({
  filters,
  categories,
  rangeError,
  activeCount,
  onFilter,
  testID = 'history-filters',
}: HistoryFilterBarProps): ReactElement {
  return (
    <View testID={testID}>
      <HistoryFilterPickers
        filters={filters}
        categories={categories}
        onFilter={onFilter}
        testID={testID}
      />
      <DateRangeFields filters={filters} onFilter={onFilter} testID={testID} />
      <RangeAlert message={rangeError} testID={testID} />
      <ClearFilters count={activeCount} onFilter={onFilter} testID={testID} />
    </View>
  );
}

const styles = StyleSheet.create({
  dates: { flexDirection: 'row', gap: spacing.control },
  dateField: { flex: 1 },
  error: { fontSize: typography.caption, color: colors.error, marginBottom: spacing.control },
  clear: { minHeight: 44, justifyContent: 'center' },
  clearText: { fontSize: typography.caption, color: colors.accent, fontWeight: 'bold' },
});
