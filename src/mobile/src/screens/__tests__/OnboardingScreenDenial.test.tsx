/**
 * T039 [P] [US2] Mobile component tests, denials and photo rejections
 * (028-platform-stabilization T009: split from OnboardingScreen.test.tsx to
 * keep every file under 300 lines and every function under 35).
 *
 * Scope: contract P1/P4 denial states (locked, conflict, rate-limited),
 * the P3 photo rejection matrix (type, size, minimum), submit success, and
 * the 375 px layout contract (FR-122). Draft resume, validation, postal-code,
 * and consent states live in OnboardingScreen.test.tsx.
 *
 * Runner: Jest plus React Native Testing Library per plan.md (R-08).
 * Strict TS.
 */

import { fireEvent, screen, waitFor } from '@testing-library/react-native';
import {
  addressOnlyDraftBody,
  completeDraftBody,
  dropFetchStub,
  emailConflictEnvelope,
  emptyDraftBody,
  errorEnvelopeBody,
  lockedEnvelope,
  phoneConflictEnvelope,
  photoUploadSuccessBody,
  queueReplies,
  rateLimitedEnvelope,
  requestedCount,
  submitSuccessBody,
} from '../testSupport/onboardingFixtures';
import {
  expectAccessibleTouchTarget,
  expectFitsNarrowViewport,
  fillCompleteForm,
  pressButton,
  renderOnboarding,
} from '../testSupport/onboardingUi';

declare function describe(name: string, body: () => void): void;
declare function it(name: string, body: () => void | Promise<void>): void;
declare function beforeEach(body: () => void | Promise<void>): void;
declare function afterEach(body: () => void | Promise<void>): void;

beforeEach(() => {
  queueReplies([]);
});

afterEach(() => {
  dropFetchStub();
});

describe('OnboardingScreen photo rejection matrix (contract P3): type and size', () => {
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

});

describe('OnboardingScreen photo rejection matrix (contract P3): oversized', () => {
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
});

describe('OnboardingScreen photo rejection matrix (contract P3): minimum size', () => {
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

describe('OnboardingScreen denial states (contract P1/P4): locked and phone conflict', () => {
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
});

describe('OnboardingScreen denial states (contract P1/P4): email conflict and 429', () => {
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

describe('OnboardingScreen submit moves the profile to pending_verification (US2 scenario 1)', () => {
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
    expect(requestedCount()).toBe(3);
    expectFitsNarrowViewport();
  });
});

describe('OnboardingScreen 375 px layout contract (FR-122, SC-008)', () => {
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
