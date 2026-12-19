// Presentational pieces of the history list: one contribution row, the
// per-currency totals block, and the pager. Money is never summed across
// currencies; each total line keeps its own currency. Strict TS: no `any`.

import type { ReactElement } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { Badge } from '../../../components/ui';
import { colors, radius, spacing, typography } from '../../../theme/tokens';
import type { Contribution } from '../api/contributionTypes';
import {
  formatMinor,
  formatTimestamp,
  referenceOf,
  statusLabelOf,
  statusToneOf,
  totalLinesOf,
} from './contributionDisplay';

export interface HistoryRowProps {
  readonly item: Contribution;
  readonly onOpenReceipt: (id: string) => void;
}

/** One history entry: amount, status badge, reference, timestamp, receipt. */
export function HistoryRow({ item, onOpenReceipt }: HistoryRowProps) {
  const settled = item.status === 'SETTLED';
  return (
    <View testID={`history-item-${item.id}`} style={styles.row}>
      <View style={styles.rowTop}>
        <Text style={styles.amount}>{formatMinor(item.amountMinor, item.currency)}</Text>
        <Badge
          label={statusLabelOf(item.status)}
          tone={statusToneOf(item.status)}
          testID={`history-status-${item.id}`}
        />
      </View>
      <Text style={styles.meta}>Ref {referenceOf(item)}</Text>
      <Text style={styles.meta}>{formatTimestamp(item.createdAt)}</Text>
      {settled ? (
        <Pressable
          testID={`history-receipt-${item.id}`}
          onPress={() => onOpenReceipt(item.id)}
          accessibilityRole="button"
          accessibilityLabel="View receipt"
          style={styles.receiptAction}
        >
          <Text style={styles.receiptText}>View receipt</Text>
        </Pressable>
      ) : (
        <Text style={styles.meta}>Receipt available after settlement.</Text>
      )}
    </View>
  );
}

/** One line per currency; entries never combine. */
export function HistoryTotals({ totals }: { totals: Readonly<Record<string, number>> }) {
  const lines = totalLinesOf(totals);
  if (lines.length === 0) return null;
  return (
    <View testID="history-totals" style={styles.totals}>
      <Text style={styles.totalsTitle}>Totals</Text>
      {lines.map((line) => (
        <Text key={line} style={styles.totalLine}>
          {line}
        </Text>
      ))}
    </View>
  );
}

export interface HistoryPagerProps {
  readonly page: number;
  readonly pageCount: number;
  readonly hasPrevious: boolean;
  readonly hasNext: boolean;
  readonly onPrevious: () => void;
  readonly onNext: () => void;
}

function PageButton({
  label,
  disabled,
  onPress,
  testID,
}: {
  readonly label: string;
  readonly disabled: boolean;
  readonly onPress: () => void;
  readonly testID: string;
}): ReactElement {
  return (
    <Pressable
      testID={testID}
      onPress={onPress}
      disabled={disabled}
      accessibilityRole="button"
      accessibilityLabel={label}
      accessibilityState={{ disabled }}
      style={[styles.pageButton, disabled && styles.pageButtonDisabled]}
    >
      <Text style={styles.pageText}>{label}</Text>
    </Pressable>
  );
}

/** Previous/next controls with an explicit page readout. */
export function HistoryPager({
  page,
  pageCount,
  hasPrevious,
  hasNext,
  onPrevious,
  onNext,
}: HistoryPagerProps): ReactElement {
  return (
    <View style={styles.pager}>
      <PageButton
        label="Previous"
        disabled={!hasPrevious}
        onPress={onPrevious}
        testID="history-previous"
      />
      <Text testID="history-page" style={styles.meta}>
        Page {page + 1} of {pageCount}
      </Text>
      <PageButton label="Next" disabled={!hasNext} onPress={onNext} testID="history-next" />
    </View>
  );
}

const styles = StyleSheet.create({
  row: { borderWidth: 1, borderColor: colors.line, borderRadius: radius.card, backgroundColor: colors.surface, padding: spacing.group, marginBottom: spacing.control },
  rowTop: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: spacing.control },
  amount: { flexShrink: 1, fontSize: typography.message, fontWeight: 'bold', color: colors.text },
  meta: { fontSize: typography.caption, color: colors.textSecondary, marginTop: spacing.labelGap },
  receiptAction: { minHeight: 44, justifyContent: 'center' },
  receiptText: { fontSize: typography.caption, color: colors.accent, fontWeight: 'bold' },
  totals: { borderRadius: radius.control, backgroundColor: colors.surfaceMuted, padding: spacing.control, marginBottom: spacing.group },
  totalsTitle: { fontSize: typography.caption, fontWeight: 'bold', color: colors.text },
  totalLine: { fontSize: typography.body, color: colors.text },
  pager: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: spacing.control },
  pageButton: { minHeight: 44, minWidth: 44, justifyContent: 'center', alignItems: 'center', borderRadius: radius.control, backgroundColor: colors.accent, paddingHorizontal: spacing.button },
  pageButtonDisabled: { backgroundColor: colors.line },
  pageText: { fontSize: typography.caption, color: colors.onPrimary, fontWeight: 'bold' },
});
