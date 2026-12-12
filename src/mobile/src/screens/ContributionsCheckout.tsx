// Checkout controls for the contributions sheet: the major-unit amount input,
// Give Now, and the submission status/error/transfer/receipt blocks.
// Presentational only; state lives in ContributionsScreen.
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { Pressable, Text, TextInput, View } from 'react-native';

import type {
  ContributionChannel,
  ContributionCurrency,
  UseContributionSubmitResult,
} from '../hooks/useContributionSubmit';
import { styles } from './ContributionsScreen.styles';

const GIVE_NOW_COPY = 'Give Now';
const PROCESSING_COPY = 'Processing…';
const AMOUNT_LABEL = 'Amount';

export interface ContributionsCheckoutProps {
  readonly amountMajor: string;
  readonly channel: ContributionChannel;
  readonly currency: ContributionCurrency;
  readonly formatAmount: (amountMinor: number, currency: string) => string;
  readonly onAmountChange: (value: string) => void;
  readonly onGiveNow?: () => void;
  readonly submission: UseContributionSubmitResult;
}

export function ContributionsCheckout({
  amountMajor,
  channel,
  currency,
  formatAmount,
  onAmountChange,
  onGiveNow,
  submission,
}: ContributionsCheckoutProps) {
  const giveDisabled = onGiveNow === undefined;
  const amountLabel = `${AMOUNT_LABEL} in ${currency}`;
  return (
    <>
      <Text style={styles.amountLabel}>{amountLabel}</Text>
      <TextInput
        testID="contributions-amount-input"
        style={styles.amountInput}
        value={amountMajor}
        onChangeText={onAmountChange}
        keyboardType="decimal-pad"
        placeholder="0.00"
        accessibilityLabel={amountLabel}
      />
      <Pressable
        testID="contributions-give-now"
        style={[styles.giveNow, giveDisabled ? styles.giveNowDisabled : null]}
        onPress={onGiveNow}
        disabled={giveDisabled}
        accessibilityRole="button"
        accessibilityLabel={GIVE_NOW_COPY}
        accessibilityState={{ busy: submission.loading, disabled: giveDisabled }}
      >
        <Text style={styles.giveNowText}>{submission.loading ? PROCESSING_COPY : GIVE_NOW_COPY}</Text>
      </Pressable>
      {submission.phase !== 'idle' ? (
        <Text testID="contributions-status" style={styles.gateCopy}>
          {submission.phase}
        </Text>
      ) : null}
      {submission.error !== null ? (
        <Text
          testID="contributions-error"
          style={styles.gateCopy}
          accessibilityRole="alert"
          accessibilityLiveRegion="polite"
        >
          {submission.error}
        </Text>
      ) : null}
      {channel === 'bank-transfer' && submission.transfer !== null ? (
        <View testID="contributions-transfer">
          <Text testID="contributions-transfer-account">{submission.transfer.accountNumber}</Text>
          <Text testID="contributions-transfer-bank">{submission.transfer.bankName}</Text>
          <Text testID="contributions-transfer-amount">
            {formatAmount(submission.transfer.amountMinor, submission.transfer.currency)}
          </Text>
          <Text testID="contributions-transfer-reference">{submission.transfer.reference}</Text>
          <Text testID="contributions-transfer-expiry">{submission.transfer.expiresAt ?? 'Valid for 24 hours'}</Text>
        </View>
      ) : null}
      {submission.receipt !== null && submission.phase === 'settled' ? (
        <Text testID="contributions-receipt" style={styles.gateCopy}>
          {formatAmount(submission.receipt.amountMinor, submission.receipt.currency)}
        </Text>
      ) : null}
    </>
  );
}
