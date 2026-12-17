// Presentational pieces of the receipt detail: summary, share feedback, and
// the action row. Styles stay with the views that use them.
// Strict TS: no `any`.

import type { ReactElement, ReactNode } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { Badge } from '../../../components/ui';
import { colors, radius, spacing, typography } from '../../../theme/tokens';
import type { Receipt } from '../api/contributionTypes';
import { formatMinor, formatTimestamp } from './contributionDisplay';

const MIN_TARGET = 44;

export type ShareState = 'idle' | 'shared' | 'dismissed' | 'error';

/** Bordered receipt card; owns the shared card style. */
export function ReceiptCard({ testID, children }: { readonly testID: string; readonly children: ReactNode }): ReactElement {
  return (
    <View testID={testID} style={receiptStyles.card}>
      {children}
    </View>
  );
}

const SHARE_MESSAGES: Record<Exclude<ShareState, 'idle'>, string> = {
  shared: 'Receipt shared.',
  dismissed: 'Share cancelled.',
  error: 'Could not share the receipt. Try again.',
};

/** Amount, reference, and settlement time of one settled receipt. */
export function ReceiptSummary({ receipt }: { readonly receipt: Receipt }): ReactElement {
  return (
    <>
      <View style={receiptStyles.header}>
        <Text style={receiptStyles.title}>Receipt</Text>
        <Badge label="Settled" tone="success" testID="receipt-status" />
      </View>
      <Text style={receiptStyles.amount}>{formatMinor(receipt.amountMinor, receipt.currency)}</Text>
      <Text style={receiptStyles.reference}>{receipt.reference}</Text>
      <Text testID="receipt-settled-at" style={receiptStyles.meta}>
        Settled {formatTimestamp(receipt.settledAt)}
      </Text>
    </>
  );
}

/** Polite share feedback; renders nothing while idle. */
export function ShareStatus({ state }: { readonly state: ShareState }): ReactElement | null {
  if (state === 'idle') return null;
  return (
    <Text
      testID="receipt-share-status"
      style={state === 'error' ? receiptStyles.error : receiptStyles.meta}
      accessibilityLiveRegion="polite"
    >
      {SHARE_MESSAGES[state]}
    </Text>
  );
}

export interface ReceiptActionsProps {
  readonly onShare: () => void;
  readonly onClose: (() => void) | undefined;
}

/** Share is always present; close appears when the parent can dismiss. */
export function ReceiptActions({ onShare, onClose }: ReceiptActionsProps): ReactElement {
  return (
    <View style={receiptStyles.actions}>
      <Pressable
        testID="receipt-share"
        onPress={onShare}
        accessibilityRole="button"
        accessibilityLabel="Share receipt"
        style={receiptStyles.primary}
      >
        <Text style={receiptStyles.primaryText}>Share receipt</Text>
      </Pressable>
      {onClose !== undefined && (
        <Pressable
          testID="receipt-close"
          onPress={onClose}
          accessibilityRole="button"
          accessibilityLabel="Close receipt"
          style={receiptStyles.secondary}
        >
          <Text style={receiptStyles.secondaryText}>Close</Text>
        </Pressable>
      )}
    </View>
  );
}

const receiptStyles = StyleSheet.create({
  card: {
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: radius.card,
    backgroundColor: colors.surface,
    padding: spacing.group,
  },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
  },
  title: {
    fontSize: typography.message,
    fontWeight: 'bold',
    color: colors.text,
  },
  amount: {
    fontSize: typography.title,
    fontWeight: 'bold',
    color: colors.navy,
    marginTop: spacing.control,
  },
  reference: {
    fontSize: typography.body,
    color: colors.text,
  },
  meta: {
    fontSize: typography.caption,
    color: colors.textSecondary,
    marginTop: spacing.labelGap,
  },
  error: {
    fontSize: typography.caption,
    color: colors.error,
    marginTop: spacing.labelGap,
  },
  actions: {
    flexDirection: 'row',
    gap: spacing.control,
    marginTop: spacing.group,
  },
  primary: {
    minHeight: MIN_TARGET,
    minWidth: MIN_TARGET,
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radius.control,
    backgroundColor: colors.accent,
    paddingHorizontal: spacing.button,
  },
  primaryText: {
    fontSize: typography.body,
    fontWeight: 'bold',
    color: colors.onPrimary,
  },
  secondary: {
    minHeight: MIN_TARGET,
    minWidth: MIN_TARGET,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radius.control,
    borderWidth: 1,
    borderColor: colors.line,
    paddingHorizontal: spacing.button,
  },
  secondaryText: {
    fontSize: typography.body,
    color: colors.text,
  },
});
