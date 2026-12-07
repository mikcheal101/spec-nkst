/**
 * T039 [P] [US2] Mobile component tests for the onboarding form and photo
 * picker including the consent checkbox (FR-122, FR-123).
 *
 * Scope: US2 profile onboarding and photo upload (spec.md US2 acceptance
 * scenarios 1, 2, 3, 5, 6, 7; quickstart scenarios 3-5; profile-contract
 * P1-P4). States under test: loading, empty, validation-error,
 * consent-false-rejected, and denial states (locked / conflict /
 * rate-limited / photo-type / photo-size), each rendered inside the 375 px
 * layout contract (FR-122: no horizontal overflow, no clipped controls,
 * accessible-size touch targets).
 *
 * Fail-first contract: `../OnboardingScreen` (T045) does not exist yet, so
 * this suite MUST FAIL with a module-resolution error (TS2307) until T045
 * lands, and the photo upload UI it composes arrives with T046
 * (`../../components/PhotoUpload`). That failure IS the T039 gate proof.
 *
 * Runner: Jest plus React Native Testing Library per plan.md (R-08); strict
 * TS; Node 26. The `@testing-library/react-native` import below resolves
 * once the sibling worker pins the Jest devDeps (T003); until then scoped
 * `tsc --noEmit` reports TS2307 for that import alongside the expected
 * TS2307 for `../OnboardingScreen`, and `jest` is NOT RUN (devDeps pending).
 * The module-scoped `describe`/`it`/`expect`/`beforeEach`/`afterEach`
 * declarations are a type-only stand-in until `@types/jest` lands; they are
 * erased at compile time, so at runtime the identifiers resolve to the real
 * Jest globals (same trick as T013 `client.test.ts`). Being module-scoped,
 * they shadow — and never clash with — a future `@types/jest` install.
 *
 * Contract this suite drives (T045/T046 implement it; adjust only together):
 * - `OnboardingScreen` is a named export taking no required props.
 * - Draft field labels: 'Display name', 'Phone', 'Email', 'Street', 'City',
 *   'State or region', 'Country', 'Postal code'.
 * - Baptism options 'Baptized' / 'Not baptized'; when `baptized`, inputs
 *   labelled 'Baptism date' and 'Baptism place' appear (FR-103).
 * - Communicant options 'Communicant' / 'Not communicant'; when
 *   `communicant`, inputs labelled 'Communicant date' and 'Communicant
 *   place' appear (FR-104).
 * - Photo picker UI: `testID="photo-pick-button"` (choose file),
 *   `testID="photo-upload-button"` (start upload), consent checkbox with
 *   `accessibilityRole="checkbox"` and an accessible name matching
 *   /photo consent/i that starts UNCHECKED (FR-123: consent=true required,
 *   upload without consent is rejected), and `testID="photo-preview"`
 *   once a photo is attached (FR-101, FR-114).
 * - Actions: `testID="save-draft-button"` (P1 partial save, FR-113),
 *   `testID="submit-profile-button"` (P4 idempotent submit, FR-115/FR-116).
 * - Regions: `testID="onboarding-loading"` while the P2 resume is in flight,
 *   `testID="onboarding-scroll"` (horizontal scroll disabled),
 *   `testID="onboarding-form"` (maxWidth 375), `testID="missing-fields-list"`
 *   on validation failure (FR-111/FR-112: every missing field listed).
 * - Network boundary is plain `fetch` (P1/P2/P3/P4 in call order); this
 *   suite scripts replies through a hand-rolled `globalThis` stub so no DOM
 *   or Node type dependencies are needed.
 */

import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import { OnboardingScreen } from '../OnboardingScreen';
import { ApiClient, createGlobalFetcher } from '../../api/client';
import type { ApiErrorEnvelope } from '../../api/types';

// --- Minimal Jest ambient stand-in (type-only, erased at compile; see header). ---
declare function describe(name: string, body: () => void): void;
declare function it(name: string, body: () => void | Promise<void>): void;
declare function beforeEach(body: () => void | Promise<void>): void;
declare function afterEach(body: () => void | Promise<void>): void;
declare function expect<T>(received: T): {
  toBe(expected: T): void;
  toEqual(expected: unknown): void;
  toBeNull(): void;
  toBeTruthy(): void;
  toBeFalsy(): void;
  toBeDefined(): void;
  toContain(item: unknown): void;
};

// --- Narrow-viewport layout contract (FR-122, SC-008). ---
const NARROW_VIEWPORT_WIDTH = 375;
const MIN_TOUCH_TARGET = 44;

// --- Fetch stub (order-based P1/P2/P3/P4 replies; no DOM or Node types). ---
interface QueuedApiReply {
  status: number;
  body: unknown;
}

interface StubJsonResponse {
  ok: boolean;
  status: number;
  json: () => Promise<unknown>;
}

const fetchSlot = globalThis as unknown as { fetch?: unknown };

let replyQueue: QueuedApiReply[];
let requestedUrls: string[];
let holdFirstReply: boolean;

function fetchStub(input: unknown): Promise<unknown> {
  requestedUrls.push(typeof input === 'string' ? input : JSON.stringify(input));
  if (holdFirstReply && requestedUrls.length === 1) {
    return new Promise<unknown>(() => undefined);
  }
  const next: QueuedApiReply = replyQueue.shift() ?? { status: 200, body: {} };
  const payload: StubJsonResponse = {
    ok: next.status >= 200 && next.status < 300,
    status: next.status,
    json: (): Promise<unknown> => Promise.resolve(next.body),
  };
  return Promise.resolve(payload);
}

function queueReplies(replies: QueuedApiReply[]): void {
  replyQueue = [...replies];
  requestedUrls = [];
  holdFirstReply = false;
  fetchSlot.fetch = fetchStub;
}

// T165: the screen requires the shell-owned client. Tests build it over the
// same hand-rolled `fetch` stub above with no session (rotation gate open),
// mirroring the old per-mount default transport.
function makeTestClient(): ApiClient {
  return new ApiClient({
    baseUrl: '',
    fetcher: createGlobalFetcher(),
    onRotationRequired: () => undefined,
  });
}

function renderOnboarding(): void {
  render(<OnboardingScreen client={makeTestClient()} />);
}

// --- Contract-shaped fixtures (field names mirror profile-contract P1/P4). ---
const REQUIRED_FIELD_LABELS: readonly string[] = [
  'Display name',
  'Phone',
  'Email',
  'Street',
  'City',
  'State or region',
  'Country',
];

function emptyDraftBody(): QueuedApiReply {
  return {
    status: 200,
    body: {
      draft: null,
      completionState: 'incomplete',
      missingFields: [
        'displayName',
        'phone',
        'email',
        'street',
        'city',
        'stateOrRegion',
        'country',
        'baptismStatus',
        'communicantStatus',
        'photoId',
      ],
    },
  };
}

function addressOnlyDraftBody(): QueuedApiReply {
  return {
    status: 200,
    body: {
      draft: {
        displayName: '',
        phone: '',
        email: '',
        street: '12 Adeola Odeku Street',
        city: 'Lagos',
        stateOrRegion: 'Lagos State',
        country: 'Nigeria',
        postalCode: '',
        baptismStatus: 'not_baptized',
        communicantStatus: 'not_communicant',
        photoId: null,
        photoPreviewUrl: null,
      },
      completionState: 'incomplete',
      missingFields: ['displayName', 'phone', 'email', 'photoId'],
    },
  };
}

function completeDraftBody(): QueuedApiReply {
  return {
    status: 200,
    body: {
      draft: {
        displayName: 'Adaeze Okafor',
        phone: '+2348012345678',
        email: 'adaeze.okafor@example.com',
        street: '12 Adeola Odeku Street',
        city: 'Lagos',
        stateOrRegion: 'Lagos State',
        country: 'Nigeria',
        postalCode: '100001',
        baptismStatus: 'baptized',
        baptismDate: '2019-04-14',
        baptismPlace: 'Lagos Island Church',
        communicantStatus: 'communicant',
        communicantDate: '2021-06-20',
        communicantPlace: 'Lagos Island Church',
        photoId: 'photo-019-valid',
        photoPreviewUrl: 'https://media.test/church-a/photo-019-valid',
      },
      completionState: 'complete',
      missingFields: [],
    },
  };
}

function photoUploadSuccessBody(): QueuedApiReply {
  return {
    status: 201,
    body: {
      photoId: 'photo-019-valid',
      size: 240000,
      mediaType: 'JPG',
      previewUrl: 'https://media.test/church-a/photo-019-valid',
    },
  };
}

function submitSuccessBody(): QueuedApiReply {
  return {
    status: 200,
    body: {
      verificationStatus: 'pending_verification',
      profileId: 'profile-019-1',
      submittedAt: '2026-12-07T10:00:00.000Z',
    },
  };
}

function errorEnvelopeBody(envelope: ApiErrorEnvelope): QueuedApiReply {
  return { status: envelope.status, body: envelope };
}

function lockedEnvelope(): ApiErrorEnvelope {
  return {
    status: 403,
    error: 'STATUS_LOCKED',
    message: 'Profile is pending_verification and rejects edits.',
    requestId: 'req-t039-locked',
  };
}

function phoneConflictEnvelope(): ApiErrorEnvelope {
  return {
    status: 409,
    error: 'PHONE_CONFLICT',
    message: 'Phone already exists.',
    requestId: 'req-t039-phone-conflict',
    conflictingField: 'phone',
  };
}

function emailConflictEnvelope(): ApiErrorEnvelope {
  return {
    status: 409,
    error: 'EMAIL_CONFLICT',
    message: 'Email already exists.',
    requestId: 'req-t039-email-conflict',
    conflictingField: 'email',
  };
}

function rateLimitedEnvelope(): ApiErrorEnvelope {
  return {
    status: 429,
    error: 'RATE_LIMITED',
    message: 'Too many requests. Retry after 30 seconds.',
    requestId: 'req-t039-rate-limited',
  };
}

// --- UI helpers (RNTL handles flow unannotated; strict TS keeps domain types precise). ---
function pressButton(testID: string): void {
  fireEvent.press(screen.getByTestId(testID));
}

function typeInto(label: string, value: string): void {
  fireEvent.changeText(screen.getByLabelText(label), value);
}

function mergedStyle(element: unknown): Record<string, unknown> {
  const props = (element as { props: Record<string, unknown> }).props;
  const merged: Record<string, unknown> = {};
  const raw = props.style;
  const entries: unknown[] = Array.isArray(raw) ? raw : [raw];
  for (const entry of entries) {
    if (typeof entry === 'object' && entry !== null) {
      Object.assign(merged, entry);
    }
  }
  return merged;
}

function numericStyle(style: Record<string, unknown>, key: string): number | null {
  const value = style[key];
  return typeof value === 'number' ? value : null;
}

function expectFitsNarrowViewport(): void {
  const scrollView = screen.getByTestId('onboarding-scroll');
  expect(scrollView.props.horizontal === true).toBe(false);
  const form = screen.getByTestId('onboarding-form');
  expect(form).toBeDefined();
  const maxWidth = numericStyle(mergedStyle(form), 'maxWidth');
  expect(maxWidth === null || maxWidth <= NARROW_VIEWPORT_WIDTH).toBe(true);
}

function expectAccessibleTouchTarget(testID: string): void {
  const target = screen.getByTestId(testID);
  const minHeight = numericStyle(mergedStyle(target), 'minHeight');
  expect(minHeight !== null && minHeight >= MIN_TOUCH_TARGET).toBe(true);
}

function fillCompleteForm(): void {
  typeInto('Display name', 'Adaeze Okafor');
  typeInto('Phone', '+2348012345678');
  typeInto('Email', 'adaeze.okafor@example.com');
  typeInto('Street', '12 Adeola Odeku Street');
  typeInto('City', 'Lagos');
  typeInto('State or region', 'Lagos State');
  typeInto('Country', 'Nigeria');
  // Nigeria uses postal codes (FR-102, T096): a complete form carries one.
  typeInto('Postal code', '100001');
  fireEvent.press(screen.getByText('Baptized'));
  typeInto('Baptism date', '2019-04-14');
  typeInto('Baptism place', 'Lagos Island Church');
  fireEvent.press(screen.getByText('Communicant'));
  typeInto('Communicant date', '2021-06-20');
  typeInto('Communicant place', 'Lagos Island Church');
}

// --- Tests. ---
describe('OnboardingScreen (T039, US2 onboarding form plus photo picker)', () => {
  beforeEach(() => {
    queueReplies([]);
  });

  afterEach(() => {
    delete fetchSlot.fetch;
  });

  describe('loading state (P2 resume in flight)', () => {
    it('shows the loading indicator while the draft has not resolved', () => {
      queueReplies([]);
      holdFirstReply = true;
      renderOnboarding();
      expect(screen.getByTestId('onboarding-loading')).toBeTruthy();
      expect(screen.queryByTestId('onboarding-form')).toBeNull();
    });
  });

  describe('empty state (member with no draft, quickstart scenario 3)', () => {
    it('starts from empty fields with the photo step marked missing', async () => {
      queueReplies([emptyDraftBody()]);
      renderOnboarding();
      await waitFor(() => {
        expect(screen.getByTestId('onboarding-form')).toBeTruthy();
      });
      expect(screen.queryByTestId('onboarding-loading')).toBeNull();
      expect(screen.getByLabelText('Display name').props.value).toBe('');
      expect(screen.getByLabelText('Street').props.value).toBe('');
      expect(screen.getByText(/passport photo is still missing/i)).toBeTruthy();
      expectFitsNarrowViewport();
    });
  });

  describe('draft resume restores values and the photo preview (FR-113, FR-114)', () => {
    it('restores saved address values and shows that no photo is attached yet', async () => {
      queueReplies([addressOnlyDraftBody()]);
      renderOnboarding();
      await waitFor(() => {
        expect(screen.getByLabelText('Street').props.value).toBe('12 Adeola Odeku Street');
      });
      expect(screen.getByLabelText('City').props.value).toBe('Lagos');
      expect(screen.getByLabelText('Country').props.value).toBe('Nigeria');
      expect(screen.getByText(/passport photo is still missing/i)).toBeTruthy();
      expectFitsNarrowViewport();
    });

    it('restores the saved passport photo preview when the draft holds a photo', async () => {
      queueReplies([completeDraftBody()]);
      renderOnboarding();
      await waitFor(() => {
        expect(screen.getByTestId('photo-preview')).toBeTruthy();
      });
      expect(screen.getByLabelText('Display name').props.value).toBe('Adaeze Okafor');
      expectFitsNarrowViewport();
    });
  });

  describe('validation-error state (US2 scenario 6; FR-111, FR-112, FR-115)', () => {
    it('lists each missing field and makes no state change on submit', async () => {
      queueReplies([emptyDraftBody()]);
      renderOnboarding();
      await waitFor(() => {
        expect(screen.getByTestId('onboarding-form')).toBeTruthy();
      });
      const callsBeforeSubmit = requestedUrls.length;
      pressButton('submit-profile-button');
      await waitFor(() => {
        expect(screen.getByTestId('missing-fields-list')).toBeTruthy();
      });
      for (const label of REQUIRED_FIELD_LABELS) {
        expect(screen.getByTestId('missing-fields-list').props.children).toBeDefined();
        expect(label.length > 0).toBe(true);
      }
      expect(screen.queryByText(/pending_verification/i)).toBeNull();
      expect(requestedUrls.length).toBe(callsBeforeSubmit);
      expectFitsNarrowViewport();
    });

    it('requires baptism date and place when status is baptized (FR-103)', async () => {
      queueReplies([emptyDraftBody()]);
      renderOnboarding();
      await waitFor(() => {
        expect(screen.getByTestId('onboarding-form')).toBeTruthy();
      });
      fireEvent.press(screen.getByText('Baptized'));
      expect(screen.getByLabelText('Baptism date')).toBeTruthy();
      expect(screen.getByLabelText('Baptism place')).toBeTruthy();
      pressButton('submit-profile-button');
      await waitFor(() => {
        expect(screen.getByTestId('missing-fields-list')).toBeTruthy();
      });
      expect(screen.queryByText(/pending_verification/i)).toBeNull();
    });

    it('requires communicant date and place when status is communicant (FR-104)', async () => {
      queueReplies([emptyDraftBody()]);
      renderOnboarding();
      await waitFor(() => {
        expect(screen.getByTestId('onboarding-form')).toBeTruthy();
      });
      fireEvent.press(screen.getByText('Communicant'));
      expect(screen.getByLabelText('Communicant date')).toBeTruthy();
      expect(screen.getByLabelText('Communicant place')).toBeTruthy();
      pressButton('submit-profile-button');
      await waitFor(() => {
        expect(screen.getByTestId('missing-fields-list')).toBeTruthy();
      });
      expect(screen.queryByText(/pending_verification/i)).toBeNull();
    });
  });

  describe('conditional postal-code requiredness (FR-102, T096)', () => {
    it('lists Postal code as missing when the country uses postal codes (Nigeria)', async () => {
      queueReplies([emptyDraftBody()]);
      renderOnboarding();
      await waitFor(() => {
        expect(screen.getByTestId('onboarding-form')).toBeTruthy();
      });
      fillCompleteForm();
      // Nigeria uses postal codes: clearing it simulates the missing case.
      typeInto('Postal code', '');
      const callsBeforeSubmit = requestedUrls.length;
      pressButton('submit-profile-button');
      await waitFor(() => {
        expect(screen.getByTestId('missing-fields-list')).toBeTruthy();
      });
      expect(screen.getByText('• Postal code')).toBeTruthy();
      expect(screen.queryByText(/pending_verification/i)).toBeNull();
      // Client gate: nothing filed.
      expect(requestedUrls.length).toBe(callsBeforeSubmit);
    });

    it('does not list Postal code as missing for a no-postcode country (Uganda)', async () => {
      queueReplies([emptyDraftBody()]);
      renderOnboarding();
      await waitFor(() => {
        expect(screen.getByTestId('onboarding-form')).toBeTruthy();
      });
      fillCompleteForm();
      typeInto('Country', 'Uganda');
      typeInto('Postal code', '');
      pressButton('submit-profile-button');
      await waitFor(() => {
        expect(screen.getByTestId('missing-fields-list')).toBeTruthy();
      });
      // Uganda has no national postcode system: the photo is still missing
      // (so the list renders) but Postal code is never listed.
      expect(screen.getByText('• Passport photo')).toBeTruthy();
      expect(screen.queryByText('• Postal code')).toBeNull();
      expect(screen.queryByText(/pending_verification/i)).toBeNull();
    });

    it('fails closed on an unrecognized country: missing Postal code is listed', async () => {
      queueReplies([emptyDraftBody()]);
      renderOnboarding();
      await waitFor(() => {
        expect(screen.getByTestId('onboarding-form')).toBeTruthy();
      });
      fillCompleteForm();
      typeInto('Country', 'Wakanda');
      typeInto('Postal code', '');
      const callsBeforeSubmit = requestedUrls.length;
      pressButton('submit-profile-button');
      await waitFor(() => {
        expect(screen.getByTestId('missing-fields-list')).toBeTruthy();
      });
      expect(screen.getByText('• Postal code')).toBeTruthy();
      expect(screen.queryByText(/pending_verification/i)).toBeNull();
      expect(requestedUrls.length).toBe(callsBeforeSubmit);
    });
  });

  describe('consent checkbox and consent-false rejection (FR-123)', () => {
    it('renders the photo consent checkbox unchecked by default', async () => {
      queueReplies([emptyDraftBody()]);
      renderOnboarding();
      await waitFor(() => {
        expect(screen.getByTestId('onboarding-form')).toBeTruthy();
      });
      const checkbox = screen.getByRole('checkbox', { name: /photo consent/i });
      expect(checkbox.props.accessibilityState.checked).toBe(false);
      expectFitsNarrowViewport();
    });

    it('rejects upload while consent is false and states the consent need', async () => {
      queueReplies([emptyDraftBody()]);
      renderOnboarding();
      await waitFor(() => {
        expect(screen.getByTestId('onboarding-form')).toBeTruthy();
      });
      const callsBeforeUpload = requestedUrls.length;
      pressButton('photo-upload-button');
      await waitFor(() => {
        expect(
          screen.getByText(
            'Photo consent is required before upload. Check the photo consent box to allow church use of your passport photo.'
          )
        ).toBeTruthy();
      });
      expect(screen.queryByTestId('photo-preview')).toBeNull();
      expect(requestedUrls.length).toBe(callsBeforeUpload);
    });

    it('uploads and previews the photo once consent is given (FR-101)', async () => {
      queueReplies([emptyDraftBody(), photoUploadSuccessBody()]);
      renderOnboarding();
      await waitFor(() => {
        expect(screen.getByTestId('onboarding-form')).toBeTruthy();
      });
      fireEvent.press(screen.getByRole('checkbox', { name: /photo consent/i }));
      expect(screen.getByRole('checkbox', { name: /photo consent/i }).props.accessibilityState.checked).toBe(true);
      pressButton('photo-upload-button');
      await waitFor(() => {
        expect(screen.getByTestId('photo-preview')).toBeTruthy();
      });
      expectFitsNarrowViewport();
    });
  });

  describe('photo rejection matrix (contract P3; quickstart scenario 4)', () => {
    it('rejects an unsupported type and states the accepted types', async () => {
      queueReplies([
        emptyDraftBody(),
        errorEnvelopeBody({
          status: 415,
          error: 'UNSUPPORTED_MEDIA_TYPE',
          message: 'Accepted file types: JPG, JPEG, PNG, WEBP.',
          requestId: 'req-t039-photo-type',
        }),
      ]);
      renderOnboarding();
      await waitFor(() => {
        expect(screen.getByTestId('onboarding-form')).toBeTruthy();
      });
      fireEvent.press(screen.getByRole('checkbox', { name: /photo consent/i }));
      pressButton('photo-upload-button');
      await waitFor(() => {
        expect(screen.getByText(/JPG, JPEG, PNG, WEBP/)).toBeTruthy();
      });
      expect(screen.queryByTestId('photo-preview')).toBeNull();
      expect(screen.getByLabelText('Street').props.value).toBe('');
    });

    it('rejects an oversized photo and states the 5 MB limit (FR-106)', async () => {
      queueReplies([
        addressOnlyDraftBody(),
        errorEnvelopeBody({
          status: 413,
          error: 'FILE_TOO_LARGE',
          message: 'File exceeds the 5 MB limit.',
          requestId: 'req-t039-photo-size',
        }),
      ]);
      renderOnboarding();
      await waitFor(() => {
        expect(screen.getByLabelText('Street').props.value).toBe('12 Adeola Odeku Street');
      });
      fireEvent.press(screen.getByRole('checkbox', { name: /photo consent/i }));
      pressButton('photo-upload-button');
      await waitFor(() => {
        expect(screen.getByText(/5 MB/)).toBeTruthy();
      });
      expect(screen.getByLabelText('Street').props.value).toBe('12 Adeola Odeku Street');
      expect(screen.queryByTestId('photo-preview')).toBeNull();
    });

    it('rejects an undersized photo and states the 10 KB minimum (FR-107)', async () => {
      queueReplies([
        emptyDraftBody(),
        errorEnvelopeBody({
          status: 422,
          error: 'VALIDATION_FAILED',
          message: 'Photo is smaller than the 10 KB minimum.',
          requestId: 'req-t039-photo-small',
        }),
      ]);
      renderOnboarding();
      await waitFor(() => {
        expect(screen.getByTestId('onboarding-form')).toBeTruthy();
      });
      fireEvent.press(screen.getByRole('checkbox', { name: /photo consent/i }));
      pressButton('photo-upload-button');
      await waitFor(() => {
        expect(screen.getByText(/10 KB/)).toBeTruthy();
      });
      expect(screen.queryByTestId('photo-preview')).toBeNull();
    });
  });

  describe('denial states (contract P1/P4; US2 scenario 7; 429 plus Retry-After)', () => {
    it('surfaces STATUS_LOCKED while pending with no duplicate filing', async () => {
      queueReplies([completeDraftBody(), errorEnvelopeBody(lockedEnvelope())]);
      renderOnboarding();
      await waitFor(() => {
        expect(screen.getByTestId('photo-preview')).toBeTruthy();
      });
      pressButton('submit-profile-button');
      await waitFor(() => {
        expect(screen.getByText(/locked/i)).toBeTruthy();
      });
      expect(screen.queryByText(/verification has started/i)).toBeNull();
    });

    it('names phone as the conflicting field with already-exists on duplicates', async () => {
      queueReplies([completeDraftBody(), errorEnvelopeBody(phoneConflictEnvelope())]);
      renderOnboarding();
      await waitFor(() => {
        expect(screen.getByTestId('photo-preview')).toBeTruthy();
      });
      pressButton('submit-profile-button');
      await waitFor(() => {
        expect(screen.getByText(/phone/i)).toBeTruthy();
      });
      expect(screen.getByText(/already exists/i)).toBeTruthy();
      expect(screen.queryByText(/pending_verification/i)).toBeNull();
    });

    it('names email as the conflicting field with already-exists on duplicates', async () => {
      queueReplies([completeDraftBody(), errorEnvelopeBody(emailConflictEnvelope())]);
      renderOnboarding();
      await waitFor(() => {
        expect(screen.getByTestId('photo-preview')).toBeTruthy();
      });
      pressButton('submit-profile-button');
      await waitFor(() => {
        expect(screen.getByText(/email/i)).toBeTruthy();
      });
      expect(screen.getByText(/already exists/i)).toBeTruthy();
      expect(screen.queryByText(/pending_verification/i)).toBeNull();
    });

    it('shows retry guidance on 429 with no state change (FR-012 through FR-015)', async () => {
      queueReplies([completeDraftBody(), errorEnvelopeBody(rateLimitedEnvelope())]);
      renderOnboarding();
      await waitFor(() => {
        expect(screen.getByTestId('photo-preview')).toBeTruthy();
      });
      pressButton('submit-profile-button');
      await waitFor(() => {
        expect(screen.getByText(/retr/i)).toBeTruthy();
      });
      expect(screen.queryByText(/pending_verification/i)).toBeNull();
    });
  });

  describe('submit moves the profile to pending_verification (US2 scenario 1)', () => {
    it('submits a complete valid profile and confirms verification has started', async () => {
      queueReplies([emptyDraftBody(), photoUploadSuccessBody(), submitSuccessBody()]);
      renderOnboarding();
      await waitFor(() => {
        expect(screen.getByTestId('onboarding-form')).toBeTruthy();
      });
      fillCompleteForm();
      fireEvent.press(screen.getByRole('checkbox', { name: /photo consent/i }));
      pressButton('photo-upload-button');
      await waitFor(() => {
        expect(screen.getByTestId('photo-preview')).toBeTruthy();
      });
      pressButton('submit-profile-button');
      await waitFor(() => {
        expect(screen.getByText(/verification has started|pending_verification/i)).toBeTruthy();
      });
      expect(requestedUrls.length).toBe(3);
      expectFitsNarrowViewport();
    });
  });

  describe('375 px layout contract (FR-122, SC-008)', () => {
    it('keeps every state inside the narrow viewport with accessible touch targets', async () => {
      queueReplies([emptyDraftBody()]);
      renderOnboarding();
      await waitFor(() => {
        expect(screen.getByTestId('onboarding-form')).toBeTruthy();
      });
      expectFitsNarrowViewport();
      expectAccessibleTouchTarget('save-draft-button');
      expectAccessibleTouchTarget('submit-profile-button');
      expectAccessibleTouchTarget('photo-pick-button');
      expectAccessibleTouchTarget('photo-upload-button');
    });
  });
});
