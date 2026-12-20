// Payment form (T065): category discovery, amount, currency, and the two
// payment paths. Checkout settles through the hosted page; the dedicated
// account path shows the bank details the server issued for the intent.
// Validation and transport live in hooks; this view only renders state.
// Strict TS: no `any`.

import type { ReactElement } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { FormField } from '../../../components/ui';
import { colors, radius, spacing, typography } from '../../../theme/tokens';
import type {
  ContributionCategory,
  ContributionChannel,
  ContributionCurrencyCode,
  ContributionStatus,
  VirtualAccount,
} from '../api/contributionTypes';
import { CategoryList } from './CategoryList';
import { ContributionCheckoutAction } from './ContributionCheckoutAction';
import { ContributionTransfer } from './ContributionTransfer';
import { OptionPicker, type PickerOption } from './OptionPicker';

const MIN_TARGET = 44;

// Owner decision: contributions accept NGN only. The legacy currencies stay
// readable in history rows, but they are never offered for a new payment.
const CURRENCY_OPTIONS: readonly PickerOption<ContributionCurrencyCode>[] = [
  { value: 'NGN', label: 'NGN' },
];

const CHANNEL_OPTIONS: readonly PickerOption<ContributionChannel>[] = [
  { value: 'PAYSTACK_CHECKOUT', label: 'Checkout' },
  { value: 'DEDICATED_VIRTUAL_ACCOUNT', label: 'Dedicated account' },
];

interface ContributionFormErrors {
  readonly categoryId?: string;
  readonly amount?: string;
  readonly currency?: string;
  readonly channel?: string;
}

export interface ContributionFormProps {
  readonly categories: readonly ContributionCategory[];
  readonly categoriesLoading?: boolean;
  readonly categoriesError?: string | null;
  readonly onRetryCategories?: () => void;
  readonly selectedCategoryId: string | null;
  readonly amount: string;
  readonly currency: ContributionCurrencyCode;
  readonly channel: ContributionChannel;
  readonly errors?: ContributionFormErrors;
  readonly onCategory: (id: string) => void;
  readonly onAmount: (value: string) => void;
  readonly onCurrency: (value: ContributionCurrencyCode) => void;
  readonly onChannel: (value: ContributionChannel) => void;
  readonly onSubmit: () => void;
  readonly canSubmit: boolean;
  readonly submitting: boolean;
  readonly submissionError?: string | null;
  readonly transfer?: VirtualAccount | null;
  readonly transferError?: string | null;
  readonly checkoutUrl?: string | null;
  readonly checkoutChannel?: ContributionChannel | null;
  readonly checkoutStatus?: ContributionStatus | null;
  readonly awaitingPayment?: boolean;
  readonly checkoutError?: string | null;
  readonly onOpenCheckout?: () => void;
  readonly onDismissCheckout?: () => void;
  readonly testID?: string;
}

const DEFAULT_TEST_ID = 'contribution-form';

/** Alert-role message that renders nothing when absent. */
function FormAlert({ message, testID }: { message: string | null; testID: string }): ReactElement | null {
  if (message === null) return null;
  return (
    <Text testID={testID} style={styles.error} accessibilityRole="alert">
      {message}
    </Text>
  );
}

function CategorySection(props: ContributionFormProps): ReactElement {
  const testID = props.testID ?? DEFAULT_TEST_ID;
  return (
    <>
      <CategoryList
        categories={props.categories}
        selectedId={props.selectedCategoryId}
        onSelect={props.onCategory}
        loading={props.categoriesLoading ?? false}
        error={props.categoriesError ?? null}
        onRetry={props.onRetryCategories}
        testID={`${testID}-categories`}
      />
      <FormAlert message={props.errors?.categoryId ?? null} testID={`${testID}-category-error`} />
    </>
  );
}

function AmountOptions(props: ContributionFormProps): ReactElement {
  const testID = props.testID ?? DEFAULT_TEST_ID;
  return (
    <>
      <FormField
        label="Amount"
        value={props.amount}
        onChangeText={props.onAmount}
        error={props.errors?.amount ?? null}
        keyboardType="decimal-pad"
        placeholder="0.00"
        testID={`${testID}-amount`}
      />
      <OptionPicker
        label="Currency"
        options={CURRENCY_OPTIONS}
        selected={props.currency}
        onSelect={props.onCurrency}
        testID={`${testID}-currency`}
      />
      <OptionPicker
        label="Payment method"
        options={CHANNEL_OPTIONS}
        selected={props.channel}
        onSelect={props.onChannel}
        testID={`${testID}-channel`}
      />
    </>
  );
}

function SubmitButton(props: ContributionFormProps): ReactElement {
  const testID = props.testID ?? DEFAULT_TEST_ID;
  const label = props.submitting ? 'Starting...' : 'Give now';
  return (
    <Pressable
      testID={`${testID}-submit`}
      onPress={props.onSubmit}
      disabled={!props.canSubmit}
      accessibilityRole="button"
      accessibilityLabel={props.submitting ? 'Starting contribution' : 'Give now'}
      accessibilityState={{ disabled: !props.canSubmit }}
      style={[styles.submit, !props.canSubmit && styles.submitDisabled]}
    >
      <Text style={styles.submitText}>{label}</Text>
    </Pressable>
  );
}

/** Checkout follow-up once an intent exists; nothing before that. */
function CheckoutSection(props: ContributionFormProps): ReactElement | null {
  const started = props.checkoutUrl != null || props.awaitingPayment === true;
  if (!started) return null;
  return (
    <ContributionCheckoutAction
      url={props.checkoutUrl ?? null}
      channel={props.checkoutChannel ?? null}
      status={props.checkoutStatus ?? null}
      onOpen={props.onOpenCheckout}
      onDismiss={props.onDismissCheckout}
    />
  );
}

/** One contribution form; every value and callback comes from a hook. */
export function ContributionForm(props: ContributionFormProps): ReactElement {
  return (
    <View testID={props.testID ?? DEFAULT_TEST_ID}>
      <CategorySection {...props} />
      <AmountOptions {...props} />
      <FormAlert message={props.submissionError ?? null} testID="contribution-form-submit-error" />
      <CheckoutSection {...props} />
      <FormAlert message={props.checkoutError ?? null} testID="contribution-form-checkout-error" />
      <ContributionTransfer account={props.transfer ?? null} />
      <FormAlert message={props.transferError ?? null} testID="contribution-form-transfer-error" />
      <SubmitButton {...props} />
    </View>
  );
}

const styles = StyleSheet.create({
  error: { fontSize: typography.caption, color: colors.error, marginBottom: spacing.control },
  submit: { minHeight: MIN_TARGET, minWidth: MIN_TARGET, alignItems: 'center', justifyContent: 'center', borderRadius: radius.control, backgroundColor: colors.accent, paddingHorizontal: spacing.button },
  submitDisabled: { backgroundColor: colors.line },
  submitText: { fontSize: typography.body, fontWeight: 'bold', color: colors.onPrimary },
});
