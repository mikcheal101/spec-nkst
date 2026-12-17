// Onboarding status messages (028-platform-stabilization T009: split out of
// OnboardingScreen.tsx).

import { Text, View } from 'react-native';
import { styles } from './OnboardingScreen.styles';
import type { OnboardingForm } from '../hooks/useOnboardingForm';

export function OnboardingMessages({ form }: { form: OnboardingForm }) {
  return (
    <>
      {form.missingFields !== null && form.missingFields.length > 0 && (
        <MissingFields fields={form.missingFields} />
      )}
      {form.error !== null && (
        <Text
          testID="onboarding-error"
          accessibilityRole="alert"
          accessibilityLiveRegion="polite"
          style={styles.errorText}
        >
          {form.error}
        </Text>
      )}
      {form.success !== null && <Text style={styles.successText}>{form.success}</Text>}
      {form.savedNotice !== null && <Text style={styles.savedNotice}>{form.savedNotice}</Text>}
    </>
  );
}

function MissingFields({ fields }: { fields: readonly string[] }) {
  return (
    <View testID="missing-fields-list" style={styles.missingList}>
      <Text accessibilityRole="alert" style={styles.missingHeading}>
        Some fields need attention:
      </Text>
      {fields.map((field) => (
        <Text key={field} style={styles.missingItem}>
          • {field}
        </Text>
      ))}
    </View>
  );
}
