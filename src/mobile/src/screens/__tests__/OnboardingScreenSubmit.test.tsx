/**
 * T081 slice B - OnboardingScreen submit branches, part 1
 * (028-platform-stabilization T009: split out of
 * OnboardingScreenBranches.test.tsx to keep every file under 300 lines and
 * every function under 35).
 *
 * Covers the missing-field list, a full successful filing, explicit
 * verification statuses, and the postal-code waiver matrix.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import * as SecureStore from 'expo-secure-store';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import { OnboardingScreen } from '../../features/onboarding';
import {
  DRAFT_PATH,
  PHOTO_PATH,
  SUBMIT_PATH,
  callsOf,
  chooseNotBaptizedNotCommunicant,
  fillBasics,
  fillText,
  fullDraft,
  stubRequest,
  uploadPhotoThroughStub,
} from '../testSupport/onboardingBranchesSupport';
import type { RequestStub } from '../testSupport/onboardingBranchesSupport';

jest.mock(
  'expo-secure-store',
  () => ({
    setItemAsync: jest.fn(),
    getItemAsync: jest.fn(),
    deleteItemAsync: jest.fn(),
  })
);

const setItemMock = SecureStore.setItemAsync as unknown as jest.Mock;

beforeEach(() => {
  jest.clearAllMocks();
  setItemMock.mockImplementation(async () => undefined);
});

describe('OnboardingScreen submit: missing fields', () => {
  it('lists every missing field and files nothing', async () => {
    const stub = stubRequest(async (path) => {
      if (path === DRAFT_PATH) return { draft: null };
      return {};
    });
    render(<OnboardingScreen client={stub} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    fireEvent.press(screen.getByTestId('submit-profile-button'));
    await waitFor(() => {
      expect(screen.getByTestId('missing-fields-list')).toBeTruthy();
    });
    expect(screen.getByText('• Display name')).toBeTruthy();
    expect(screen.getByText('• Passport photo')).toBeTruthy();
    expect(callsOf(stub).some(([path]) => path === SUBMIT_PATH)).toBe(false);
  });
});

describe('OnboardingScreen submit: complete profile', () => {
  it('files a complete profile with the default verification status', async () => {
    const stub = await renderCompleteProfileForm();
    fireEvent.press(screen.getByTestId('submit-profile-button'));
    await waitFor(() => {
      expect(screen.getByText(/Verification has started/)).toBeTruthy();
    });
    expectFiledCompleteProfile(stub);
  });
});

/** Renders the form, fills every required value, and uploads the photo. */
async function renderCompleteProfileForm(): Promise<RequestStub> {
  const stub = stubRequest(async (path) => {
    if (path === DRAFT_PATH) return { draft: null };
    if (path === PHOTO_PATH) return { photoId: 'p-1', previewUrl: 'https://media.test/p-1' };
    return {};
  });
  render(<OnboardingScreen client={stub} />);
  await waitFor(() => {
    expect(screen.getByTestId('onboarding-form')).toBeTruthy();
  });
  fillBasics('Nigeria', '100001');
  fireEvent.press(screen.getByText('Baptized'));
  fillText('Baptism date', '2020-04-12');
  fillText('Baptism place', 'Lagos');
  fireEvent.press(screen.getByText('Communicant'));
  fillText('Communicant date', '2021-05-30');
  fillText('Communicant place', 'Lagos');
  await uploadPhotoThroughStub();
  return stub;
}

function expectFiledCompleteProfile(stub: RequestStub): void {
  expect(screen.getByText(/pending_verification/)).toBeTruthy();
  const post = callsOf(stub).find(([path]) => path === SUBMIT_PATH);
  expect(post).toBeTruthy();
  const sent = JSON.parse(String(post?.[1]?.body ?? '{}')) as Record<string, unknown>;
  expect(sent).toMatchObject({
    displayName: 'Adaeze Okafor',
    country: 'Nigeria',
    postalCode: '100001',
    baptismStatus: 'baptized',
    baptismDate: '2020-04-12',
    communicantStatus: 'communicant',
    communicantDate: '2021-05-30',
    photoId: 'p-1',
  });
  expect(typeof sent.idempotencyKey).toBe('string');
}

describe('OnboardingScreen submit: explicit verification status', () => {
  it('surfaces an explicit verification status', async () => {
    const stub = stubRequest(async (path) => {
      if (path === DRAFT_PATH) return { draft: fullDraft() };
      if (path === SUBMIT_PATH) return { verificationStatus: 'verified' };
      return {};
    });
    render(<OnboardingScreen client={stub} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    fireEvent.press(screen.getByTestId('submit-profile-button'));
    await waitFor(() => {
      expect(screen.getByText(/status: verified/)).toBeTruthy();
    });
  });
});

describe('OnboardingScreen submit: postal-code waiver', () => {
  it('waives the postal code for no-postcode countries', async () => {
    const stub = stubRequest(async (path) => {
      if (path === DRAFT_PATH) return { draft: null };
      if (path === PHOTO_PATH) return { photoId: 'p-ug', previewUrl: 'https://media.test/p-ug' };
      return {};
    });
    render(<OnboardingScreen client={stub} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    fillBasics('  UGANDA  ', '');
    chooseNotBaptizedNotCommunicant();
    await uploadPhotoThroughStub();
    fireEvent.press(screen.getByTestId('submit-profile-button'));
    await waitFor(() => {
      expect(screen.getByText(/Verification has started/)).toBeTruthy();
    });
    expect(callsOf(stub).some(([path]) => path === SUBMIT_PATH)).toBe(true);
  });
});

describe('OnboardingScreen submit: postal code stays required', () => {
  it('still requires the postal code for postcode countries and unknown countries', async () => {
    for (const country of ['Kenya', 'Atlantis']) {
      const stub = stubRequest(async (path) => {
        if (path === DRAFT_PATH) return { draft: null };
        if (path === PHOTO_PATH) return { photoId: 'p-1' };
        return {};
      });
      const rendered = render(<OnboardingScreen client={stub} />);
      await waitFor(() => {
        expect(screen.getByTestId('onboarding-form')).toBeTruthy();
      });
      fillBasics(country, '');
      fireEvent.press(screen.getByText('Baptized'));
      fillText('Baptism date', '2020-04-12');
      fillText('Baptism place', 'Lagos');
      fireEvent.press(screen.getByText('Communicant'));
      fillText('Communicant date', '2021-05-30');
      fillText('Communicant place', 'Lagos');
      await uploadPhotoThroughStub();
      fireEvent.press(screen.getByTestId('submit-profile-button'));
      await waitFor(() => {
        expect(screen.getByText('• Postal code')).toBeTruthy();
      });
      expect(callsOf(stub).some(([path]) => path === SUBMIT_PATH)).toBe(false);
      rendered.unmount();
    }
  });
});
