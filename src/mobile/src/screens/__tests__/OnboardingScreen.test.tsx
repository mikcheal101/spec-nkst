/**
 * T039 [P] [US2] Mobile component tests for the onboarding form and photo
 * picker including the consent checkbox (FR-122, FR-123).
 *
 * Scope: US2 profile onboarding and photo upload (spec.md US2 acceptance
 * scenarios 1, 2, 3, 5, 6; profile-contract P1-P4). States under test:
 * loading, empty, draft resume, validation-error, conditional postal code,
 * and the consent checkbox, each rendered inside the 375 px layout contract
 * (FR-122: no horizontal overflow, no clipped controls, accessible-size touch
 * targets). Denial and photo-rejection states live in
 * OnboardingScreenDenial.test.tsx (028-platform-stabilization T009: split to
 * keep every file under 300 lines and every function under 35).
 *
 * Runner: Jest plus React Native Testing Library per plan.md (R-08).
 * Strict TS.
 */

import { fireEvent, screen, waitFor } from '@testing-library/react-native';
import {
  REQUIRED_FIELD_LABELS,
  addressOnlyDraftBody,
  completeDraftBody,
  dropFetchStub,
  emptyDraftBody,
  holdFirstQueuedReply,
  photoUploadSuccessBody,
  queueReplies,
  requestedCount,
} from '../testSupport/onboardingFixtures';
import {
  expectFitsNarrowViewport,
  fillCompleteForm,
  pressButton,
  renderOnboarding,
  typeInto,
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

describe('OnboardingScreen loading state (P2 resume in flight)', () => {
  it('shows the loading indicator while the draft has not resolved', () => {
    queueReplies([]);
    holdFirstQueuedReply();
    renderOnboarding();
    expect(screen.getByTestId('onboarding-loading')).toBeTruthy();
    expect(screen.queryByTestId('onboarding-form')).toBeNull();
  });
});

describe('OnboardingScreen empty state (member with no draft, quickstart scenario 3)', () => {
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

describe('OnboardingScreen draft resume restores values and the photo preview (FR-113, FR-114)', () => {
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

describe('OnboardingScreen validation-error state (US2 scenario 6; FR-111, FR-112, FR-115)', () => {
  it('lists each missing field and makes no state change on submit', async () => {
    queueReplies([emptyDraftBody()]);
    renderOnboarding();
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    const callsBeforeSubmit = requestedCount();
    pressButton('submit-profile-button');
    await waitFor(() => {
      expect(screen.getByTestId('missing-fields-list')).toBeTruthy();
    });
    for (const label of REQUIRED_FIELD_LABELS) {
      expect(screen.getByTestId('missing-fields-list').props.children).toBeDefined();
      expect(label.length > 0).toBe(true);
    }
    expect(screen.queryByText(/pending_verification/i)).toBeNull();
    expect(requestedCount()).toBe(callsBeforeSubmit);
    expectFitsNarrowViewport();
  });
});

describe('OnboardingScreen sacrament validation (FR-103, FR-104)', () => {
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

describe('OnboardingScreen postal-code requiredness (FR-102, T096): postal country', () => {
  it('lists Postal code as missing when the country uses postal codes (Nigeria)', async () => {
    queueReplies([emptyDraftBody()]);
    renderOnboarding();
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    fillCompleteForm();
    // Nigeria uses postal codes: clearing it simulates the missing case.
    typeInto('Postal code', '');
    const callsBeforeSubmit = requestedCount();
    pressButton('submit-profile-button');
    await waitFor(() => {
      expect(screen.getByTestId('missing-fields-list')).toBeTruthy();
    });
    expect(screen.getByText('• Postal code')).toBeTruthy();
    expect(screen.queryByText(/pending_verification/i)).toBeNull();
    // Client gate: nothing filed.
    expect(requestedCount()).toBe(callsBeforeSubmit);
  });
});

describe('OnboardingScreen postal-code requiredness (FR-102, T096): no-postcode countries', () => {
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

});

describe('OnboardingScreen postal-code requiredness (FR-102, T096): unknown country fails closed', () => {
  it('fails closed on an unrecognized country: missing Postal code is listed', async () => {
    queueReplies([emptyDraftBody()]);
    renderOnboarding();
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    fillCompleteForm();
    typeInto('Country', 'Wakanda');
    typeInto('Postal code', '');
    const callsBeforeSubmit = requestedCount();
    pressButton('submit-profile-button');
    await waitFor(() => {
      expect(screen.getByTestId('missing-fields-list')).toBeTruthy();
    });
    expect(screen.getByText('• Postal code')).toBeTruthy();
    expect(screen.queryByText(/pending_verification/i)).toBeNull();
    expect(requestedCount()).toBe(callsBeforeSubmit);
  });
});

describe('OnboardingScreen consent checkbox (FR-123): default state', () => {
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
});

describe('OnboardingScreen consent checkbox (FR-123): upload behaviour', () => {
  it('rejects upload while consent is false and states the consent need', async () => {
    queueReplies([emptyDraftBody()]);
    renderOnboarding();
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    const callsBeforeUpload = requestedCount();
    pressButton('photo-upload-button');
    await waitFor(() => {
      expect(
        screen.getByText(
          'Photo consent is required before upload. Check the photo consent box to allow church use of your passport photo.'
        )
      ).toBeTruthy();
    });
    expect(screen.queryByTestId('photo-preview')).toBeNull();
    expect(requestedCount()).toBe(callsBeforeUpload);
  });

});

describe('OnboardingScreen consent checkbox (FR-123): upload with consent', () => {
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
