// Onboarding screen for feature 019 (member mobile onboarding, US2, T045,
// reworked for the T060 style-gate: the P3 photo upload is composed from
// `PhotoUpload` (T046) instead of an inlined stub so the screen interoperates
// with the real backend, every style moves to `StyleSheet.create` theme
// tokens, and P1/P2/P4 hit the contract paths).
// FR-102 address fields (T096: `computeMissing` requires `postalCode` exactly
// when the selected country uses postal codes, mirroring the server
// deny-list, fail-closed on unknown countries); FR-103 baptism date/place when `baptized`; FR-104
// communicant date/place when `communicant`; FR-111/FR-112 missing-field list;
// FR-113 draft save (P1 `PUT /api/v1/members/me/profile/draft`); FR-114 resume
// (P2 `GET /api/v1/members/me/profile/draft`, wrapped `draft` fixture shape or
// the flat backend view); FR-115/FR-116 idempotent submit (P4
// `POST /api/v1/members/me/profile/submit` with a stable per-submit
// idempotency key so retries replay instead of duplicating); FR-122 375 px
// layout with accessible touch targets; FR-123 explicit photo consent owned by
// `PhotoUpload` (P3 multipart `POST /api/v1/members/me/profile/photo` with
// `file`/`consent`/`idempotencyKey`, per-upload-intent key plus
// `UPLOAD_ALREADY_COMPLETED` replay). T058/T059 a11y is preserved: `header`
// roles on the Baptism / Holy communion / Passport photo section labels,
// `alert` roles (plus a polite live region) on the error and missing-fields
// text, `flexWrap` on the option rows, `flexShrink` on long text.
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.
// Network boundary is the rotation-gated `ApiClient` (T106, FR-113): P1 save
// draft / P2 resume / P4 submit go through `ApiClient.request` (Authorization
// bearer header, rotation gate, authoritative 401 intercept). The shell owns
// the client and passes it as the required `client` prop (T165, FR-113): the
// screen mints no per-mount default, so every request observes the same gated
// session and callbacks. P3 lives inside `PhotoUpload`, which receives the
// same client.
// Auth-success bodies carrying a token pair are persisted via
// `CredentialStore.saveSession`; P1–P4 bodies carry no tokens, so the
// keystore is untouched on those paths.
// T075 dedup note (Phase 7, T158 refresh): the former `src/hooks/useDraft.ts`
// autosave hook was removed so the gated `ApiClient.request` transport is the
// single canonical idempotency path. Rationale: the hook was unimported (0%
// cover) and duplicated the P1/P2/P4 idempotency keys the screen already
// carries on `gated.request` (Authorization bearer header, rotation gate,
// authoritative 401 intercept); keeping both meant two idempotency
// implementations. Every P1 save / P2 resume / P4 submit goes through
// `gated.request` (the shell-owned client passed as the required `client`
// prop, T165) — no inline-`fetch` path remains here.

import { useEffect, useRef, useState } from 'react';
import {
  ActivityIndicator,
  Pressable,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  View,
} from 'react-native';
import { isApiErrorEnvelope } from '../api/types';
import {
  isRotationRequiredError,
  isSessionExpiredError,
  ROTATION_ROUTE,
  sessionPersistOf,
  type ApiClient,
} from '../api/client';
import { saveSession } from '../security/CredentialStore';
import { PhotoUpload, type UploadedPhoto } from '../components/PhotoUpload';
import { colors, radius, spacing, typography } from '../theme/tokens';

/** P2 resume path: fetch the saved draft on mount (profile-contract P2). */
const DRAFT_PATH = '/api/v1/members/me/profile/draft';

/** P1 save-draft path: persist a partial draft (profile-contract P1, PUT). */
const SAVE_DRAFT_PATH = '/api/v1/members/me/profile/draft';

/** P4 submit path: idempotent submit moving the profile to pending_verification. */
const SUBMIT_PATH = '/api/v1/members/me/profile/submit';

/** Narrow-viewport layout contract (FR-122, SC-008). */
const NARROW_VIEWPORT_WIDTH = 375;

/** Minimum touch target height (WCAG 2.1 AA, SC-011). */
const MIN_TOUCH_TARGET = 44;

type BaptismStatus = 'baptized' | 'not_baptized';
type CommunicantStatus = 'communicant' | 'not_communicant';

/** Injectable rotation-gated transport (T106): `ApiClient.request`. */
export type OnboardingRequest = Pick<ApiClient, 'request'>;

export interface OnboardingScreenProps {
  /**
   * Shell-owned rotation-gated client carrying P1/P2/P4 (auth header,
   * rotation gate, 401 intercept). Required (T165, FR-113): the screen mints
   * no per-mount default, so every request observes the same gated session.
   * The client's own callbacks still fire, and the props below additionally
   * receive any authoritative denial the screen observes (T144 forwarding),
   * so embedders can rely on the props with either transport.
   */
  client: OnboardingRequest;
  /**
   * Fired on the authoritative `401 UNAUTHENTICATED` denial (the request
   * itself still throws fail-closed and the screen shows the server
   * message). Fires for both the default and an injected client (T144).
   */
  onSessionExpired?: () => void;
  /**
   * Fired when the rotation gate redirects without a network call, or on an
   * authoritative `403 ROTATION_REQUIRED` denial. Fires for both the default
   * and an injected client (T144).
   */
  onRotationRequired?: (route: string) => void;
}

/** Shown when the rotation gate redirects without touching the network. */
const ROTATION_REQUIRED_MESSAGE =
  'Password rotation is required before continuing. Complete rotation to proceed.';

/**
 * Persists the session when a success body carries a fresh token pair plus
 * its rotation gate (T106 plus T133/T134: `saveSession` v2 blob). P1/P2/P4
 * bodies carry no tokens, so this is a no-op there; persistence failures
 * never fail the save UI because the in-memory session in the gated client
 * still authorizes retries.
 */
async function persistSessionIfPresent(body: unknown): Promise<void> {
  const persistable = sessionPersistOf(body);
  if (persistable === null) return;
  try {
    await saveSession(persistable);
  } catch {
    // Ephemeral keystore failure (e.g. locked store): keep the save UI green.
  }
}

/**
 * Forwards an authoritative gate denial to the screen props when the client
 * itself did not (T144): an injected client owns its callbacks, which may be
 * no-ops. Firing here is idempotent with a wired client (same route, same
 * expiry clear), so forwarding unconditionally on the denial is safe.
 */
function forwardGateDenial(
  error: unknown,
  hooks: {
    onSessionExpiredRef: { current: (() => void) | undefined };
    onRotationRequiredRef: { current: ((route: string) => void) | undefined };
  },
): void {
  if (isSessionExpiredError(error)) {
    hooks.onSessionExpiredRef.current?.();
  } else if (isRotationRequiredError(error)) {
    hooks.onRotationRequiredRef.current?.(ROTATION_ROUTE);
  }
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

function asString(value: unknown): string {
  return typeof value === 'string' ? value : '';
}

function asBaptismStatus(value: unknown): BaptismStatus | null {
  if (value === 'baptized' || value === 'not_baptized') return value;
  return null;
}

function asCommunicantStatus(value: unknown): CommunicantStatus | null {
  if (value === 'communicant' || value === 'not_communicant') return value;
  return null;
}

/** Backend P3/P4 photo ids are numeric while fixtures use strings: accept both. */
function asPhotoId(value: unknown): string | null {
  if (typeof value === 'string' && value.length > 0) return value;
  if (typeof value === 'number' && Number.isFinite(value)) return String(Math.trunc(value));
  return null;
}

/** Resume preview key varies (fixture `photoPreviewUrl`, P3 `previewUrl` /
// `previewReference` / `storageReference`): first non-empty string wins. */
function asPreviewRef(draft: Record<string, unknown>): string | null {
  const keys: readonly string[] = [
    'photoPreviewUrl',
    'previewUrl',
    'previewReference',
    'storageReference',
  ];
  for (const key of keys) {
    const value = draft[key];
    if (typeof value === 'string' && value.length > 0) return value;
  }
  return null;
}

/** P2 resume shape: T039 fixtures wrap fields in `draft` while the real
 * backend (`MemberProfileService.resumeDraft`) returns the flat view.
// An explicit `draft: null` is the empty state (no draft yet). */
function extractDraft(body: unknown): Record<string, unknown> | null {
  if (!isRecord(body)) return null;
  if ('draft' in body) {
    const wrapped = body['draft'];
    return isRecord(wrapped) ? wrapped : null;
  }
  return body;
}

/** T096 (FR-102): client mirror of the server `countryUsesPostalCodes`
 * deny-list (`MemberProfileService`, T079). Normalized (trimmed,
 * lower-cased, collapsed whitespace) country names plus ISO-3166 alpha-2 /
 * alpha-3 codes for countries with no national postcode system (Hong Kong,
 * Uganda, Ghana, United Arab Emirates). Every other country — including
 * unrecognized values — uses postal codes (fail-closed). A blank country
 * returns false: the missing-`Country` error already covers it, matching the
 * server. Extend this set (never the default) when the product ships to more
 * no-postcode countries.
 */
const COUNTRIES_WITHOUT_POSTAL_CODES: ReadonlySet<string> = new Set([
  'hong kong',
  'hongkong',
  'hk',
  'hkg',
  'uganda',
  'ug',
  'uga',
  'ghana',
  'gh',
  'gha',
  'united arab emirates',
  'uae',
  'ae',
  'are',
]);

function countryUsesPostalCodes(country: string): boolean {
  if (country.trim().length === 0) return false;
  const normalized = country.trim().toLowerCase().replace(/\s+/g, ' ');
  return !COUNTRIES_WITHOUT_POSTAL_CODES.has(normalized);
}

/** Fresh client key per draft/submit intent; retries reuse the same key (FR-116). */
function makeIdempotencyKey(): string {
  return `${Date.now().toString(36)}-${Math.floor(Math.random() * 1000000000).toString(36)}`;
}

/** Renders the server envelope verbatim so machine codes stay visible to the member. */
function describeEnvelope(body: unknown): string {
  if (isApiErrorEnvelope(body)) {
    return `${body.error}: ${body.message}`;
  }
  return 'Request failed. Try again later.';
}

export const OnboardingScreen = ({
  client,
  onSessionExpired,
  onRotationRequired,
}: OnboardingScreenProps) => {
  // Gated transport (T106, T165): the shell-owned client is the single
  // transport — no per-mount default is minted, so the keystore is never
  // hydrated here (the shell owns the session). Refs only (no reactive
  // reads): the transport is stable for the screen.
  const clientRef = useRef<OnboardingRequest>(client);
  clientRef.current = client;
  const onSessionExpiredRef = useRef(onSessionExpired);
  onSessionExpiredRef.current = onSessionExpired;
  const onRotationRequiredRef = useRef(onRotationRequired);
  onRotationRequiredRef.current = onRotationRequired;
  // Shared with the composed `PhotoUpload` so P3 uses the same gated session.
  const photoClient: OnboardingRequest = client;
  // Per-intent idempotency keys (FR-116): the draft key and the submit key are
  // independent intents. Each stays stable across retries so a network-drop
  // retry replays instead of duplicating; the draft key rotates after a
  // successful save so the next save is a new intent. The photo key lives
  // inside `PhotoUpload` (per-upload-intent with `UPLOAD_ALREADY_COMPLETED`
  // replay).
  const draftIdempotencyKeyRef = useRef<string>(makeIdempotencyKey());
  const submitIdempotencyKeyRef = useRef<string>(makeIdempotencyKey());
  const [loading, setLoading] = useState(true);
  const [displayName, setDisplayName] = useState('');
  const [phone, setPhone] = useState('');
  const [email, setEmail] = useState('');
  const [street, setStreet] = useState('');
  const [city, setCity] = useState('');
  const [stateOrRegion, setStateOrRegion] = useState('');
  const [country, setCountry] = useState('');
  const [postalCode, setPostalCode] = useState('');
  const [baptismStatus, setBaptismStatus] = useState<BaptismStatus | null>(null);
  const [baptismDate, setBaptismDate] = useState('');
  const [baptismPlace, setBaptismPlace] = useState('');
  const [communicantStatus, setCommunicantStatus] = useState<CommunicantStatus | null>(null);
  const [communicantDate, setCommunicantDate] = useState('');
  const [communicantPlace, setCommunicantPlace] = useState('');
  const [photoId, setPhotoId] = useState<string | null>(null);
  const [photoPreviewUrl, setPhotoPreviewUrl] = useState<string | null>(null);
  const [missingFields, setMissingFields] = useState<readonly string[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);
  const [savedNotice, setSavedNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  // P2 resume: load the saved draft (FR-113, FR-114) through the
  // shell-owned client (T165). Refs only, mount-once: the gated transport is
  // stable for the life of the screen.
  useEffect(() => {
    let cancelled = false;
    const gated: OnboardingRequest = clientRef.current;
    void (async (): Promise<void> => {
      try {
        const body: unknown = await gated.request<unknown>(DRAFT_PATH, { method: 'GET' });
        if (cancelled) return;
        if (body === undefined) {
          // Client-side rotation redirect: no network call, no draft.
          // Forward to the prop as well (T144): an injected client's own
          // callback may be a no-op.
          onRotationRequiredRef.current?.(ROTATION_ROUTE);
          setError(ROTATION_REQUIRED_MESSAGE);
          return;
        }
        await persistSessionIfPresent(body);
        const draft = extractDraft(body);
        if (draft !== null) {
          setDisplayName(asString(draft['displayName']));
          setPhone(asString(draft['phone']));
          setEmail(asString(draft['email']));
          setStreet(asString(draft['street']));
          setCity(asString(draft['city']));
          // Contract-canonical `state` first, fixture `stateOrRegion` fallback.
          const region = asString(draft['state']);
          setStateOrRegion(region.length > 0 ? region : asString(draft['stateOrRegion']));
          setCountry(asString(draft['country']));
          setPostalCode(asString(draft['postalCode']));
          setBaptismStatus(asBaptismStatus(draft['baptismStatus']));
          setBaptismDate(asString(draft['baptismDate']));
          setBaptismPlace(asString(draft['baptismPlace']));
          setCommunicantStatus(asCommunicantStatus(draft['communicantStatus']));
          setCommunicantDate(asString(draft['communicantDate']));
          setCommunicantPlace(asString(draft['communicantPlace']));
          setPhotoId(asPhotoId(draft['photoId']));
          setPhotoPreviewUrl(asPreviewRef(draft));
        }
      } catch (error: unknown) {
        if (!cancelled) {
          // T144: forward authoritative gate denials to the screen props even
          // when the (possibly injected) client's own callbacks are no-ops.
          forwardGateDenial(error, { onSessionExpiredRef, onRotationRequiredRef });
          setError('Could not load your draft. Check your connection and reopen this screen.');
        }
      } finally {
        if (!cancelled) setLoading(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, []);

  function computeMissing(): string[] {
    const missing: string[] = [];
    if (displayName.trim().length === 0) missing.push('Display name');
    if (phone.trim().length === 0) missing.push('Phone');
    if (email.trim().length === 0) missing.push('Email');
    if (street.trim().length === 0) missing.push('Street');
    if (city.trim().length === 0) missing.push('City');
    if (stateOrRegion.trim().length === 0) missing.push('State or region');
    if (country.trim().length === 0) missing.push('Country');
    // T096 (FR-102): postal code is required exactly when the selected
    // country uses postal codes; for no-postcode countries (e.g. Uganda) an
    // empty postal code is valid and never listed here.
    if (countryUsesPostalCodes(country) && postalCode.trim().length === 0) {
      missing.push('Postal code');
    }
    if (baptismStatus === null) {
      missing.push('Baptism status');
    } else if (baptismStatus === 'baptized') {
      if (baptismDate.trim().length === 0) missing.push('Baptism date');
      if (baptismPlace.trim().length === 0) missing.push('Baptism place');
    }
    if (communicantStatus === null) {
      missing.push('Communicant status');
    } else if (communicantStatus === 'communicant') {
      if (communicantDate.trim().length === 0) missing.push('Communicant date');
      if (communicantPlace.trim().length === 0) missing.push('Communicant place');
    }
    if (photoId === null) missing.push('Passport photo');
    return missing;
  }

  // P3 result (fresh upload or `UPLOAD_ALREADY_COMPLETED` replay): adopt the
  // photo id so submit no longer lists the passport photo as missing.
  const handlePhotoUploaded = (photo: UploadedPhoto): void => {
    if (photo.photoId.length > 0) setPhotoId(photo.photoId);
    if (photo.previewUrl !== null) setPhotoPreviewUrl(photo.previewUrl);
  };

  const handleSaveDraft = async (): Promise<void> => {
    if (busy) return;
    setBusy(true);
    setError(null);
    try {
      const gated: OnboardingRequest = clientRef.current;
      const body: unknown = await gated.request<unknown>(SAVE_DRAFT_PATH, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          displayName,
          phone,
          email,
          street,
          city,
          state: stateOrRegion,
          country,
          postalCode,
          baptismStatus,
          baptismDate,
          baptismPlace,
          communicantStatus,
          communicantDate,
          communicantPlace,
          photoId,
          idempotencyKey: draftIdempotencyKeyRef.current,
        }),
      });
      if (body === undefined) {
        // Client-side rotation redirect: nothing was sent, nothing changed.
        // Forward to the prop as well (T144): an injected client's own
        // callback may be a no-op.
        onRotationRequiredRef.current?.(ROTATION_ROUTE);
        setError(ROTATION_REQUIRED_MESSAGE);
        return;
      }
      await persistSessionIfPresent(body);
      setSavedNotice('Draft saved.');
      // Saved: the next save is a new intent with a fresh key (FR-116).
      draftIdempotencyKeyRef.current = makeIdempotencyKey();
    } catch (error: unknown) {
      // T144: forward authoritative gate denials to the screen props even
      // when the (possibly injected) client's own callbacks are no-ops.
      // 401s already fired `onSessionExpired` on a wired client; the screen
      // envelope still renders fail-closed with no success state.
      forwardGateDenial(error, { onSessionExpiredRef, onRotationRequiredRef });
      setError(
        error instanceof Error
          ? 'Draft save failed. Check your connection and try again.'
          : describeEnvelope(error),
      );
    } finally {
      setBusy(false);
    }
  };

  const handleSubmit = async (): Promise<void> => {
    // FR-111/FR-112: every missing field is listed and nothing is filed.
    const missing = computeMissing();
    if (missing.length > 0) {
      setMissingFields(missing);
      return;
    }
    setMissingFields(null);
    if (busy) return;
    setBusy(true);
    setError(null);
    try {
      const gated: OnboardingRequest = clientRef.current;
      const body: unknown = await gated.request<unknown>(SUBMIT_PATH, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          displayName: displayName.trim(),
          phone: phone.trim(),
          email: email.trim(),
          street: street.trim(),
          city: city.trim(),
          state: stateOrRegion.trim(),
          country: country.trim(),
          postalCode: postalCode.trim(),
          baptismStatus,
          baptismDate: baptismStatus === 'baptized' ? baptismDate.trim() : undefined,
          baptismPlace: baptismStatus === 'baptized' ? baptismPlace.trim() : undefined,
          communicantStatus,
          communicantDate: communicantStatus === 'communicant' ? communicantDate.trim() : undefined,
          communicantPlace: communicantStatus === 'communicant' ? communicantPlace.trim() : undefined,
          photoId,
          idempotencyKey: submitIdempotencyKeyRef.current,
        }),
      });
      if (body === undefined) {
        // Client-side rotation redirect: nothing was filed, nothing changed.
        // Forward to the prop as well (T144): an injected client's own
        // callback may be a no-op.
        onRotationRequiredRef.current?.(ROTATION_ROUTE);
        setError(ROTATION_REQUIRED_MESSAGE);
        return;
      }
      await persistSessionIfPresent(body);
      const status =
        isRecord(body) && typeof body['verificationStatus'] === 'string'
          ? (body['verificationStatus'] as string)
          : 'pending_verification';
      setSuccess(`Verification has started — status: ${status}.`);
    } catch (error: unknown) {
      // T144: forward authoritative gate denials to the screen props even
      // when the (possibly injected) client's own callbacks are no-ops.
      // 401s already fired `onSessionExpired` on a wired client; the screen
      // envelope still renders fail-closed with no success state.
      forwardGateDenial(error, { onSessionExpiredRef, onRotationRequiredRef });
      setError(
        error instanceof Error
          ? 'Submit failed. Check your connection and try again.'
          : describeEnvelope(error),
      );
    } finally {
      setBusy(false);
    }
  };

  if (loading) {
    return (
      <View testID="onboarding-loading" style={styles.loading}>
        <ActivityIndicator size="large" />
        <Text style={styles.loadingText}>
          Loading your draft…
        </Text>
      </View>
    );
  }

  return (
    <ScrollView testID="onboarding-scroll" keyboardShouldPersistTaps="handled">
      <View testID="onboarding-form" style={styles.form}>
        <Text style={styles.title}>
          Member onboarding
        </Text>
        <Text style={styles.subtitle}>
          Complete your profile so the church can verify your membership.
        </Text>

        <TextInput
          accessibilityLabel="Display name"
          placeholder="Display name"
          value={displayName}
          onChangeText={setDisplayName}
          autoCapitalize="words"
          returnKeyType="next"
          style={styles.input}
        />
        <TextInput
          accessibilityLabel="Phone"
          placeholder="Phone"
          value={phone}
          onChangeText={setPhone}
          keyboardType="phone-pad"
          autoCapitalize="none"
          autoCorrect={false}
          returnKeyType="next"
          style={styles.input}
        />
        <TextInput
          accessibilityLabel="Email"
          placeholder="Email"
          value={email}
          onChangeText={setEmail}
          keyboardType="email-address"
          autoCapitalize="none"
          autoCorrect={false}
          returnKeyType="next"
          style={styles.input}
        />
        <TextInput
          accessibilityLabel="Street"
          placeholder="Street"
          value={street}
          onChangeText={setStreet}
          returnKeyType="next"
          style={styles.input}
        />
        <TextInput
          accessibilityLabel="City"
          placeholder="City"
          value={city}
          onChangeText={setCity}
          returnKeyType="next"
          style={styles.input}
        />
        <TextInput
          accessibilityLabel="State or region"
          placeholder="State or region"
          value={stateOrRegion}
          onChangeText={setStateOrRegion}
          returnKeyType="next"
          style={styles.input}
        />
        <TextInput
          accessibilityLabel="Country"
          placeholder="Country"
          value={country}
          onChangeText={setCountry}
          returnKeyType="next"
          style={styles.input}
        />
        <TextInput
          accessibilityLabel="Postal code"
          placeholder="Postal code"
          value={postalCode}
          onChangeText={setPostalCode}
          returnKeyType="next"
          style={styles.input}
        />

        <Text accessibilityRole="header" style={styles.sectionHeader}>Baptism</Text>
        <View style={styles.optionRow}>
          <Pressable
            onPress={() => setBaptismStatus('baptized')}
            accessibilityRole="button"
            accessibilityLabel="Baptized option"
            accessibilityState={{ selected: baptismStatus === 'baptized' }}
            style={styles.optionButton}
          >
            <Text>Baptized</Text>
          </Pressable>
          <Pressable
            onPress={() => setBaptismStatus('not_baptized')}
            accessibilityRole="button"
            accessibilityLabel="Not baptized option"
            accessibilityState={{ selected: baptismStatus === 'not_baptized' }}
            style={styles.optionButtonLast}
          >
            <Text>Not baptized</Text>
          </Pressable>
        </View>
        {baptismStatus === 'baptized' && (
          <View>
            <TextInput
              accessibilityLabel="Baptism date"
              placeholder="Baptism date"
              value={baptismDate}
              onChangeText={setBaptismDate}
              returnKeyType="next"
              style={styles.input}
            />
            <TextInput
              accessibilityLabel="Baptism place"
              placeholder="Baptism place"
              value={baptismPlace}
              onChangeText={setBaptismPlace}
              returnKeyType="next"
              style={styles.input}
            />
          </View>
        )}

        <Text accessibilityRole="header" style={styles.sectionHeader}>Holy communion</Text>
        <View style={styles.optionRow}>
          <Pressable
            onPress={() => setCommunicantStatus('communicant')}
            accessibilityRole="button"
            accessibilityLabel="Communicant option"
            accessibilityState={{ selected: communicantStatus === 'communicant' }}
            style={styles.optionButton}
          >
            <Text>Communicant</Text>
          </Pressable>
          <Pressable
            onPress={() => setCommunicantStatus('not_communicant')}
            accessibilityRole="button"
            accessibilityLabel="Not communicant option"
            accessibilityState={{ selected: communicantStatus === 'not_communicant' }}
            style={styles.optionButtonLast}
          >
            <Text>Not communicant</Text>
          </Pressable>
        </View>
        {communicantStatus === 'communicant' && (
          <View>
            <TextInput
              accessibilityLabel="Communicant date"
              placeholder="Communicant date"
              value={communicantDate}
              onChangeText={setCommunicantDate}
              returnKeyType="next"
              style={styles.input}
            />
            <TextInput
              accessibilityLabel="Communicant place"
              placeholder="Communicant place"
              value={communicantPlace}
              onChangeText={setCommunicantPlace}
              returnKeyType="next"
              style={styles.input}
            />
          </View>
        )}

        <Text accessibilityRole="header" style={styles.sectionHeader}>Passport photo</Text>
        {photoId === null && (
          <Text style={styles.missingPhotoNotice}>
            Passport photo is still missing — complete the upload to continue.
          </Text>
        )}
        <PhotoUpload
          initialPhotoId={photoId}
          initialPreviewUrl={photoPreviewUrl}
          disabled={busy}
          onPhotoUploaded={handlePhotoUploaded}
          client={photoClient}
        />

        {missingFields !== null && missingFields.length > 0 && (
          <View testID="missing-fields-list" style={styles.missingList}>
            <Text accessibilityRole="alert" style={styles.missingHeading}>
              Some fields need attention:
            </Text>
            {missingFields.map((field) => (
              <Text key={field} style={styles.missingItem}>
                • {field}
              </Text>
            ))}
          </View>
        )}

        {error !== null && (
          <Text testID="onboarding-error" accessibilityRole="alert" accessibilityLiveRegion="polite" style={styles.errorText}>
            {error}
          </Text>
        )}
        {success !== null && (
          <Text style={styles.successText}>{success}</Text>
        )}
        {savedNotice !== null && (
          <Text style={styles.savedNotice}>
            {savedNotice}
          </Text>
        )}

        <Pressable
          testID="save-draft-button"
          onPress={() => {
            void handleSaveDraft();
          }}
          accessibilityRole="button"
          accessibilityLabel="Save draft"
          style={styles.saveDraftButton}
        >
          <Text>Save draft</Text>
        </Pressable>
        <Pressable
          testID="submit-profile-button"
          onPress={() => {
            void handleSubmit();
          }}
          accessibilityRole="button"
          accessibilityLabel="Submit profile"
          style={styles.submitButton}
        >
          <Text style={styles.submitButtonText}>Submit profile</Text>
        </Pressable>
      </View>
    </ScrollView>
  );
};

// Every style is a `StyleSheet` ID built from theme tokens (no inline style
// objects): the form keeps the 375 px maxWidth layout contract and every
// input and button meets the 44 px minimum touch target.
const styles = StyleSheet.create({
  loading: {
    flex: 1,
    justifyContent: 'center',
    alignItems: 'center',
  },
  loadingText: {
    fontSize: typography.body,
    color: colors.textSecondary,
    marginTop: spacing.titleGap,
  },
  form: {
    width: '100%',
    maxWidth: NARROW_VIEWPORT_WIDTH,
    alignSelf: 'center',
    padding: spacing.screen,
  },
  title: {
    fontSize: typography.title,
    fontWeight: 'bold',
    color: colors.text,
    marginBottom: spacing.labelGap,
  },
  subtitle: {
    fontSize: typography.body,
    color: colors.textSecondary,
    marginBottom: spacing.group,
    flexShrink: 1,
  },
  input: {
    minHeight: MIN_TOUCH_TARGET,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: radius.control,
    padding: spacing.control,
    fontSize: typography.body,
    color: colors.text,
    marginBottom: spacing.control,
  },
  sectionHeader: {
    fontSize: typography.body,
    marginBottom: spacing.labelGap,
  },
  optionRow: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    marginBottom: spacing.control,
  },
  optionButton: {
    minHeight: MIN_TOUCH_TARGET,
    justifyContent: 'center',
    padding: spacing.control,
    marginRight: spacing.control,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: radius.control,
  },
  optionButtonLast: {
    minHeight: MIN_TOUCH_TARGET,
    justifyContent: 'center',
    padding: spacing.control,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: radius.control,
  },
  missingPhotoNotice: {
    fontSize: typography.body,
    color: colors.textSecondary,
    marginBottom: spacing.control,
    flexShrink: 1,
  },
  missingList: {
    marginBottom: spacing.group,
  },
  missingHeading: {
    fontSize: typography.body,
    color: colors.error,
    marginBottom: spacing.labelGap,
  },
  missingItem: {
    fontSize: typography.body,
    color: colors.error,
    flexShrink: 1,
  },
  errorText: {
    fontSize: typography.body,
    color: colors.error,
    marginBottom: spacing.control,
    flexShrink: 1,
  },
  successText: {
    fontSize: typography.body,
    color: colors.text,
    marginBottom: spacing.control,
    flexShrink: 1,
  },
  savedNotice: {
    fontSize: typography.body,
    color: colors.textSecondary,
    marginBottom: spacing.control,
    flexShrink: 1,
  },
  saveDraftButton: {
    minHeight: MIN_TOUCH_TARGET,
    justifyContent: 'center',
    alignItems: 'center',
    padding: spacing.button,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: radius.control,
    marginBottom: spacing.control,
  },
  submitButton: {
    minHeight: MIN_TOUCH_TARGET,
    justifyContent: 'center',
    alignItems: 'center',
    padding: spacing.button,
    borderRadius: radius.control,
    backgroundColor: colors.primary,
    marginBottom: spacing.group,
  },
  submitButtonText: {
    color: colors.onPrimary,
  },
});
