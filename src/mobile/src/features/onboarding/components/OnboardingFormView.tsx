// Onboarding form layout (028-platform-stabilization T009: split out of
// OnboardingScreen.tsx so every function stays under 35 lines).

import { ActivityIndicator, Pressable, ScrollView, Text, View } from 'react-native';
import { PhotoUpload } from '../../../components/PhotoUpload';
import { IdentityFields } from './IdentityFields';
import { BaptismSection, CommunionSection } from './SacramentSection';
import { OnboardingMessages } from './OnboardingMessages';
import { styles } from './OnboardingScreen.styles';
import type { OnboardingForm } from '../hooks/useOnboardingForm';

export function OnboardingLoading() {
  return (
    <View testID="onboarding-loading" style={styles.loading}>
      <ActivityIndicator size="large" />
      <Text style={styles.loadingText}>Loading your draft…</Text>
    </View>
  );
}

export function OnboardingFormView({ form }: { form: OnboardingForm }) {
  return (
    <ScrollView testID="onboarding-scroll" keyboardShouldPersistTaps="handled">
      <View testID="onboarding-form" style={styles.form}>
        <Text style={styles.title}>Member onboarding</Text>
        <Text style={styles.subtitle}>
          Complete your profile so the church can verify your membership.
        </Text>
        <IdentityFields form={form} />
        <BaptismSection form={form} />
        <CommunionSection form={form} />
        <PhotoSection form={form} />
        <OnboardingMessages form={form} />
        <FormButtons form={form} />
      </View>
    </ScrollView>
  );
}

function PhotoSection({ form }: { form: OnboardingForm }) {
  return (
    <>
      <Text accessibilityRole="header" style={styles.sectionHeader}>
        Passport photo
      </Text>
      {form.photoId === null && (
        <Text style={styles.missingPhotoNotice}>
          Passport photo is still missing - complete the upload to continue.
        </Text>
      )}
      <PhotoUpload
        initialPhotoId={form.photoId}
        initialPreviewUrl={form.photoPreviewUrl}
        disabled={form.busy}
        onPhotoUploaded={form.onPhotoUploaded}
        client={form.photoClient}
      />
    </>
  );
}

function FormButtons({ form }: { form: OnboardingForm }) {
  return (
    <>
      <Pressable
        testID="save-draft-button"
        onPress={form.saveDraft}
        accessibilityRole="button"
        accessibilityLabel="Save draft"
        style={styles.saveDraftButton}
      >
        <Text>Save draft</Text>
      </Pressable>
      <Pressable
        testID="submit-profile-button"
        onPress={form.submit}
        accessibilityRole="button"
        accessibilityLabel="Submit profile"
        style={styles.submitButton}
      >
        <Text style={styles.submitButtonText}>Submit profile</Text>
      </Pressable>
    </>
  );
}
