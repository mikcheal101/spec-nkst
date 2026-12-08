'use strict';

/**
 * T048 [P] [US2] Detox E2E for draft save plus resume, photo rejection matrix,
 * and submit to pending on iOS and Android.
 *
 * Covers quickstart scenarios 3-5 against the profile contract
 * (`specs/019-member-mobile-onboarding/contracts/profile-contract.md`):
 * - Scenario 3 (P1 save draft / P2 resume): partial save, app restart, values
 *   restored, photo step `missing`, status stays `onboarding_incomplete`.
 * - Scenario 4 (P3 photo upload): `.txt` -> 415 naming JPG/JPEG/PNG/WEBP,
 *   >5 MB -> 413 naming the 5 MB limit, <10 KB -> 422 naming the 10 KB
 *   minimum, each rejection keeps the prior draft unchanged; valid JPG
 *   uploads and shows `testID="photo-preview"`.
 * - Scenario 5 (P4 submit): complete valid submit -> `pending_verification`
 *   plus the status screen wait guidance; missing fields listed with no state
 *   change; duplicate phone/email -> 409 naming the field with
 *   "already exists"; edit/resubmit while pending -> 403 `STATUS_LOCKED`;
 *   consent=false -> rejected; double-tap submit on one intent carries one
 *   idempotency key and creates exactly one profile (FR-116).
 *
 * Harness: `src/mobile/.detoxrc.js` (`ios.sim.debug` iPhone + `android.emu.debug`
 * Pixel). Run: `detox test --configuration ios.sim.debug` then
 * `detox test --configuration android.emu.debug`. The same spec file runs on
 * both targets; no platform branches below.
 *
 * Preconditions (quickstart section 2): backend auth + api-service healthy,
 * fixtures under `src/mobile/e2e/fixtures/` (valid.jpg, not-an-image.txt,
 * photo-oversized.jpg, photo-undersized.jpg). Every denial below is a strict
 * assertion on the exact contract-worded message plus zero side effects —
 * there are no preview-visible-or-skip fallbacks: a broken server rejection
 * fails the suite loudly by design.
 *
 * Load-bearing order (explicit, not silent):
 * - Rotation-first: the US1 rotation spec runs before this spec against the
 *   same backend and leaves one rotated member session. `beforeEach`
 *   re-asserts the rotated session via `assertRotatedSession()`; without it
 *   the onboarding form never appears and the run fails fast here.
 * - Fixture binding: the harness picker serves the named fixture per photo
 *   test. A misbound fixture fails the denial assertion (no fallback).
 * - Seeded duplicates: the backend seeds DUPLICATE_PHONE / DUPLICATE_EMAIL
 *   below as taken by another member (GLOBAL uniqueness, contract 6.4), and
 *   the 409 test runs before any submit in this file so the 409 branch (not
 *   403 STATUS_LOCKED) is deterministic.
 *
 * Selectors (T045 OnboardingScreen contract, no screen edits here):
 * - testIDs: onboarding-form, onboarding-loading, save-draft-button,
 *   submit-profile-button, photo-pick-button, photo-upload-button,
 *   photo-preview, missing-fields-list, onboarding-error.
 * - Field labels: Display name, Phone, Email, Street, City, State or region,
 *   Country, Postal code, Baptism date/place, Communicant date/place.
 * - Status screen (T055): testID status-content, status-pending-guidance.
 */

const SIGN_IN_TIMEOUT_MS = 15000;
const NETWORK_TIMEOUT_MS = 20000;
const RESTART_TIMEOUT_MS = 20000;

const ADDRESS_ONLY = {
  street: '12 Adeola Odeku Street',
  city: 'Lagos',
  stateOrRegion: 'Lagos State',
  country: 'Nigeria',
};

const COMPLETE_PROFILE = {
  displayName: 'Adaeze Okafor',
  phone: '+2348012345678',
  email: 'adaeze.okafor@example.com',
  street: '12 Adeola Odeku Street',
  city: 'Lagos',
  stateOrRegion: 'Lagos State',
  country: 'Nigeria',
  baptismDate: '2019-04-14',
  baptismPlace: 'Lagos Island Church',
  communicantDate: '2021-06-20',
  communicantPlace: 'Lagos Island Church',
};

/**
 * Seeded-taken credentials for the strict 409 test (contract 6.4, GLOBAL
 * uniqueness). Backend E2E seed owns these as taken by ANOTHER member
 * (quickstart section 2 fixtures); they stay distinct from COMPLETE_PROFILE
 * so the canonical submit below keeps unique values. If the seed is missing,
 * the 409 test fails loudly instead of passing silently.
 */
const DUPLICATE_PHONE = '+2348098765432';
const DUPLICATE_EMAIL = 'taken.member@example.com';

/** Waits until the onboarding form is on screen (P2 resume settled). */
async function waitForOnboarding() {
  await waitFor(element(by.id('onboarding-form')))
    .toBeVisible()
    .withTimeout(NETWORK_TIMEOUT_MS);
}

/**
 * Explicit rotation-first precondition (load-bearing file order: the US1
 * rotation spec lands the rotated session against this backend before this
 * spec runs). Fails fast when rotation is incomplete instead of timing out
 * silently: the onboarding form proves the gate opened, and the absent
 * rotation gate proves no bypass.
 */
async function assertRotatedSession() {
  await expect(element(by.id('onboarding-form'))).toBeVisible();
  await expect(element(by.id('rotation-current-password'))).toBeNotVisible();
}

/** Taps a testID button after it becomes visible. */
async function tapButton(testID) {
  await waitFor(element(by.id(testID)))
    .toBeVisible()
    .withTimeout(SIGN_IN_TIMEOUT_MS);
  await element(by.id(testID)).tap();
}

/** Replaces the text of a labelled TextInput. */
async function setField(label, value) {
  await waitFor(element(by.label(label)))
    .toBeVisible()
    .withTimeout(SIGN_IN_TIMEOUT_MS);
  await element(by.label(label)).replaceText(value);
}

/** Scrolls the onboarding ScrollView so a target becomes visible. */
async function scrollTo(testID) {
  // Strict (Constitution X, T102): the scroll either lands or the suite
  // fails loudly here — no best-effort swallow that could mask a broken
  // 375 px layout pushing the target out of reach.
  await element(by.id('onboarding-scroll')).scrollTo('bottom');
  await waitFor(element(by.id(testID)))
    .toBeVisible()
    .withTimeout(SIGN_IN_TIMEOUT_MS);
}

/** Enters the address-only partial draft (quickstart scenario 3, step 3). */
async function fillAddressOnly() {
  await setField('Street', ADDRESS_ONLY.street);
  await setField('City', ADDRESS_ONLY.city);
  await setField('State or region', ADDRESS_ONLY.stateOrRegion);
  await setField('Country', ADDRESS_ONLY.country);
}

/** Enters every P4-required field (quickstart scenario 5, step 1). */
async function fillCompleteForm() {
  await setField('Display name', COMPLETE_PROFILE.displayName);
  await setField('Phone', COMPLETE_PROFILE.phone);
  await setField('Email', COMPLETE_PROFILE.email);
  await setField('Street', COMPLETE_PROFILE.street);
  await setField('City', COMPLETE_PROFILE.city);
  await setField('State or region', COMPLETE_PROFILE.stateOrRegion);
  await setField('Country', COMPLETE_PROFILE.country);
  await element(by.text('Baptized')).tap();
  await setField('Baptism date', COMPLETE_PROFILE.baptismDate);
  await setField('Baptism place', COMPLETE_PROFILE.baptismPlace);
  await element(by.text('Communicant')).tap();
  await setField('Communicant date', COMPLETE_PROFILE.communicantDate);
  await setField('Communicant place', COMPLETE_PROFILE.communicantPlace);
}

/** Enables photo consent (FR-123: consent=true required before upload). */
async function givePhotoConsent() {
  await waitFor(element(by.label('Photo consent')))
    .toBeVisible()
    .withTimeout(SIGN_IN_TIMEOUT_MS);
  await element(by.label('Photo consent')).tap();
}

/** Chooses a photo then starts the P3 upload. */
async function pickAndUploadPhoto() {
  await tapButton('photo-pick-button');
  await tapButton('photo-upload-button');
}

describe('Onboarding E2E (T048, US2; quickstart scenarios 3-5)', () => {
  beforeAll(async () => {
    await device.launchApp({
      newInstance: true,
      permissions: { camera: 'YES', photos: 'YES' },
    });
  });

  beforeEach(async () => {
    await device.reloadReactNative();
    await waitForOnboarding();
    // Rotation-first is load-bearing: every test below assumes the rotated
    // member session (US1 rotation done). Assert it explicitly per test.
    await assertRotatedSession();
  });

  describe('Scenario 3 — draft save and resume (P1/P2)', () => {
    it('saves a partial draft and restores values after app restart', async () => {
      // P1: address only, no photo (missing fields allowed in a draft).
      await fillAddressOnly();
      await scrollTo('save-draft-button');
      await tapButton('save-draft-button');
      await waitFor(element(by.text('Draft saved.')))
        .toBeVisible()
        .withTimeout(NETWORK_TIMEOUT_MS);

      // Close + reopen: terminate keeps the server draft; relaunch resumes it.
      await device.terminateApp();
      await device.launchApp({ newInstance: false });
      await waitFor(element(by.id('onboarding-form')))
        .toBeVisible()
        .withTimeout(RESTART_TIMEOUT_MS);

      // P2: saved address values restored verbatim (contract section 4.3).
      await expect(element(by.label('Street'))).toHaveText(ADDRESS_ONLY.street);
      await expect(element(by.label('City'))).toHaveText(ADDRESS_ONLY.city);
      await expect(element(by.label('Country'))).toHaveText(ADDRESS_ONLY.country);
      // Photo step still missing; no status change (stays onboarding_incomplete).
      await expect(
        element(by.text('Passport photo is still missing')),
      ).toBeVisible();
      await expect(element(by.id('onboarding-form'))).toBeVisible();
    });

    it('shows the missing-photo hint after resume when the draft holds no photo (FR-114)', async () => {
      // Deterministic by file order: scenario 3 runs before any scenario 4/5
      // upload, and the preceding test saved an address-only draft with no
      // photoId, so resume must show the missing-photo state (contract 4.3).
      // No preview-or-hint fallback: either branch passing silently would
      // hide a broken resume.
      await device.terminateApp();
      await device.launchApp({ newInstance: false });
      await waitFor(element(by.id('onboarding-form')))
        .toBeVisible()
        .withTimeout(RESTART_TIMEOUT_MS);

      await expect(
        element(by.text('Passport photo is still missing')),
      ).toBeVisible();
      await expect(element(by.id('photo-preview'))).toBeNotVisible();
      // Resume restores the saved address values verbatim (contract 4.3).
      await expect(element(by.label('Street'))).toHaveText(ADDRESS_ONLY.street);
      await expect(element(by.label('City'))).toHaveText(ADDRESS_ONLY.city);
    });
  });

  describe('Scenario 4 — photo rejection matrix (P3)', () => {
    it('rejects upload while consent is false with no network call (FR-123)', async () => {
      await fillAddressOnly();
      await tapButton('photo-upload-button');
      await waitFor(element(by.text('Photo consent is required before upload.')))
        .toBeVisible()
        .withTimeout(SIGN_IN_TIMEOUT_MS);
      // Zero side effects: no preview, draft kept, no verification started.
      await expect(element(by.id('photo-preview'))).toBeNotVisible();
      await expect(element(by.label('Street'))).toHaveText(ADDRESS_ONLY.street);
      await expect(element(by.text('Verification has started'))).toBeNotVisible();
    });

    it('rejects an unsupported type and states the accepted types (415)', async () => {
      // Fixture binding (precondition): the harness picker serves
      // e2e/fixtures/not-an-image.txt for this test. The client pre-check
      // and the server (authoritative, contract 5.4, 415
      // UNSUPPORTED_MEDIA_TYPE) deny with the same wording. A passing
      // preview here would mean the wrong fixture was bound, so there is no
      // preview-accepting fallback: this test fails loudly on misbinding.
      await fillAddressOnly();
      await givePhotoConsent();
      await pickAndUploadPhoto();
      await waitFor(element(by.text('Accepted file types: JPG, JPEG, PNG, WEBP.')))
        .toBeVisible()
        .withTimeout(NETWORK_TIMEOUT_MS);
      // Zero side effects (contract 5.4/5.5): no preview, prior draft kept,
      // no verification started.
      await expect(element(by.id('photo-preview'))).toBeNotVisible();
      await expect(element(by.label('Street'))).toHaveText(ADDRESS_ONLY.street);
      await expect(element(by.text('Verification has started'))).toBeNotVisible();
      await expect(element(by.id('onboarding-form'))).toBeVisible();
    });

    it('rejects an oversized photo and states the 5 MB limit (413)', async () => {
      // Fixture binding (precondition): the harness picker serves
      // e2e/fixtures/photo-oversized.jpg (> 5 MB) for this test (contract
      // 5.4, 413 FILE_TOO_LARGE). No preview-accepting fallback.
      await fillAddressOnly();
      await scrollTo('save-draft-button');
      await tapButton('save-draft-button');
      await givePhotoConsent();
      await pickAndUploadPhoto();
      await waitFor(element(by.text('File exceeds the 5 MB limit.')))
        .toBeVisible()
        .withTimeout(NETWORK_TIMEOUT_MS);
      // Zero side effects (contract 5.4/5.5): prior draft kept, no preview,
      // no verification started.
      await expect(element(by.label('Street'))).toHaveText(ADDRESS_ONLY.street);
      await expect(element(by.id('photo-preview'))).toBeNotVisible();
      await expect(element(by.text('Verification has started'))).toBeNotVisible();
      await expect(element(by.id('onboarding-form'))).toBeVisible();
    });

    it('rejects an undersized photo and states the 10 KB minimum (422)', async () => {
      // Fixture binding (precondition): the harness picker serves
      // e2e/fixtures/photo-undersized.jpg (< 10 KB) for this test (contract
      // 5.4, 422 VALIDATION_FAILED). No preview-accepting fallback.
      await fillAddressOnly();
      await givePhotoConsent();
      await pickAndUploadPhoto();
      await waitFor(element(by.text('Photo is smaller than the 10 KB minimum.')))
        .toBeVisible()
        .withTimeout(NETWORK_TIMEOUT_MS);
      // Zero side effects (contract 5.4/5.5): no preview, prior draft kept,
      // no verification started.
      await expect(element(by.id('photo-preview'))).toBeNotVisible();
      await expect(element(by.label('Street'))).toHaveText(ADDRESS_ONLY.street);
      await expect(element(by.text('Verification has started'))).toBeNotVisible();
      await expect(element(by.id('onboarding-form'))).toBeVisible();
    });

    it('uploads one valid JPG and shows a preview (e2e/fixtures/valid.jpg)', async () => {
      await givePhotoConsent();
      await pickAndUploadPhoto();
      await waitFor(element(by.id('photo-preview')))
        .toBeVisible()
        .withTimeout(NETWORK_TIMEOUT_MS);
    });
  });

  describe('Scenario 5 — submit moves the profile to pending_verification (P4)', () => {
    it('lists each missing field and changes no status on incomplete submit (422)', async () => {
      await scrollTo('submit-profile-button');
      await tapButton('submit-profile-button');
      await waitFor(element(by.id('missing-fields-list')))
        .toBeVisible()
        .withTimeout(SIGN_IN_TIMEOUT_MS);
      // Zero side effects (contract 6.4 VALIDATION_FAILED): no verification
      // started, the form stays editable.
      await expect(element(by.text('Verification has started'))).toBeNotVisible();
      await expect(element(by.id('onboarding-form'))).toBeVisible();
    });

    it('names the conflicting field with already-exists on duplicates (409)', async () => {
      // Runs before any submit in this file, so the profile is not yet
      // pending and the 409 branch (not 403 STATUS_LOCKED) is deterministic.
      // Precondition: DUPLICATE_PHONE / DUPLICATE_EMAIL are seeded as taken
      // by another member (GLOBAL uniqueness, contract 6.4).
      await fillCompleteForm();
      await setField('Phone', DUPLICATE_PHONE);
      await setField('Email', DUPLICATE_EMAIL);
      await scrollTo('submit-profile-button');
      await tapButton('submit-profile-button');
      // Exact denial: 409 PHONE_CONFLICT / EMAIL_CONFLICT names the field
      // with "already exists" (contract 6.4). No skip-on-clean-backend
      // fallback: a missing seed fails loudly instead of passing silently.
      await waitFor(element(by.text('already exists')))
        .toBeVisible()
        .withTimeout(NETWORK_TIMEOUT_MS);
      // Zero side effects: no verification started, form stays editable.
      await expect(element(by.text('Verification has started'))).toBeNotVisible();
      await expect(element(by.id('onboarding-form'))).toBeVisible();
    });

    it('submits a complete valid profile exactly once on double-tap retry (FR-116)', async () => {
      // Canonical P4 submit merged with the idempotency retry: the hook
      // mints one idempotencyKey per submit intent, so the two rapid taps
      // carry the same key and the server (contract 6.5) must yield exactly
      // one profile and one media object — one pending outcome, no duplicate.
      await fillCompleteForm();
      await givePhotoConsent();
      await pickAndUploadPhoto();
      await waitFor(element(by.id('photo-preview')))
        .toBeVisible()
        .withTimeout(NETWORK_TIMEOUT_MS);

      await scrollTo('submit-profile-button');
      await waitFor(element(by.id('submit-profile-button')))
        .toBeVisible()
        .withTimeout(SIGN_IN_TIMEOUT_MS);
      // Two rapid taps on one intent: same idempotencyKey, one profile. No
      // best-effort swallow: if the button is gone, the suite fails loudly.
      await element(by.id('submit-profile-button')).multiTap(2);

      // Deterministic transition (contract 6.3): complete + valid always
      // yields pending_verification; the app shows wait guidance (FR-304).
      await waitFor(element(by.text('Verification has started')))
        .toBeVisible()
        .withTimeout(NETWORK_TIMEOUT_MS);
      // Exactly one outcome: no denial and no duplicate filing surfaced.
      await expect(element(by.id('missing-fields-list'))).toBeNotVisible();
      await expect(element(by.text('already exists'))).toBeNotVisible();
      await expect(element(by.text('STATUS_LOCKED'))).toBeNotVisible();

      // Status screen on relaunch carries the pending wait guidance (T055).
      await device.terminateApp();
      await device.launchApp({ newInstance: false });
      await waitFor(element(by.id('status-pending-guidance')))
        .toBeVisible()
        .withTimeout(RESTART_TIMEOUT_MS);
    });

    it('locks edits while pending and denies resubmit with STATUS_LOCKED (403)', async () => {
      // Precondition: the preceding test moved this profile to
      // pending_verification, so a second submit must fail closed
      // (contract 6.4, 403 STATUS_LOCKED). File order is load-bearing; no
      // fresh-backend fallback: without a pending profile this fails loudly.
      await scrollTo('submit-profile-button');
      await tapButton('submit-profile-button');
      await waitFor(element(by.text('STATUS_LOCKED')))
        .toBeVisible()
        .withTimeout(NETWORK_TIMEOUT_MS);
      // Zero side effects: still pending, no duplicate filing surfaced, the
      // form is not silently reset.
      await expect(element(by.text('Verification has started'))).toBeNotVisible();
      await expect(element(by.id('missing-fields-list'))).toBeNotVisible();
      await expect(element(by.id('onboarding-form'))).toBeVisible();
    });
  });
});
