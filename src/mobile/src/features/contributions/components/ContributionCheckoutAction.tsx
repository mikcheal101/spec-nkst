import type { ReactElement } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { colors, radius, spacing, typography } from '../../../theme/tokens';
import type {
  ContributionChannel,
  ContributionStatus,
} from '../api/contributionTypes';

const MIN_TARGET = 44;

const CHECKOUT_MESSAGE = 'Contribution started. Open the secure checkout to pay.';
const TRANSFER_MESSAGE =
  'Contribution started. Transfer to the account below to complete your payment.';
const SETTLED_MESSAGE = 'Contribution settled. No payment is needed.';

export interface ContributionCheckoutActionProps {
  /** Hosted checkout URL; null while a payment is awaiting without a link. */
  readonly url: string | null;
  /** Channel of the created intent; bank transfers get transfer guidance. */
  readonly channel?: ContributionChannel | null;
  /** Status of the created intent; a settled row asks for no payment. */
  readonly status?: ContributionStatus | null;
  readonly onOpen?: () => void;
  readonly onDismiss?: () => void;
}

/** Follow-up guidance that matches how the created intent settles. */
export function checkoutMessageOf(
  channel: ContributionChannel | null,
  status: ContributionStatus | null,
): string {
  if (status === 'SETTLED') return SETTLED_MESSAGE;
  if (channel === 'DEDICATED_VIRTUAL_ACCOUNT') return TRANSFER_MESSAGE;
  return CHECKOUT_MESSAGE;
}

/** Hosted-checkout link and open control; nothing without a URL. */
function CheckoutLink({
  url,
  onOpen,
}: {
  readonly url: string | null;
  readonly onOpen?: () => void;
}): ReactElement | null {
  if (url === null) return null;
  return (
    <>
      <Text numberOfLines={1} testID="contribution-checkout-url">{url}</Text>
      <Pressable
        testID="contribution-checkout-open"
        onPress={onOpen}
        accessibilityRole="link"
        accessibilityLabel="Open checkout"
        style={styles.submit}
      >
        <Text style={styles.submitText}>Open checkout</Text>
      </Pressable>
    </>
  );
}

/**
 * Payment follow-up: the payment page link stays until dismissed.
 * Without a URL (bank transfer or a gateway that returns no link) only the
 * dismiss control renders, so the member can always leave the awaiting state.
 */
export function ContributionCheckoutAction({
  url,
  channel = null,
  status = null,
  onOpen,
  onDismiss,
}: ContributionCheckoutActionProps): ReactElement {
  return (
    <View testID="contribution-checkout">
      <Text accessibilityRole="alert">{checkoutMessageOf(channel, status)}</Text>
      <CheckoutLink url={url} onOpen={onOpen} />
      <Pressable
        testID="contribution-checkout-dismiss"
        onPress={onDismiss}
        accessibilityRole="button"
        accessibilityLabel="Dismiss checkout"
        style={styles.dismiss}
      >
        <Text style={styles.dismissText}>Dismiss</Text>
      </Pressable>
    </View>
  );
}

const styles = StyleSheet.create({
  submit: { minHeight: MIN_TARGET, minWidth: MIN_TARGET, alignItems: 'center', justifyContent: 'center', borderRadius: radius.control, backgroundColor: colors.accent, paddingHorizontal: spacing.button },
  submitText: { fontSize: typography.body, fontWeight: 'bold', color: colors.onPrimary },
  dismiss: { minHeight: MIN_TARGET, minWidth: MIN_TARGET, alignItems: 'center', justifyContent: 'center' },
  dismissText: { fontSize: typography.caption, color: colors.textSecondary, paddingVertical: spacing.control },
});
