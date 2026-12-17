// Onboarding screen for feature 019 (member mobile onboarding, US2, T045,
// reworked for the T060 style-gate: the P3 photo upload is composed from
// `PhotoUpload` (T046) instead of an inlined stub so the screen interoperates
// with the real backend, every style moves to `StyleSheet.create` theme
// tokens, and P1/P2/P4 hit the contract paths).
// FR-102 address fields (T096: `computeMissing` requires `postalCode` exactly
// when the selected country uses postal codes, mirroring the server
// deny-list, fail-closed on unknown countries); FR-103 baptism date/place when
// `baptized`; FR-104 communicant date/place when `communicant`;
// FR-111/FR-112 missing-field list; FR-113 draft save (P1
// `PUT /api/v1/members/me/profile/draft`); FR-114 resume (P2
// `GET /api/v1/members/me/profile/draft`); FR-115/FR-116 idempotent submit
// (P4 `POST /api/v1/members/me/profile/submit` with a stable per-submit
// idempotency key); FR-122 375 px layout with accessible touch targets;
// FR-123 explicit photo consent owned by `PhotoUpload`.
// Network boundary is the rotation-gated `ApiClient` (T106, FR-113): the shell
// owns the client and passes it as the required `client` prop (T165), so every
// request observes the same gated session and callbacks. P3 lives inside
// `PhotoUpload`, which receives the same client. Auth-success bodies carrying
// a token pair are persisted via `CredentialStore.saveSession`.
// The model, field rules, payloads, resume effect, actions, and views live
// under onboarding/ (028-platform-stabilization T009: split so this file stays
// under 180 lines and every function under 35).
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import type { OnboardingScreenProps } from '../api/model';
import { OnboardingFormView, OnboardingLoading } from './OnboardingFormView';
import { useOnboardingForm } from '../hooks/useOnboardingForm';

export type { OnboardingScreenProps } from '../api/model';

export const OnboardingScreen = (props: OnboardingScreenProps) => {
  const form = useOnboardingForm(props);
  if (form.loading) return <OnboardingLoading />;
  return <OnboardingFormView form={form} />;
};
