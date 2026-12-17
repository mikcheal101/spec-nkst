/**
 * T081 slice B - OnboardingScreen submit branches, part 2
 * (028-platform-stabilization T009: split out of
 * OnboardingScreenBranches.test.tsx to keep every file under 300 lines and
 * every function under 35).
 *
 * Covers sacrament detail omission, rotation redirects, envelope vs network
 * failures, the busy guard, numeric photo ids, and late draft responses after
 * unmount.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import * as SecureStore from 'expo-secure-store';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import { ROTATION_ROUTE } from '../../api/client';
import { OnboardingScreen } from '../../features/onboarding';
import {
  DRAFT_PATH,
  PHOTO_PATH,
  SUBMIT_PATH,
  callsOf,
  chooseNotBaptizedNotCommunicant,
  fillBasics,
  fullDraft,
  stubRequest,
  uploadPhotoThroughStub,
} from '../testSupport/onboardingBranchesSupport';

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

describe('OnboardingScreen submit: sacrament validation', () => {
  it('lists a missing baptism date and place while baptized', async () => {
    const stub = stubRequest(async (path) => {
      if (path === DRAFT_PATH) return { draft: null };
      return {};
    });
    render(<OnboardingScreen client={stub} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    fireEvent.press(screen.getByText('Baptized'));
    fireEvent.press(screen.getByTestId('submit-profile-button'));
    await waitFor(() => {
      expect(screen.getByText('• Baptism date')).toBeTruthy();
    });
    expect(screen.getByText('• Baptism place')).toBeTruthy();
  });

  it('lists a missing communicant date and place while communicant', async () => {
    const stub = stubRequest(async (path) => {
      if (path === DRAFT_PATH) return { draft: null };
      return {};
    });
    render(<OnboardingScreen client={stub} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    fireEvent.press(screen.getByText('Communicant'));
    fireEvent.press(screen.getByTestId('submit-profile-button'));
    await waitFor(() => {
      expect(screen.getByText('• Communicant date')).toBeTruthy();
    });
    expect(screen.getByText('• Communicant place')).toBeTruthy();
  });
});

describe('OnboardingScreen submit: sacrament detail omission', () => {
  it('omits sacrament detail for not-baptized and not-communicant members', async () => {
    const stub = stubRequest(async (path) => {
      if (path === DRAFT_PATH) return { draft: null };
      if (path === PHOTO_PATH) return { photoId: 'p-1' };
      return {};
    });
    render(<OnboardingScreen client={stub} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    fillBasics('Nigeria', '100001');
    chooseNotBaptizedNotCommunicant();
    await uploadPhotoThroughStub();
    fireEvent.press(screen.getByTestId('submit-profile-button'));
    await waitFor(() => {
      expect(screen.getByText(/Verification has started/)).toBeTruthy();
    });
    const post = callsOf(stub).find(([path]) => path === SUBMIT_PATH);
    const sent = JSON.parse(String(post?.[1]?.body ?? '{}')) as Record<string, unknown>;
    expect(sent.baptismStatus).toBe('not_baptized');
    expect(sent.baptismDate).toBeUndefined();
    expect(sent.baptismPlace).toBeUndefined();
    expect(sent.communicantStatus).toBe('not_communicant');
    expect(sent.communicantDate).toBeUndefined();
    expect(sent.communicantPlace).toBeUndefined();
  });
});

describe('OnboardingScreen submit: rotation redirect', () => {
  it('reports the client-side rotation redirect on submit', async () => {
    const onRotationRequired = jest.fn();
    const stub = stubRequest(async (path) => {
      if (path === DRAFT_PATH) return { draft: fullDraft() };
      if (path === SUBMIT_PATH) return undefined;
      return {};
    });
    render(<OnboardingScreen client={stub} onRotationRequired={onRotationRequired} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    fireEvent.press(screen.getByTestId('submit-profile-button'));
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-error')).toBeTruthy();
    });
    expect(screen.getByTestId('onboarding-error').props.children).toMatch(/rotation is required/i);
    expect(onRotationRequired).toHaveBeenCalledWith(ROTATION_ROUTE);
  });
});

describe('OnboardingScreen submit: network failure', () => {
  it('reports a network submit failure', async () => {
    const stub = stubRequest(async (path) => {
      if (path === DRAFT_PATH) return { draft: fullDraft() };
      if (path === SUBMIT_PATH) throw new Error('boom');
      return {};
    });
    render(<OnboardingScreen client={stub} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    fireEvent.press(screen.getByTestId('submit-profile-button'));
    await waitFor(() => {
      expect(screen.getByText('Submit failed. Check your connection and try again.')).toBeTruthy();
    });
  });
});

describe('OnboardingScreen submit: server envelope', () => {
  it('renders a server envelope verbatim on submit failure without gate callbacks', async () => {
    const onSessionExpired = jest.fn();
    const onRotationRequired = jest.fn();
    const stub = stubRequest(async (path) => {
      if (path === DRAFT_PATH) return { draft: fullDraft() };
      if (path === SUBMIT_PATH) {
        throw {
          status: 409,
          error: 'Conflict',
          code: 'ALREADY_SUBMITTED',
          message: 'Profile is already submitted.',
          path,
          correlationId: 'corr-onboarding-branches',
        };
      }
      return {};
    });
    render(<OnboardingScreen client={stub} onSessionExpired={onSessionExpired} onRotationRequired={onRotationRequired} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    fireEvent.press(screen.getByTestId('submit-profile-button'));
    await waitFor(() => {
      expect(screen.getByText('Conflict: Profile is already submitted.')).toBeTruthy();
    });
    expect(onSessionExpired).not.toHaveBeenCalled();
    expect(onRotationRequired).not.toHaveBeenCalled();
  });
});

describe('OnboardingScreen submit: busy guard', () => {
  it('ignores a second submit press while the submit is in flight', async () => {
    let resolveSubmit!: (value: unknown) => void;
    const stub = stubRequest(async (path) => {
      if (path === DRAFT_PATH) return { draft: fullDraft() };
      if (path === SUBMIT_PATH) return new Promise<unknown>((resolve) => { resolveSubmit = resolve; });
      return {};
    });
    render(<OnboardingScreen client={stub} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    fireEvent.press(screen.getByTestId('submit-profile-button'));
    fireEvent.press(screen.getByTestId('submit-profile-button'));
    resolveSubmit({ verificationStatus: 'pending_verification' });
    await waitFor(() => {
      expect(screen.getByText(/Verification has started/)).toBeTruthy();
    });
    expect(callsOf(stub).filter(([path]) => path === SUBMIT_PATH)).toHaveLength(1);
  });
});

describe('OnboardingScreen submit: numeric photo id', () => {
  it('adopts a numeric photo id without a preview reference', async () => {
    const stub = stubRequest(async (path) => {
      if (path === DRAFT_PATH) {
        return {
          ...fullDraft(),
          photoId: 42,
          previewUrl: undefined,
          storageReference: undefined,
        };
      }
      return {};
    });
    render(<OnboardingScreen client={stub} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    expect(screen.queryByText(/passport photo is still missing/i)).toBeNull();
    expect(screen.queryByTestId('photo-preview')).toBeNull();
    fireEvent.press(screen.getByTestId('submit-profile-button'));
    await waitFor(() => {
      expect(screen.getByText(/Verification has started/)).toBeTruthy();
    });
    const post = callsOf(stub).find(([path]) => path === SUBMIT_PATH);
    const sent = JSON.parse(String(post?.[1]?.body ?? '{}')) as Record<string, unknown>;
    expect(sent.photoId).toBe('42');
  });
});

describe('OnboardingScreen submit: late draft after unmount', () => {
  it('drops a late draft response after unmount without updating state', async () => {
    let resolveDraft!: (value: unknown) => void;
    let rejectDraft!: (reason: unknown) => void;
    let draftCalls = 0;
    const stub = stubRequest(
      async (path) =>
        new Promise<unknown>((resolve, reject) => {
          if (path === DRAFT_PATH) {
            draftCalls += 1;
            if (draftCalls === 1) resolveDraft = resolve;
            else rejectDraft = reject;
          } else resolve({});
        }),
    );
    const first = render(<OnboardingScreen client={stub} />);
    expect(screen.getByTestId('onboarding-loading')).toBeTruthy();
    first.unmount();
    resolveDraft({ draft: null });
    await waitFor(() => {
      expect(draftCalls).toBe(1);
    });
    const second = render(<OnboardingScreen client={stub} />);
    second.unmount();
    rejectDraft(new Error('late boom'));
    await waitFor(() => {
      expect(draftCalls).toBe(2);
    });
  });
});
