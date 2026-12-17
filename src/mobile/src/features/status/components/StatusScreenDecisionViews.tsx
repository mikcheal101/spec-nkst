// Status screen decision branches (028-platform-stabilization T009: split
// out of StatusScreen.tsx so every function stays under 35 lines).
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { ActivityIndicator, Pressable, Text, View } from 'react-native';
import type { VerificationStatusObject } from '../../../api/types';
import { styles } from './StatusScreen.styles';

interface RejectedViewProps {
  status: VerificationStatusObject;
  isResubmitting: boolean;
  resubmitError?: string;
  onResubmit?: () => void;
}

export function RejectedView({
  status,
  isResubmitting,
  resubmitError,
  onResubmit,
}: RejectedViewProps) {
  const handleResubmit = (): void => {
    if (isResubmitting) return;
    onResubmit?.();
  };
  return (
    <View>
      <Text style={styles.title} accessibilityRole="header">
        Verification needs attention
      </Text>
      <View testID="rejected-banner" style={styles.rejectedBanner}>
        <Text style={styles.rejectedBannerText}>
          Your profile was not approved. Review the reasons below, make the corrections, then
          resubmit.
        </Text>
      </View>
      <RejectionReasons reasons={status.reasons} />
      <CorrectionSteps steps={status.correctionSteps} />
      {resubmitError !== undefined && resubmitError.length > 0 && (
        <Text style={styles.error} accessibilityRole="alert" accessibilityLiveRegion="polite">
          {resubmitError}
        </Text>
      )}
      <ResubmitButton isResubmitting={isResubmitting} onPress={handleResubmit} />
    </View>
  );
}

function RejectionReasons({ reasons }: { reasons: readonly string[] }) {
  return (
    <>
      <Text style={styles.sectionHeading} accessibilityRole="header">
        Reasons
      </Text>
      <View testID="rejection-reasons">
        {reasons.map((reason, index) => (
          <View key={`reason-${index}`} style={styles.row}>
            <Text style={styles.listItem} accessibilityElementsHidden>
              {'\u2022 '}
            </Text>
            <Text style={styles.listItem}>{reason}</Text>
          </View>
        ))}
      </View>
    </>
  );
}

function CorrectionSteps({ steps }: { steps: readonly string[] }) {
  return (
    <>
      <Text style={styles.sectionHeading} accessibilityRole="header">
        Correction steps
      </Text>
      <View testID="correction-steps">
        {steps.map((step, index) => (
          <View key={`correction-${index}`} style={styles.row}>
            <Text style={styles.listItem} accessibilityElementsHidden>{`${index + 1}.`}</Text>
            <Text style={styles.listItem}>{step}</Text>
          </View>
        ))}
      </View>
    </>
  );
}

function ResubmitButton({
  isResubmitting,
  onPress,
}: {
  isResubmitting: boolean;
  onPress: () => void;
}) {
  return (
    <Pressable
      testID="resubmit-button"
      style={[styles.primaryButton, isResubmitting && styles.primaryButtonDisabled]}
      onPress={onPress}
      disabled={isResubmitting}
      accessibilityRole="button"
      accessibilityLabel="Resubmit for review"
      accessibilityState={{ disabled: isResubmitting }}
    >
      {isResubmitting ? (
        <View testID="resubmit-loading">
          <ActivityIndicator size="small" />
        </View>
      ) : (
        <Text style={styles.primaryButtonText}>Resubmit for review</Text>
      )}
    </Pressable>
  );
}

interface VerifiedViewProps {
  onOpenContributions?: () => void;
  onOpenAnnouncements?: () => void;
}

export function VerifiedView({ onOpenContributions, onOpenAnnouncements }: VerifiedViewProps) {
  return (
    <View>
      <Text style={styles.title} accessibilityRole="header">
        Verified
      </Text>
      <View testID="verified-access" style={styles.verifiedBadge}>
        <Text style={styles.verifiedText}>
          Your member access is ready. Choose where to go next.
        </Text>
        <EntryLink testID="verified-contributions-link" label="Open contributions" onPress={onOpenContributions} />
        <EntryLink testID="verified-announcements-link" label="Open announcements" onPress={onOpenAnnouncements} />
      </View>
    </View>
  );
}

function EntryLink({
  testID,
  label,
  onPress,
}: {
  testID: string;
  label: string;
  onPress?: () => void;
}) {
  return (
    <Pressable
      testID={testID}
      style={styles.entryLink}
      onPress={onPress}
      accessibilityRole="button"
      accessibilityLabel={label}
    >
      <Text style={styles.entryLinkText}>{label}</Text>
    </Pressable>
  );
}
