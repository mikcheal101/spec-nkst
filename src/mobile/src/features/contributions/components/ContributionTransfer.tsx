// Dedicated-account details for one pending bank transfer. The member sees
// exactly what the server issued: bank, account number, name, and expiry.
// Nothing is editable and no gateway host is ever shown. Strict TS.

import { StyleSheet, Text, View } from 'react-native';

import { colors, radius, spacing, typography } from '../../../theme/tokens';
import type { VirtualAccount } from '../api/contributionTypes';
import { formatTimestamp } from './contributionDisplay';

export interface ContributionTransferProps {
  readonly account: VirtualAccount | null;
}

/** Renders the transfer block, or nothing before an account exists. */
export function ContributionTransfer({ account }: ContributionTransferProps) {
  if (account === null) return null;
  return (
    <View testID="contribution-transfer" style={styles.transfer}>
      <Text style={styles.transferTitle}>Transfer to this account</Text>
      <Text testID="contribution-transfer-bank" style={styles.transferLine}>
        {account.bankName}
      </Text>
      <Text testID="contribution-transfer-number" style={styles.transferNumber}>
        {account.accountNumber}
      </Text>
      <Text testID="contribution-transfer-name" style={styles.transferLine}>
        {account.accountName}
      </Text>
      {account.expiresAt !== null && (
        <Text style={styles.transferHint}>Expires {formatTimestamp(account.expiresAt)}</Text>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  transfer: {
    borderWidth: 1,
    borderColor: colors.accent,
    borderRadius: radius.card,
    backgroundColor: colors.infoBg,
    padding: spacing.group,
    marginBottom: spacing.group,
  },
  transferTitle: {
    fontSize: typography.body,
    fontWeight: 'bold',
    color: colors.info,
    marginBottom: spacing.control,
  },
  transferLine: {
    fontSize: typography.body,
    color: colors.text,
  },
  transferNumber: {
    fontSize: typography.title,
    fontWeight: 'bold',
    color: colors.navy,
    marginVertical: spacing.labelGap,
  },
  transferHint: {
    fontSize: typography.caption,
    color: colors.textSecondary,
    marginTop: spacing.control,
  },
});
