// Photo upload component for feature 019 (member mobile onboarding, US2).
// The model, pre-checks, and constants live in photoUpload/model; the state
// and handlers live in photoUpload/usePhotoUpload; the sub-views live in
// photoUpload/PhotoUploadViews (028-platform-stabilization T009: split so
// the view stays under 180 lines and every function under 35).
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { Text, View } from 'react-native';
import { ConsentRow, PhotoPreview, PickButton, UploadButton } from './photoUpload/PhotoUploadViews';
import { usePhotoUpload } from './photoUpload/usePhotoUpload';
import { styles } from './photoUpload/styles';
import type { PhotoUploadProps } from './photoUpload/model';

// Preserved public surface: call sites and tests keep importing the helpers,
// constants, and types from this module.
export * from './photoUpload/model';

export const PhotoUpload = (props: PhotoUploadProps) => {
  const upload = usePhotoUpload(props);
  return (
    <View style={styles.container}>
      <Text style={styles.title}>Passport photo</Text>
      <PickButton pendingFile={upload.pendingFile} inert={upload.inert} onPress={upload.pick} />
      <ConsentRow consent={upload.consent} inert={upload.inert} onPress={upload.toggleConsent} />
      <UploadButton uploading={upload.uploading} inert={upload.inert} onPress={upload.upload} />
      {upload.errorMessage !== null && <Text style={styles.error}>{upload.errorMessage}</Text>}
      <PhotoPreview uri={upload.previewUrl} />
    </View>
  );
};
