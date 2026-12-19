/**
 * T081 slice B - OnboardingScreen resume branches (028-platform-stabilization
 * T009: split out of OnboardingScreenBranches.test.tsx to keep every file
 * under 300 lines and every function under 35).
 *
 * Covers flat vs wrapped vs empty vs non-record P2 bodies, numeric photo ids
 * with alternate preview keys, canonical `state` over fixture `stateOrRegion`,
 * invalid status values, and rotation/expiry forwarding on resume.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import * as SecureStore from 'expo-secure-store';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import { ROTATION_ROUTE } from '../../api/client';
import { OnboardingScreen } from '../../features/onboarding';
import {
  DRAFT_PATH,
  expiredEnvelope,
  fullDraft,
  rotationEnvelope,
  stubRequest,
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

describe('OnboardingScreen P2 resume: flat backend body', () => {
  it('hydrates a flat backend body with a numeric photo id and canonical state', async () => {
    const stub = stubRequest(async (path) => {
      if (path === DRAFT_PATH) {
        return {
          ...fullDraft(),
          stateOrRegion: 'Wrong Region',
          photoId: 42,
          previewUrl: undefined,
          storageReference: 'https://media.test/p42',
        };
      }
      return {};
    });
    render(<OnboardingScreen client={stub} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    expect(screen.getByLabelText('Display name').props.value).toBe('Adaeze Okafor');
    expect(screen.getByLabelText('State or region').props.value).toBe('Lagos State');
    expect(screen.getByLabelText('Baptism date')).toBeTruthy();
    expect(screen.getByLabelText('Communicant date')).toBeTruthy();
    expect(screen.queryByText(/passport photo is still missing/i)).toBeNull();
    expect(screen.getByTestId('photo-preview')).toBeTruthy();
  });
});

describe('OnboardingScreen P2 resume: invalid statuses', () => {
  it('treats invalid resumed statuses as missing', async () => {
    const stub = stubRequest(async (path) => {
      if (path === DRAFT_PATH) return { draft: { displayName: 'Ada' } };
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
    expect(screen.getByText('• Baptism status')).toBeTruthy();
    expect(screen.getByText('• Communicant status')).toBeTruthy();
  });
});

describe('OnboardingScreen P2 resume: empty bodies', () => {
  it('loads an empty form for an explicit null draft', async () => {
    const stub = stubRequest(async (path) => {
      if (path === DRAFT_PATH) return { draft: null };
      return {};
    });
    render(<OnboardingScreen client={stub} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    expect(screen.getByLabelText('Display name').props.value).toBe('');
    expect(screen.getByText(/passport photo is still missing/i)).toBeTruthy();
  });

  it('loads an empty form for a non-record P2 body', async () => {
    const stub = stubRequest(async (path) => {
      if (path === DRAFT_PATH) return 'oops';
      return {};
    });
    render(<OnboardingScreen client={stub} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    expect(screen.getByLabelText('Display name').props.value).toBe('');
  });

});

describe('OnboardingScreen P2 resume: non-record wrapped draft', () => {
  it('loads an empty form when the wrapped draft is not a record', async () => {
    const stub = stubRequest(async (path) => {
      if (path === DRAFT_PATH) return { draft: 'oops' };
      return {};
    });
    render(<OnboardingScreen client={stub} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    expect(screen.getByLabelText('Display name').props.value).toBe('');
  });
});

describe('OnboardingScreen P2 resume: rotation redirect and expiry', () => {
  it('reports the client-side rotation redirect without touching the draft', async () => {
    const onRotationRequired = jest.fn();
    const stub = stubRequest(async (path) => {
      if (path === DRAFT_PATH) return undefined;
      return {};
    });
    render(<OnboardingScreen client={stub} onRotationRequired={onRotationRequired} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    expect(screen.getByTestId('onboarding-error').props.children).toMatch(/rotation is required/i);
    expect(onRotationRequired).toHaveBeenCalledWith(ROTATION_ROUTE);
  });

  it('forwards expiry on resume fail-closed with no prefilled draft', async () => {
    const onSessionExpired = jest.fn();
    const stub = stubRequest(async (path) => {
      if (path === DRAFT_PATH) throw expiredEnvelope(path);
      return {};
    });
    render(<OnboardingScreen client={stub} onSessionExpired={onSessionExpired} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    expect(screen.getByTestId('onboarding-error').props.children).toMatch(/Could not load your draft/);
    expect(onSessionExpired).toHaveBeenCalledTimes(1);
    expect(screen.getByLabelText('Display name').props.value).toBe('');
  });
});

describe('OnboardingScreen P2 resume: gate denials and network', () => {
  it('forwards the rotation denial on resume', async () => {
    const onRotationRequired = jest.fn();
    const stub = stubRequest(async (path) => {
      if (path === DRAFT_PATH) throw rotationEnvelope(path);
      return {};
    });
    render(<OnboardingScreen client={stub} onRotationRequired={onRotationRequired} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    expect(onRotationRequired).toHaveBeenCalledWith(ROTATION_ROUTE);
  });

  it('reports a network resume failure without firing gate callbacks', async () => {
    const onSessionExpired = jest.fn();
    const onRotationRequired = jest.fn();
    const stub = stubRequest(async (path) => {
      if (path === DRAFT_PATH) throw new Error('boom');
      return {};
    });
    render(<OnboardingScreen client={stub} onSessionExpired={onSessionExpired} onRotationRequired={onRotationRequired} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    expect(screen.getByTestId('onboarding-error').props.children).toMatch(/Could not load your draft/);
    expect(onSessionExpired).not.toHaveBeenCalled();
    expect(onRotationRequired).not.toHaveBeenCalled();
  });
});

describe('OnboardingScreen P2 resume: loading', () => {
  it('shows the loading state while the draft is in flight', () => {
    const stub = stubRequest(() => new Promise<unknown>(() => undefined));
    render(<OnboardingScreen client={stub} />);
    expect(screen.getByTestId('onboarding-loading')).toBeTruthy();
  });
});
