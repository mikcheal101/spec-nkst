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
import { styles } from './ContributionsSheet.styles';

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
      <CheckoutAmountField value={amountMajor} label={amountLabel} onChange={onAmountChange} />
      <GiveNowButton disabled={giveDisabled} loading={submission.loading} onPress={onGiveNow} />
      <SubmissionMessages submission={submission} />
      {channel === 'bank-transfer' && submission.transfer !== null ? (
        <TransferDetails
          transfer={submission.transfer}
          formatAmount={formatAmount}
        />
      ) : null}
      {submission.receipt !== null && submission.phase === 'settled' ? (
        <Text testID="contributions-receipt" style={styles.gateCopy}>
          {formatAmount(submission.receipt.amountMinor, submission.receipt.currency)}
        </Text>
      ) : null}
    </>
  );
}

interface AmountFieldProps {
  value: string;
  label: string;
  onChange: (value: string) => void;
}

function CheckoutAmountField({ value, label, onChange }: AmountFieldProps) {
  return (
    <>
      <Text style={styles.amountLabel}>{label}</Text>
      <TextInput
        testID="contributions-amount-input"
        style={styles.amountInput}
        value={value}
        onChangeText={onChange}
        keyboardType="decimal-pad"
        placeholder="0.00"
        accessibilityLabel={label}
      />
    </>
  );
}

function GiveNowButton({
  disabled,
  loading,
  onPress,
}: {
  disabled: boolean;
  loading: boolean;
  onPress?: () => void;
}) {
  return (
    <Pressable
      testID="contributions-give-now"
      style={[styles.giveNow, disabled ? styles.giveNowDisabled : null]}
      onPress={onPress}
      disabled={disabled}
      accessibilityRole="button"
      accessibilityLabel={GIVE_NOW_COPY}
      accessibilityState={{ busy: loading, disabled }}
    >
      <Text style={styles.giveNowText}>{loading ? PROCESSING_COPY : GIVE_NOW_COPY}</Text>
    </Pressable>
  );
}

function SubmissionMessages({ submission }: { submission: UseContributionSubmitResult }) {
  return (
    <>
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
    </>
  );
}

function TransferDetails({
  transfer,
  formatAmount,
}: {
  transfer: NonNullable<UseContributionSubmitResult['transfer']>;
  formatAmount: (amountMinor: number, currency: string) => string;
}) {
  return (
    <View testID="contributions-transfer">
      <Text testID="contributions-transfer-account">{transfer.accountNumber}</Text>
      <Text testID="contributions-transfer-bank">{transfer.bankName}</Text>
      <Text testID="contributions-transfer-amount">
        {formatAmount(transfer.amountMinor, transfer.currency)}
      </Text>
      <Text testID="contributions-transfer-reference">{transfer.reference}</Text>
      <Text testID="contributions-transfer-expiry">{transfer.expiresAt ?? 'Valid for 24 hours'}</Text>
    </View>
  );
}
