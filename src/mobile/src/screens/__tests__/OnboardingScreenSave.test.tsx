/**
 * T081 slice B - OnboardingScreen save-draft branches
 * (028-platform-stabilization T009: split out of
 * OnboardingScreenBranches.test.tsx to keep every file under 300 lines and
 * every function under 35).
 *
 * Covers per-intent idempotency-key rotation, rotation redirects, envelope vs
 * network failures, expiry forwarding, and the busy guard.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import * as SecureStore from 'expo-secure-store';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import { ROTATION_ROUTE } from '../../api/client';
import { OnboardingScreen } from '../../features/onboarding';
import {
  DRAFT_PATH,
  SAVE_DRAFT_PATH,
  callsOf,
  expiredEnvelope,
  fillText,
  putCalls,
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

describe('OnboardingScreen save-draft: idempotency key rotation', () => {
  it('saves the draft and rotates the idempotency key for the next intent', async () => {
    const stub = stubRequest(async (path, options) => {
      if (path === DRAFT_PATH && options?.method !== 'PUT') return { draft: null };
      return {};
    });
    const first = jest.spyOn(Date, 'now').mockReturnValueOnce(1000).mockReturnValueOnce(2000);
    try {
      render(<OnboardingScreen client={stub} />);
      await waitFor(() => {
        expect(screen.getByTestId('onboarding-form')).toBeTruthy();
      });
      fillText('Display name', 'Adaeze Okafor');
      fireEvent.press(screen.getByTestId('save-draft-button'));
      await waitFor(() => {
        expect(screen.getByText('Draft saved.')).toBeTruthy();
      });
      fireEvent.press(screen.getByTestId('save-draft-button'));
      await waitFor(() => {
        expect(putCalls(stub)).toHaveLength(2);
      });
    } finally {
      first.mockRestore();
    }
    const puts = putCalls(stub);
    const firstBody = JSON.parse(String(puts[0][1]?.body ?? '{}')) as Record<string, unknown>;
    const secondBody = JSON.parse(String(puts[1][1]?.body ?? '{}')) as Record<string, unknown>;
    expect(firstBody.displayName).toBe('Adaeze Okafor');
    expect(typeof firstBody.idempotencyKey).toBe('string');
    expect(typeof secondBody.idempotencyKey).toBe('string');
    expect(secondBody.idempotencyKey).not.toBe(firstBody.idempotencyKey);
    expect(setItemMock).not.toHaveBeenCalled();
  });
});

describe('OnboardingScreen save-draft: rotation and network failures', () => {
  it('reports the client-side rotation redirect on save', async () => {
    const onRotationRequired = jest.fn();
    const stub = stubRequest(async (path, options) => {
      if (path === SAVE_DRAFT_PATH && options?.method === 'PUT') return undefined;
      if (path === DRAFT_PATH) return { draft: null };
      return {};
    });
    render(<OnboardingScreen client={stub} onRotationRequired={onRotationRequired} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    fireEvent.press(screen.getByTestId('save-draft-button'));
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-error')).toBeTruthy();
    });
    expect(screen.getByTestId('onboarding-error').props.children).toMatch(/rotation is required/i);
    expect(onRotationRequired).toHaveBeenCalledWith(ROTATION_ROUTE);
  });

  it('reports a network save failure', async () => {
    const stub = stubRequest(async (path, options) => {
      if (path === SAVE_DRAFT_PATH && options?.method === 'PUT') throw new Error('boom');
      if (path === DRAFT_PATH) return { draft: null };
      return {};
    });
    render(<OnboardingScreen client={stub} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    fireEvent.press(screen.getByTestId('save-draft-button'));
    await waitFor(() => {
      expect(screen.getByText('Draft save failed. Check your connection and try again.')).toBeTruthy();
    });
  });
});

describe('OnboardingScreen save-draft: server envelope', () => {
  it('renders a server envelope verbatim on save failure', async () => {
    const stub = stubRequest(async (path, options) => {
      if (path === SAVE_DRAFT_PATH && options?.method === 'PUT') {
        throw {
          status: 409,
          error: 'Conflict',
          code: 'VERSION_CONFLICT',
          message: 'Draft is stale.',
          path,
          correlationId: 'corr-onboarding-branches',
        };
      }
      if (path === DRAFT_PATH) return { draft: null };
      return {};
    });
    render(<OnboardingScreen client={stub} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    fireEvent.press(screen.getByTestId('save-draft-button'));
    await waitFor(() => {
      expect(screen.getByText('Conflict: Draft is stale.')).toBeTruthy();
    });
  });
});

describe('OnboardingScreen save-draft: unusable and expired bodies', () => {
  it('falls back for an unusable save failure body', async () => {
    const stub = stubRequest(async (path, options) => {
      if (path === SAVE_DRAFT_PATH && options?.method === 'PUT') throw 'boom';
      if (path === DRAFT_PATH) return { draft: null };
      return {};
    });
    render(<OnboardingScreen client={stub} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    fireEvent.press(screen.getByTestId('save-draft-button'));
    await waitFor(() => {
      expect(screen.getByText('Request failed. Try again later.')).toBeTruthy();
    });
  });

});

describe('OnboardingScreen save-draft: expired body', () => {
  it('forwards expiry on save fail-closed', async () => {
    const onSessionExpired = jest.fn();
    const stub = stubRequest(async (path, options) => {
      if (path === SAVE_DRAFT_PATH && options?.method === 'PUT') throw expiredEnvelope(path);
      if (path === DRAFT_PATH) return { draft: null };
      return {};
    });
    render(<OnboardingScreen client={stub} onSessionExpired={onSessionExpired} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    fireEvent.press(screen.getByTestId('save-draft-button'));
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-error')).toBeTruthy();
    });
    expect(onSessionExpired).toHaveBeenCalledTimes(1);
    expect(screen.getByTestId('onboarding-error').props.children).toBe(
      'Unauthorized: Session is missing, invalid, or expired.',
    );
  });
});

describe('OnboardingScreen save-draft: busy guard', () => {
  it('ignores a second save press while the save is in flight', async () => {
    let resolveSave!: (value: unknown) => void;
    const stub = stubRequest(async (path, options) => {
      if (path === SAVE_DRAFT_PATH && options?.method === 'PUT') {
        return new Promise<unknown>((resolve) => {
          resolveSave = resolve;
        });
      }
      if (path === DRAFT_PATH) return { draft: null };
      return {};
    });
    render(<OnboardingScreen client={stub} />);
    await waitFor(() => {
      expect(screen.getByTestId('onboarding-form')).toBeTruthy();
    });
    fireEvent.press(screen.getByTestId('save-draft-button'));
    fireEvent.press(screen.getByTestId('save-draft-button'));
    resolveSave({});
    await waitFor(() => {
      expect(screen.getByText('Draft saved.')).toBeTruthy();
    });
    expect(callsOf(stub).filter(([, options]) => options?.method === 'PUT')).toHaveLength(1);
  });
});
