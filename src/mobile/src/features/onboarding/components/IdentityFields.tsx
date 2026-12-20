// Onboarding identity inputs, data-driven (028-platform-stabilization T009:
// split out of OnboardingScreen.tsx so every function stays under 35 lines).

import { TextInput } from 'react-native';
import { styles } from './OnboardingScreen.styles';
import type { IdentityKey } from '../validation/fields';
import type { OnboardingForm } from '../hooks/useOnboardingForm';

interface IdentityInput {
  key: IdentityKey;
  label: string;
  autoCapitalize?: 'none' | 'words';
  autoCorrect?: boolean;
  keyboardType?: 'default' | 'phone-pad' | 'email-address';
}

const IDENTITY_INPUTS: readonly IdentityInput[] = [
  { key: 'displayName', label: 'Display name', autoCapitalize: 'words' },
  { key: 'phone', label: 'Phone', autoCapitalize: 'none', autoCorrect: false, keyboardType: 'phone-pad' },
  { key: 'email', label: 'Email', autoCapitalize: 'none', autoCorrect: false, keyboardType: 'email-address' },
  { key: 'street', label: 'Street' },
  { key: 'city', label: 'City' },
  { key: 'stateOrRegion', label: 'State or region' },
  { key: 'country', label: 'Country' },
  { key: 'postalCode', label: 'Postal code' },
];

export function IdentityFields({ form }: { form: OnboardingForm }) {
  return (
    <>
      {IDENTITY_INPUTS.map((input) => (
        <TextInput
          key={input.key}
          accessibilityLabel={input.label}
          placeholder={input.label}
          value={form[input.key]}
          onChangeText={(value) => form.setField(input.key, value)}
          autoCapitalize={input.autoCapitalize}
          autoCorrect={input.autoCorrect}
          keyboardType={input.keyboardType}
          returnKeyType="next"
          style={styles.input}
        />
      ))}
    </>
  );
}
