import type { ReactElement } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { colors, radius, spacing, typography } from '../../../theme/tokens';

const MIN_TARGET = 44;

export interface ContributionCheckoutActionProps {
  /** Hosted checkout URL; null while a payment is awaiting without a link. */
  readonly url: string | null;
  readonly onOpen?: () => void;
  readonly onDismiss?: () => void;
}

/**
 * Hosted-checkout follow-up: the payment page link stays until dismissed.
 * Without a URL (bank transfer or a gateway that returns no link) only the
 * dismiss control renders, so the member can always leave the awaiting state.
 */
export function ContributionCheckoutAction({ url, onOpen, onDismiss }: ContributionCheckoutActionProps): ReactElement {
  return (
    <View testID="contribution-checkout">
      <Text accessibilityRole="alert">Contribution started. Open the secure checkout to pay.</Text>
      {url !== null ? (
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
      ) : null}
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
