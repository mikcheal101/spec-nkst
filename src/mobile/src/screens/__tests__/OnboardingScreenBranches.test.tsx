/**
 * T081 slice B — OnboardingScreen global-coverage slice (auth scope only).
 *
 * Covers the resume/save/submit branches the focused suites miss: flat vs
 * wrapped vs empty vs non-record P2 bodies, numeric photo ids with alternate
 * preview keys, canonical `state` over fixture `stateOrRegion`, invalid
 * status values, no-postcode countries (fail-closed default for unknown
 * countries), per-field missing branches, rotation redirects on every
 * mutation, envelope vs network failures, per-intent idempotency-key
 * rotation, busy guards, the default verification status, and keystore
 * silence on token-less P1–P4 bodies.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import * as SecureStore from 'expo-secure-store';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import type { ApiClient } from '../../api/client';
import { ROTATION_ROUTE } from '../../api/client';
import { OnboardingScreen } from '../OnboardingScreen';

jest.mock(
  'expo-secure-store',
  () => ({
    setItemAsync: jest.fn(),
    getItemAsync: jest.fn(),
    deleteItemAsync: jest.fn(),
  }),
  { virtual: true },
);

const setItemMock = SecureStore.setItemAsync as unknown as jest.Mock;

const DRAFT_PATH = '/api/v1/members/me/profile/draft';
const SAVE_DRAFT_PATH = '/api/v1/members/me/profile/draft';
const SUBMIT_PATH = '/api/v1/members/me/profile/submit';
const PHOTO_PATH = '/api/v1/members/me/profile/photo';

type RequestStub = Pick<ApiClient, 'request'>;

function stubRequest(handler: (path: string, options?: { method?: string }) => Promise<unknown>): RequestStub {
  const request = jest.fn(<T,>(path: string, options?: { method?: string }): Promise<T> =>
    handler(path, options) as unknown as Promise<T>,
  );
  return { request } as RequestStub;
}

function callsOf(stub: RequestStub): Array<[string, { method?: string; body?: unknown } | undefined]> {
  const request = (stub as unknown as { request: jest.Mock }).request;
  return request.mock.calls as Array<[string, { method?: string; body?: unknown } | undefined]>;
}

function putCalls(stub: RequestStub): Array<[string, { method?: string; body?: unknown } | undefined]> {
  return callsOf(stub).filter(([path, options]) => path === SAVE_DRAFT_PATH && options?.method === 'PUT');
}

function expiredEnvelope(path: string): Record<string, unknown> {
  return {
    status: 401,
    error: 'Unauthorized',
    code: 'UNAUTHENTICATED',
    message: 'Session is missing, invalid, or expired.',
    path,
    correlationId: 'corr-onboarding-branches',
  };
}

function rotationEnvelope(path: string): Record<string, unknown> {
  return {
    status: 403,
    error: 'Forbidden',
    code: 'ROTATION_REQUIRED',
    message: 'Rotation is required.',
    path,
    correlationId: 'corr-onboarding-branches',
  };
}

function fillText(label: string, value: string): void {
  fireEvent.changeText(screen.getByLabelText(label), value);
}

function fillBasics(country: string, postal: string): void {
  fillText('Display name', 'Adaeze Okafor');
  fillText('Phone', '+2348012345678');
  fillText('Email', 'ada@example.com');
  fillText('Street', '12 Adeola Odeku Street');
  fillText('City', 'Lagos');
  fillText('State or region', 'Lagos State');
  fillText('Country', country);
  fillText('Postal code', postal);
}

function chooseNotBaptizedNotCommunicant(): void {
  fireEvent.press(screen.getByText('Not baptized'));
  fireEvent.press(screen.getByText('Not communicant'));
}

async function uploadPhotoThroughStub(): Promise<void> {
  fireEvent.press(screen.getByTestId('photo-pick-button'));
  fireEvent.press(screen.getByRole('checkbox', { name: /photo consent/i }));
  fireEvent.press(screen.getByTestId('photo-upload-button'));
  await waitFor(() => {
    expect(screen.getByTestId('photo-preview')).toBeTruthy();
  });
}

function fullDraft(overrides: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    displayName: 'Adaeze Okafor',
    phone: '+2348012345678',
    email: 'ada@example.com',
    street: '12 Adeola Odeku Street',
    city: 'Lagos',
    state: 'Lagos State',
    country: 'Nigeria',
    postalCode: '100001',
    baptismStatus: 'baptized',
    baptismDate: '2020-04-12',
    baptismPlace: 'Lagos',
    communicantStatus: 'communicant',
    communicantDate: '2021-05-30',
    communicantPlace: 'Lagos',
    photoId: 'photo-1',
    previewUrl: 'https://media.test/photo-1',
    ...overrides,
  };
}

describe('OnboardingScreen P2 resume shapes', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    setItemMock.mockImplementation(async () => undefined);
  });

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

  it('shows the loading state while the draft is in flight', () => {
    const stub = stubRequest(() => new Promise<unknown>(() => undefined));
    render(<OnboardingScreen client={stub} />);
    expect(screen.getByTestId('onboarding-loading')).toBeTruthy();
  });
});

describe('OnboardingScreen save-draft branches', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    setItemMock.mockImplementation(async () => undefined);
  });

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

describe('OnboardingScreen submit branches', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    setItemMock.mockImplementation(async () => undefined);
  });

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

  it('files a complete profile with the default verification status', async () => {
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
    fireEvent.press(screen.getByTestId('submit-profile-button'));
    await waitFor(() => {
      expect(screen.getByText(/Verification has started/)).toBeTruthy();
    });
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
  });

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
